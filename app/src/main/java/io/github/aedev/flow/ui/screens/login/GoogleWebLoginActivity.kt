package io.github.aedev.flow.ui.screens.login

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dagger.hilt.android.AndroidEntryPoint
import io.github.aedev.flow.R
import io.github.aedev.flow.data.auth.GoogleAccountRepository
import javax.inject.Inject

/**
 * The sign-in ytm-rs does: Google's own sign-in page in a webview, then the session cookie.
 *
 * The device-code route works but is a second device and a code. This is the shape people expect:
 * type the password here, and once the page lands back on YouTube the `SAPISID` cookie is handed to
 * [GoogleAccountRepository], which InnerTube already signs requests with.
 */
@AndroidEntryPoint
class GoogleWebLoginActivity : ComponentActivity() {

    @Inject lateinit var account: GoogleAccountRepository

    private var loading by mutableStateOf(true)
    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(WebView(this).also { webView = it }, true)
        webView?.settings?.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
        }

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column(
                        Modifier.fillMaxSize().statusBarsPadding(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.google_account_sign_in),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                            TextButton(onClick = { finish() }) {
                                Text(stringResource(R.string.google_account_cancel))
                            }
                        }
                        if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        AndroidView(
                            modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                            factory = { context ->
                                (webView ?: WebView(context).also { webView = it }).apply {
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                    setBackgroundColor(Color.TRANSPARENT)
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                            loading = true
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            loading = false
                                            harvest(view, url)
                                        }
                                    }
                                    loadUrl(SIGN_IN_URL)
                                }
                            },
                            onRelease = { it.destroy() },
                        )
                    }
                }
            }
        }
    }

    /** Once the flow is back on YouTube with a session cookie, the login is done. */
    private fun harvest(view: WebView?, url: String?) {
        val landed = url?.contains("youtube.com") == true
        if (!landed) return
        val cookie = CookieManager.getInstance().getCookie("https://www.youtube.com") ?: return
        if ("SAPISID" !in cookie) return
        account.signInWithCookie(cookie)
        view?.stopLoading()
        finish()
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    private companion object {
        /**
         * Google's plain account page with a YouTube destination — the same URL ytm-rs opens, not an
         * OAuth authorize URL, which is the kind Google refuses inside an embedded webview.
         */
        const val SIGN_IN_URL =
            "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F"
    }
}
