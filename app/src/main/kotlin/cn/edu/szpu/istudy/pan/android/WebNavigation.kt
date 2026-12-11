package cn.edu.szpu.istudy.pan.android

import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri

fun trustedUrl(url: String): Boolean {
    val u = url.toUri()
    val host = u.host.orEmpty()
    return u.scheme == "https" &&
        (host == "istudy.szpu.edu.cn" ||
            host.endsWith(".istudy.szpu.edu.cn") ||
            host == "chaoxing.com" ||
            host.endsWith(".chaoxing.com"))
}

/** Navigation restrictions apply to every frame; only main-frame failures affect the page UI. */
internal open class TrustedNavigationClient(private val onBlockedMainFrame: () -> Unit) :
    WebViewClient() {
    final override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val address = request.url
        if (trustedUrl(address.toString())) return false

        if (request.isForMainFrame) {
            // Upstream mobile login redirects from HTTPS to HTTP on official domains. Upgrade
            // main-frame HTTP navigations to HTTPS, while blocking subframe HTTP requests so
            // loadUrl never promotes a subframe navigation into the main frame.
            if (address.scheme == "http") {
                val secure = address.buildUpon().scheme("https").build().toString()
                if (trustedUrl(secure)) {
                    view.loadUrl(secure)
                    return true
                }
            }
            onBlockedMainFrame()
        }
        // In particular, reject Chaoxing's hidden jsbridge iframe without executing
        // native commands or treating its notification as a page-load failure.
        return true
    }
}
