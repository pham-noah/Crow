package io.github.aedev.flow.data.auth

import android.util.Log
import io.github.aedev.flow.data.local.AppDatabase
import io.github.aedev.flow.data.local.ChannelSubscription
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.di.ProfileDb
import io.github.aedev.flow.innertube.InnerTube
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AccountSync"

/**
 * One pull per this window unless the user asks again. Flow renders from its own stores, so a
 * sync is a one-off import, never a per-screen or per-launch fetch — the network cost is four
 * browse calls, then nothing.
 */
private const val SYNC_COOLDOWN_MS = 30 * 60 * 1000L

/** What one pull from the account put into Flow's local stores. */
data class AccountSyncReport(
    val channels: Int,
    val likedVideos: Int,
    val history: Int,
    val homeFeed: Int,
    /** Set when nothing was fetched because the last pull is still fresh. */
    val skippedAgeMs: Long? = null,
) {
    val isEmpty: Boolean get() = channels == 0 && likedVideos == 0 && history == 0 && homeFeed == 0
}

/**
 * Pulls the signed-in account's subscriptions, likes, watch history and home feed into the stores
 * Flow already reads from, so the app's own screens show the account's data without a second data
 * model. One-way by design for now: local edits still stay local until the write-back path lands.
 *
 * Every read is a `browse` on the TV client, the one the device-flow token is issued for, so the
 * account's own personalised shelves answer instead of the anonymous WEB feed.
 */
@Singleton
class AccountSync
    @Inject
    constructor(
        private val subscriptions: SubscriptionRepository,
        private val likedVideos: LikedVideosRepository,
        private val homeFeedCache: HomeFeedCacheRepository,
        @ProfileDb private val database: AppDatabase,
        private val google: GoogleAccountRepository,
    ) {
        private val json = Json { ignoreUnknownKeys = true }

        suspend fun syncAll(force: Boolean = false): AccountSyncReport {
            // Both sign-in routes work: an OAuth token (device flow) or the web session cookie
            // Google's own sign-in page leaves behind. Only one of them exists, and either one is
            // the account — refusing the cookie route made a signed-in app look signed out.
            val token = google.accessToken()
            val cookie = if (token == null) google.webCookie() else null
            if (token == null && cookie == null) return AccountSyncReport(0, 0, 0, 0)
            val now = System.currentTimeMillis()
            val age = now - google.lastSyncAt()
            if (!force && age in 0 until SYNC_COOLDOWN_MS) {
                return AccountSyncReport(0, 0, 0, 0, skippedAgeMs = age)
            }
            val client = InnerTube()
            client.locale = YouTube.locale
            client.visitorData = YouTube.visitorData
            client.authToken = token
            client.cookie = cookie
            Log.i(TAG, "syncing as ${if (token != null) "an OAuth token" else "the web session"}")
            // A web session is a WEB session: its SAPISIDHASH is what www.youtube.com accepts, and
            // subscriptions/history are main-site surfaces, not music ones. The TV client stays for
            // the device-flow token, which Google only issues for that client.
            val signed = if (cookie != null) YouTubeClient.WEB.copy(loginSupported = true) else YouTubeClient.TVHTML5
            val apiUrl = if (cookie != null) YouTubeClient.API_URL_YOUTUBE else null

            val channels = browse(client, "FEsubscriptions", signed, apiUrl).toChannels()
            if (channels.isNotEmpty()) {
                subscriptions.subscribeAll(
                    channels.map { ChannelSubscription(it.id, it.name, it.thumbnail) },
                )
            }

            val liked = (browse(client, "VLLL", signed, apiUrl).toVideos(isMusic = false) + browse(client, "VLLM", signed, apiUrl).toVideos(isMusic = true))
                .distinctBy { it.id }
            if (liked.isNotEmpty()) {
                likedVideos.importLikes(
                    liked.map {
                        LikedVideoInfo(
                            videoId = it.id,
                            title = it.title,
                            thumbnail = it.thumbnail,
                            channelName = it.channelName,
                            channelId = it.channelId.ifBlank { null },
                            isMusic = it.isMusic,
                        )
                    },
                )
            }

            val history = browse(client, "FEhistory", signed, apiUrl).toVideos(isMusic = false).distinctBy { it.id }
            if (history.isNotEmpty()) {
                database.watchHistoryDao().upsertAll(
                    history.map {
                        WatchHistoryEntity(
                            videoId = it.id,
                            position = 0,
                            duration = it.duration.toLong() * 1000,
                            timestamp = System.currentTimeMillis(),
                            title = it.title,
                            thumbnailUrl = it.thumbnail,
                            channelName = it.channelName,
                            channelId = it.channelId,
                            isMusic = false,
                        )
                    },
                )
            }

            val home = browse(client, "FEwhat_to_watch", signed, apiUrl).toVideos(isMusic = false).distinctBy { it.id }
            if (home.isNotEmpty()) homeFeedCache.saveLastFeed(home.map { it.toModel() })

            Log.i(TAG, "synced ${channels.size} channels, ${liked.size} likes, ${history.size} history, ${home.size} home")
            google.markSynced(now)
            return AccountSyncReport(channels.size, liked.size, history.size, home.size)
        }

        private suspend fun browse(
            client: InnerTube,
            browseId: String,
            /** The signed-in browse client; a web session answers as WEB, a token as the TV client. */
            browseClient: YouTubeClient,
            /** Main-site endpoint when the session is a cookie: subscriptions are no music surface. */
            apiUrl: String? = null,
        ): List<JsonObject> =
            runCatching {
                val text =
                    client
                        .browse(browseClient, browseId = browseId, setLogin = true, apiUrl = apiUrl)
                        .bodyAsText()
                collectObjects(json.parseToJsonElement(text))
            }.onFailure { Log.w(TAG, "browse $browseId failed", it) }.getOrDefault(emptyList())

        private fun collectObjects(root: JsonElement): List<JsonObject> {
            val out = ArrayList<JsonObject>()
            fun walk(element: JsonElement) {
                when (element) {
                    is JsonObject -> {
                        out += element
                        element.values.forEach(::walk)
                    }

                    is JsonArray -> element.forEach(::walk)
                    else -> Unit
                }
            }
            walk(root)
            return out
        }

        private fun List<JsonObject>.toChannels(): List<Channel> =
            mapNotNull { obj ->
                val id = obj.string("channelId")?.takeIf { it.startsWith("UC") } ?: return@mapNotNull null
                val name = obj.text() ?: return@mapNotNull null
                Channel(id, name, obj.thumbnail())
            }.distinctBy { it.id }

        /** History and likes arrive as `videoRenderer`, the home shelf as `richItemRenderer`; both carry a videoId. */
        private fun List<JsonObject>.toVideos(isMusic: Boolean): List<AccountVideo> =
            mapNotNull { obj ->
                val id = obj.string("videoId") ?: return@mapNotNull null
                val title = obj.text() ?: return@mapNotNull null
                AccountVideo(
                    id = id,
                    title = title,
                    channelName = obj.owner() ?: "",
                    channelId = obj.ownerId() ?: "",
                    thumbnail = obj.thumbnail(),
                    duration = obj.durationSeconds(),
                    isMusic = isMusic,
                )
            }

        private data class Channel(
            val id: String,
            val name: String,
            val thumbnail: String,
        )

        private data class AccountVideo(
            val id: String,
            val title: String,
            val channelName: String,
            val channelId: String,
            val thumbnail: String,
            val duration: Int,
            val isMusic: Boolean,
        ) {
            fun toModel(): Video =
                Video(
                    id = id,
                    title = title,
                    channelName = channelName,
                    channelId = channelId,
                    thumbnailUrl = thumbnail,
                    duration = duration,
                    viewCount = 0,
                    uploadDate = "",
                )
        }
    }

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

/** The plain caption of a title-like field: `simpleText`, or the first run. */
private fun JsonElement.captionOrNull(): String? =
    when (this) {
        is JsonPrimitive -> contentOrNull
        is JsonObject -> {
            (this["simpleText"] as? JsonPrimitive)?.contentOrNull
                ?: (this["runs"] as? JsonArray)?.firstNotNullOfOrNull { run ->
                    ((run as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
                }
        }

        is JsonArray -> firstNotNullOfOrNull { it.captionOrNull() }
        else -> null
    }

/** A renderer's own caption, ignoring the nested children that carry video ids of their own. */
private fun JsonObject.text(): String? =
    (this["title"] as? JsonElement)?.captionOrNull()
        ?: (this["headline"] as? JsonElement)?.captionOrNull()

private fun JsonObject.owner(): String? =
    listOf("ownerText", "shortBylineText", "longBylineText", "videoOwnerRenderer")
        .firstNotNullOfOrNull { key -> (this[key] as? JsonElement)?.captionOrNull() }
        ?: ((this["videoOwnerRenderer"] as? JsonObject)?.get("title") as? JsonElement)?.captionOrNull()

private fun JsonObject.ownerId(): String? =
    ((this["ownerText"] as? JsonObject)?.let { it["runs"] as? JsonArray })
        ?.firstNotNullOfOrNull { run ->
            val endpoint = (run as? JsonObject)?.get("navigationEndpoint") as? JsonObject
            val browse = endpoint?.get("browseEndpoint") as? JsonObject
            (browse?.get("browseId") as? JsonPrimitive)?.contentOrNull
        }

/** The first thumbnail URL at any depth of this renderer's own `thumbnail` node. */
private fun JsonObject.thumbnail(): String {
    val queue = ArrayDeque<JsonElement>()
    (this["thumbnail"] as? JsonElement)?.let(queue::addLast)
    var steps = 0
    while (queue.isNotEmpty() && steps++ < 200) {
        when (val element = queue.removeFirst()) {
            is JsonObject ->
                element.forEach { (key, value) ->
                    if (key == "url") (value as? JsonPrimitive)?.contentOrNull?.let { return it }
                    queue.addLast(value)
                }

            is JsonArray -> element.forEach(queue::addLast)
            else -> Unit
        }
    }
    return ""
}

/** `"12:34"` or `"1:02:03"` from a renderer's length text, in seconds. */
private fun JsonObject.durationSeconds(): Int {
    val text = (this["lengthText"] as? JsonElement)?.captionOrNull() ?: return 0
    val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        1 -> parts[0]
        else -> 0
    }
}
