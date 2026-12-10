package io.github.aedev.flow.data.auth

/**
 * The OAuth client this fork signs in with.
 *
 * It is the "TVs and Limited Input devices" client every YouTube client in the wild borrows
 * (SmartTube, yt-dlp, youtubei.js), and it is the only client type Google grants the device-flow
 * grant to without a registered per-app project. Swap both values here if you want the fork to
 * use your own Google Cloud project; nothing else in the sign-in path names a client.
 *
 * The scope pair is what the TV client is issued for: `gdata.youtube` for the account's own data
 * (subscriptions, playlists, history) and `youtube-paid-content` so a Premium account keeps its
 * formats. Both are what yt-dlp asks for with `--username oauth2`.
 */
internal object GoogleDeviceClient {
    const val CLIENT_ID = "861556708454-d6dlm3lh05idd8npek18k6be8ba3oc68.apps.googleusercontent.com"
    const val CLIENT_SECRET = "SboVhoG9s0rNafixCSGGKXAT"
    /**
     * Read + write superset, so a like or a comment can actually be posted. The public TVHTML5
     * client is the only Google OAuth client whose tokens InnerTube accepts; the pair above is
     * shipped verbatim by ytmusicapi, pytube, rustypipe and Kodi's YouTube plugin, and Google
     * does not treat the secret as confidential.
     */
    const val SCOPE = "http://gdata.youtube.com https://www.googleapis.com/auth/youtube"
}
