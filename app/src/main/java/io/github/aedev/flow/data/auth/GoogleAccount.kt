package io.github.aedev.flow.data.auth

/**
 * A device-flow code the user types at [verificationUrl] to authorise this app against their
 * Google account. The app polls until the code is accepted or [expiresAtMs] passes.
 */
data class GoogleDeviceCode(
    val userCode: String,
    val verificationUrl: String,
    val deviceCode: String,
    val intervalSeconds: Long,
    val expiresAtMs: Long,
)

/** What the Google account section shows; one state per sign-in phase. */
sealed interface GoogleAccountState {
    data object SignedOut : GoogleAccountState

    data class Pending(val code: GoogleDeviceCode) : GoogleAccountState

    /** [label] is the channel name once InnerTube has confirmed the token, null while it is unknown. */
    data class SignedIn(val label: String?) : GoogleAccountState

    data class Failed(val reason: String) : GoogleAccountState
}

/** The one-line result of a manual account sync, shown in the snackbar. */
sealed interface GoogleSyncMessage {
    data object Nothing : GoogleSyncMessage

    /** A pull happened only [ageMs] ago, so nothing was fetched; the row says when. */
    data class Fresh(val ageMs: Long) : GoogleSyncMessage

    /** The session was refused: YouTube answered with a sign-in page, so nothing could be read. */
    data object SessionRefused : GoogleSyncMessage

    data class Synced(
        val channels: Int,
        val likedVideos: Int,
        val history: Int,
        val homeFeed: Int,
    ) : GoogleSyncMessage
}
