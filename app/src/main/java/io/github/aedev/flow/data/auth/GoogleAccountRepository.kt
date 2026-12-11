package io.github.aedev.flow.data.auth

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import io.github.aedev.flow.innertube.InnerTube
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.response.AccountMenuResponse
import io.ktor.client.call.body
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "GoogleAccount"
private const val DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code"
private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
private const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
private const val DEFAULT_VERIFICATION_URL = "https://www.google.com/device"

/** Refresh this long before the token actually expires, so a request never races the deadline. */
private const val REFRESH_MARGIN_MS = 5 * 60 * 1000L

/**
 * Which profile's account this is: a signed-in Google account is per-profile engine state, never
 * backed up, which is what [StoreScope.PROFILE_PRIVATE] means.
 */
internal val Context.googleAccountDataStore by safePreferencesDataStore(
    name = "google_account",
    scope = StoreScope.PROFILE_PRIVATE,
)

/**
 * Google account sign-in for the fork, by OAuth 2.0 device flow.
 *
 * Flow upstream has no account path at all, but its InnerTube client still ships the hooks
 * ([InnerTube.authToken] here, plus the dormant `cookie`/`dataSyncId` web-session plumbing). This
 * class owns the credential store, the device-code handshake and the token that InnerTube sends
 * with `setLogin` requests.
 */
@Singleton
class GoogleAccountRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val okHttp: OkHttpClient,
    ) {
        private val store get() = context.googleAccountDataStore

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val json = Json { ignoreUnknownKeys = true }

        private val _state = MutableStateFlow<GoogleAccountState>(GoogleAccountState.SignedOut)
        val state: StateFlow<GoogleAccountState> = _state.asStateFlow()

        private var pollJob: Job? = null

        private object Keys {
            val ACCESS = stringPreferencesKey("access_token")
            val REFRESH = stringPreferencesKey("refresh_token")
            val EXPIRES_AT = longPreferencesKey("expires_at_ms")
            val LABEL = stringPreferencesKey("account_label")
            val LAST_SYNC = longPreferencesKey("last_sync_at_ms")
            val COOKIE = stringPreferencesKey("web_cookie")
        }

        /** Called once per process, from [io.github.aedev.flow.FlowApplication]. */
        fun install() {
            scope.launch { restore() }
        }

        /** Reads the stored token, refreshes it when it is nearly dead, and applies it to InnerTube. */
        suspend fun restore() {
            val prefs = store.data.first()
            val access = prefs[Keys.ACCESS]
            if (access == null) {
                // A web session is a valid way to be signed in too; it needs no refresh.
                val cookie = prefs[Keys.COOKIE]
                if (cookie != null && "SAPISID" in cookie) {
                    YouTube.cookie = cookie
                    _state.value = GoogleAccountState.SignedIn(prefs[Keys.LABEL]?.takeIf { it.isNotBlank() })
                    return
                }
                _state.value = GoogleAccountState.SignedOut
                return
            }
            val expiresAt = prefs[Keys.EXPIRES_AT] ?: 0L
            val token =
                if (expiresAt - REFRESH_MARGIN_MS > System.currentTimeMillis()) {
                    access
                } else {
                    refreshToken(prefs[Keys.REFRESH]) ?: run {
                        signOut()
                        return
                    }
                }
            YouTube.authToken = token
            _state.value = GoogleAccountState.SignedIn(prefs[Keys.LABEL]?.takeIf { it.isNotBlank() })
        }

        /** The stored token, refreshed when it is nearly dead; null when nobody is signed in. */
        suspend fun accessToken(): String? {
            val prefs = store.data.first()
            val access = prefs[Keys.ACCESS] ?: return null
            val expiresAt = prefs[Keys.EXPIRES_AT] ?: 0L
            if (expiresAt - REFRESH_MARGIN_MS > System.currentTimeMillis()) return access
            return refreshToken(prefs[Keys.REFRESH])
        }

        /** When the account was last pulled into the local stores; 0 means never. */
        suspend fun lastSyncAt(): Long = store.data.first()[Keys.LAST_SYNC] ?: 0L

        /**
         * The web session Google's own sign-in page left behind, when that is how this app is signed
         * in. It is a credential in its own right — the sync and every `setLogin` browse can be
         * signed with it, so nothing needs an OAuth token to read the account.
         */
        suspend fun webCookie(): String? = store.data.first()[Keys.COOKIE]?.takeIf { "SAPISID" in it }

        suspend fun markSynced(at: Long = System.currentTimeMillis()) {
            store.edit { it[Keys.LAST_SYNC] = at }
        }

        /** Asks Google for a code and starts polling; [GoogleAccountState.Pending] carries it for the UI. */
        fun startSignIn() {
            if (pollJob?.isActive == true) return
            pollJob =
                scope.launch {
                    _state.value = GoogleAccountState.SignedOut
                    val code = requestDeviceCode()
                    if (code == null) {
                        _state.value = GoogleAccountState.Failed("device_code")
                        return@launch
                    }
                    _state.value = GoogleAccountState.Pending(code)
                    awaitApproval(code)
                }
        }

        fun cancelSignIn() {
            pollJob?.cancel()
            pollJob = null
            _state.value = GoogleAccountState.SignedOut
        }

        fun signOut() {
            pollJob?.cancel()
            pollJob = null
            YouTube.authToken = null
            YouTube.cookie = null
            _state.value = GoogleAccountState.SignedOut
            scope.launch { store.edit { it.clear() } }
        }

        /**
         * Keeps a web session from [signInWithCookie] without needing an OAuth token: this is the
         * same route ytm-rs and ytmusicapi take, and InnerTube already knows how to sign requests
         * with it (the dormant `SAPISIDHASH` path upstream never fed).
         */
        fun signInWithCookie(cookie: String) {
            val trimmed = cookie.trim()
            if ("SAPISID" !in trimmed) return
            YouTube.cookie = trimmed
            YouTube.authToken = null
            scope.launch {
                store.edit {
                    it[Keys.COOKIE] = trimmed
                    it[Keys.LABEL] = "YouTube web session"
                    // Another account's pull says nothing about this one, so the next sync is due now.
                    it[Keys.LAST_SYNC] = 0L
                }
                _state.value = GoogleAccountState.SignedIn("YouTube web session")
                // Signed in the moment the cookie lands; the channel name is only the row's label.
                val label = accountLabel(cookie = trimmed) ?: return@launch
                store.edit { it[Keys.LABEL] = label }
                _state.value = GoogleAccountState.SignedIn(label)
            }
        }

        /**
         * Polls the token endpoint at the interval Google sets until the user approves on another
         * device. `authorization_pending` is the normal answer for the first polls, not an error.
         */
        private suspend fun awaitApproval(code: GoogleDeviceCode) {
            var interval = code.intervalSeconds.coerceAtLeast(1L)
            while (currentCoroutineContext().isActive && System.currentTimeMillis() < code.expiresAtMs) {
                delay(interval * 1000)
                val body =
                    FormBody.Builder()
                        .add("client_id", GoogleDeviceClient.CLIENT_ID)
                        .add("client_secret", GoogleDeviceClient.CLIENT_SECRET)
                        .add("device_code", code.deviceCode)
                        .add("grant_type", DEVICE_GRANT)
                        .build()
                val obj = postJson(TOKEN_URL, body) ?: continue
                val access = obj["access_token"]?.jsonPrimitive?.contentOrNull
                if (access != null) {
                    val expiresIn = obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L
                    val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull
                    store.edit {
                        it[Keys.ACCESS] = access
                        if (refresh != null) it[Keys.REFRESH] = refresh
                        it[Keys.EXPIRES_AT] = System.currentTimeMillis() + expiresIn * 1000
                    }
                    YouTube.authToken = access
                    val label = accountLabel(token = access)
                    store.edit { it[Keys.LABEL] = label.orEmpty() }
                    _state.value = GoogleAccountState.SignedIn(label)
                    return
                }
                when (obj["error"]?.jsonPrimitive?.contentOrNull) {
                    "authorization_pending" -> Unit
                    "slow_down" -> interval += 5
                    "access_denied" -> {
                        _state.value = GoogleAccountState.Failed("denied")
                        return
                    }
                    "expired_token" -> {
                        _state.value = GoogleAccountState.Failed("expired")
                        return
                    }
                }
            }
            if (_state.value is GoogleAccountState.Pending) _state.value = GoogleAccountState.Failed("expired")
        }

        private suspend fun requestDeviceCode(): GoogleDeviceCode? {
            val body =
                FormBody.Builder()
                    .add("client_id", GoogleDeviceClient.CLIENT_ID)
                    .add("scope", GoogleDeviceClient.SCOPE)
                    .build()
            val obj = postJson(DEVICE_CODE_URL, body) ?: return null
            val deviceCode = obj["device_code"]?.jsonPrimitive?.contentOrNull ?: return null
            val userCode = obj["user_code"]?.jsonPrimitive?.contentOrNull ?: return null
            val expiresIn = obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 1800L
            val interval = obj["interval"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 5L
            return GoogleDeviceCode(
                userCode = userCode,
                verificationUrl = obj["verification_url"]?.jsonPrimitive?.contentOrNull ?: DEFAULT_VERIFICATION_URL,
                deviceCode = deviceCode,
                intervalSeconds = interval,
                expiresAtMs = System.currentTimeMillis() + expiresIn * 1000,
            )
        }

        private suspend fun refreshToken(refresh: String?): String? {
            if (refresh == null) return null
            val body =
                FormBody.Builder()
                    .add("client_id", GoogleDeviceClient.CLIENT_ID)
                    .add("client_secret", GoogleDeviceClient.CLIENT_SECRET)
                    .add("refresh_token", refresh)
                    .add("grant_type", "refresh_token")
                    .build()
            val obj = postJson(TOKEN_URL, body) ?: return null
            val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return null
            val expiresIn = obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L
            store.edit {
                it[Keys.ACCESS] = access
                it[Keys.EXPIRES_AT] = System.currentTimeMillis() + expiresIn * 1000
            }
            return access
        }

        /**
         * Confirms the credential against InnerTube and reads the channel name, so the UI shows an
         * account instead of a bare token or "web session". Null when the call fails: the credential
         * is still stored and usable, the label is only cosmetic.
         */
        private suspend fun accountLabel(
            token: String? = null,
            cookie: String? = null,
        ): String? =
            runCatching {
                val client = InnerTube()
                client.locale = YouTube.locale
                client.visitorData = YouTube.visitorData
                client.authToken = token
                client.cookie = cookie
                client
                    .accountMenu(YouTubeClient.TVHTML5)
                    .body<AccountMenuResponse>()
                    .actions[0]
                    .openPopupAction.popup.multiPageMenuRenderer.header
                    ?.activeAccountHeaderRenderer
                    ?.toAccountInfo()
                    ?.let { info -> info.email?.let { "${info.name} · $it" } ?: info.name }
            }.onFailure { Log.w(TAG, "accountMenu failed", it) }.getOrNull()

        private suspend fun postJson(
            url: String,
            body: FormBody,
        ): JsonObject? =
            withContext(Dispatchers.IO) {
                runCatching {
                    val request = Request.Builder().url(url).post(body).build()
                    okHttp.newCall(request).execute().use { response ->
                        val text = response.body?.string().orEmpty()
                        json.parseToJsonElement(text) as? JsonObject
                    }
                }.onFailure { Log.w(TAG, "OAuth request to $url failed", it) }.getOrNull()
            }
    }
