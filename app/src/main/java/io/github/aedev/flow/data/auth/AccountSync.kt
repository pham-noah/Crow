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
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.toFeedItem
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AccountSync"

/**
 * One pull per this window unless the user asks again. Flow renders from its own stores, so a
 * sync is a one-off import, never a per-screen or per-launch fetch — the network cost is four
 * browse calls, then nothing.
 */
private const val SYNC_COOLDOWN_MS = 30 * 60 * 1000L

/**
 * What a signed-out answer looks like: a 200 with a sign-in prompt instead of feeds, which is how
 * YouTube refuses a session it no longer accepts — no error, no items.
 */
private val SIGNED_OUT_MARKERS = listOf("/signin?", "ServiceLogin", "accounts.google.com")

/** What one pull from the account put into Flow's local stores. */
data class AccountSyncReport(
    val channels: Int,
    val likedVideos: Int,
    val history: Int,
    val homeFeed: Int,
    /** Set when nothing was fetched because the last pull is still fresh. */
    val skippedAgeMs: Long? = null,
    /**
     * Set when every read came back as a signed-out page. A cookie that Google no longer accepts
     * answers 200 with a sign-in prompt, not an error, so this is the only way to tell the two
     * kinds of empty pull apart.
     */
    val signedOut: Boolean = false,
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

            // Parsed with the renderers the app already reads feeds with: YouTube serves these
            // surfaces as `lockupViewModel` today, and a walker looking for `videoRenderer` found
            // nothing in a response full of items — a signed-in account looked empty.
            // Every read is kept, not just its items: an empty one that also asked to sign in says
            // the session Google handed over is no longer accepted, which is worth saying out loud.
            val reads = ArrayList<Browse>(4)
            suspend fun read(browseId: String, url: String? = apiUrl): Browse =
                browse(client, browseId, signed, url).also(reads::add)

            val channelItems = read("FEsubscriptions").items
            val channels = channelItems.mapNotNull { (it as? FeedItem.RelatedChannelItem)?.channel }.distinctBy { it.id }
            if (channels.isNotEmpty()) {
                subscriptions.subscribeAll(
                    channels.map { ChannelSubscription(it.id, it.name, it.thumbnailUrl) },
                )
            }

            val liked =
                (
                    read("VLLL").items.videos(isMusic = false) +
                        read("VLLM").items.videos(isMusic = true)
                ).distinctBy { it.id }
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

            val history = read("FEhistory").items.videos(isMusic = false).distinctBy { it.id }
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

            val home = read("FEwhat_to_watch").items.videos(isMusic = false).distinctBy { it.id }
            if (home.isNotEmpty()) homeFeedCache.saveLastFeed(home.map { it.toModel() })

            Log.i(TAG, "synced ${channels.size} channels, ${liked.size} likes, ${history.size} history, ${home.size} home")
            google.markSynced(now)
            return AccountSyncReport(channels.size, liked.size, history.size, home.size, signedOut = reads.isNotEmpty() && reads.all { it.signedOut })
        }

        private suspend fun browse(
            client: InnerTube,
            browseId: String,
            /** The signed-in browse client; a web session answers as WEB, a token as the TV client. */
            browseClient: YouTubeClient,
            /** Main-site endpoint when the session is a cookie: subscriptions are no music surface. */
            apiUrl: String? = null,
        ): Browse =
            runCatching {
                val response =
                    client.browse(browseClient, browseId = browseId, setLogin = true, apiUrl = apiUrl)
                val text = response.bodyAsText()
                val items = collectFeedItems(json.parseToJsonElement(text))
                // A rejected session is not an error: YouTube answers 200 with a sign-in page.
                val signedOut = items.isEmpty() && SIGNED_OUT_MARKERS.any { it in text }
                Log.i(TAG, "browse $browseId: HTTP ${response.status.value}, ${text.length} bytes, ${items.size} items, signedOut=$signedOut")
                Browse(items, signedOut)
            }.onFailure { Log.w(TAG, "browse $browseId failed", it) }.getOrDefault(Browse(emptyList(), false))

        /** One read's result: the entries found, and whether the page asked this session to sign in. */
        private data class Browse(val items: List<FeedItem>, val signedOut: Boolean)

        /**
         * Every list entry in a response, parsed by renderer key rather than by field name, so a
         * `lockupViewModel` (what YouTube serves today) and a legacy `videoRenderer` both land.
         * `toFeedItem` is the same parser the channel and search screens use.
         */
        private fun collectFeedItems(root: JsonElement): List<FeedItem> {
            val out = ArrayList<FeedItem>()
            fun walk(element: JsonElement) {
                when (element) {
                    is JsonObject -> {
                        element.toFeedItem(FeedItemOwner())?.let(out::add)
                        element.values.forEach(::walk)
                    }

                    is JsonArray -> element.forEach(::walk)
                    else -> Unit
                }
            }
            walk(root)
            return out.distinctBy { item ->
                when (item) {
                    is FeedItem.VideoItem -> item.video.id
                    is FeedItem.ShortItem -> item.video.id
                    is FeedItem.RelatedChannelItem -> item.channel.id
                    is FeedItem.PlaylistItem -> item.playlist.id
                    else -> item.toString()
                }
            }
        }

        /** Both video and Short entries, since history and likes carry each. */
        private fun List<FeedItem>.videos(isMusic: Boolean): List<AccountVideo> =
            mapNotNull { item ->
                val video =
                    when (item) {
                        is FeedItem.VideoItem -> item.video
                        is FeedItem.ShortItem -> item.video
                        else -> null
                    } ?: return@mapNotNull null
                AccountVideo(
                    id = video.id,
                    title = video.title,
                    channelName = video.channelName,
                    channelId = video.channelId,
                    thumbnail = video.thumbnailUrl,
                    duration = video.duration,
                    isMusic = isMusic,
                )
            }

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

