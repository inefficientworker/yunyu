package cn.edu.szpu.istudy.pan.android

import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class WebNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Navigation(val url: String, val mainFrame: Boolean, val blocked: Boolean)

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findWebView(view.getChildAt(i))?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun loadPage(script: String): List<Navigation> {
        val requests = CopyOnWriteArrayList<Navigation>()
        val pageFinished = AtomicBoolean(false)
        compose.setContent {
            PanTheme {
                TrustedWebView(
                    // A rejected initial URL leaves the WebView idle; the fixture below
                    // exercises real navigation callbacks without contacting a server.
                    "about:blank",
                    Modifier.fillMaxSize(),
                    isLogin = false,
                    onLogin = { _, _ -> },
                    onError = {},
                )
            }
        }
        compose.runOnIdle {
            val webView = findWebView(compose.activity.window.decorView)!!
            webView.stopLoading()
            val client = webView.webViewClient
            webView.webViewClient =
                object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val blocked = client.shouldOverrideUrlLoading(view, request)
                        requests.add(
                            Navigation(request.url.toString(), request.isForMainFrame, blocked)
                        )
                        return blocked
                    }

                    override fun onPageStarted(view: WebView, url: String, icon: Bitmap?) =
                        client.onPageStarted(view, url, icon)

                    override fun onPageFinished(view: WebView, url: String) {
                        client.onPageFinished(view, url)
                        if (url == "https://pan.istudy.szpu.edu.cn/preview/test") {
                            pageFinished.set(true)
                        }
                    }
                }
            webView.loadDataWithBaseURL(
                "https://pan.istudy.szpu.edu.cn/preview/test",
                """<html><body><p>Slide preview</p><script>
                    window.testNavigation = function() { $script };
                    </script></body></html>""",
                "text/html",
                "UTF-8",
                null,
            )
        }
        compose.waitUntil(10_000) { pageFinished.get() }
        compose.runOnIdle {
            findWebView(compose.activity.window.decorView)!!.evaluateJavascript(
                "testNavigation()",
                null,
            )
        }
        compose.waitUntil(10_000) {
            requests.isNotEmpty()
        }
        compose.waitForIdle()
        return requests
    }

    @Test
    fun bridgeSubframeIsBlockedWithoutPageWarning() {
        val requests =
            loadPage(
                """var frame = document.createElement('iframe');
                frame.style.display = 'none';
                frame.src = 'jsbridge://NotificationReady';
                document.documentElement.appendChild(frame);"""
            )
        assertEquals(listOf(Navigation("jsbridge://NotificationReady", false, true)), requests)
        compose
            .onNodeWithText(compose.activity.getString(R.string.error_web_trust))
            .assertDoesNotExist()
        val body = AtomicReference<String>()
        compose.runOnIdle {
            findWebView(compose.activity.window.decorView)!!.evaluateJavascript(
                "document.body.innerText"
            ) {
                body.set(it)
            }
        }
        compose.waitUntil(10_000) {
            body.get() != null
        }
        assertEquals("\"Slide preview\"", body.get())
    }

    @Test
    fun untrustedMainFrameIsBlockedWithPageWarning() {
        val requests = loadPage("window.location.href = 'https://untrusted.invalid/';")
        assertEquals(listOf(Navigation("https://untrusted.invalid/", true, true)), requests)
        compose
            .onNodeWithText(compose.activity.getString(R.string.error_web_trust))
            .assertIsDisplayed()
        val previousAddress = AtomicReference<String>()
        compose.runOnIdle {
            previousAddress.set(findWebView(compose.activity.window.decorView)!!.url)
        }
        compose.onNodeWithText(compose.activity.getString(R.string.close)).performClick()
        compose
            .onNodeWithText(compose.activity.getString(R.string.error_web_trust))
            .assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(R.string.retry)).assertDoesNotExist()

        // Dismissal keeps the current page and does not grant navigation permission.
        val address = AtomicReference<String>()
        compose.runOnIdle {
            findWebView(compose.activity.window.decorView)!!.apply {
                address.set(url)
                evaluateJavascript("window.location.href = 'https://another.invalid/';", null)
            }
        }
        assertEquals(previousAddress.get(), address.get())
        compose.waitUntil(10_000) {
            requests.size == 2
        }
        assertEquals(Navigation("https://another.invalid/", true, true), requests.last())
        compose
            .onNodeWithText(compose.activity.getString(R.string.error_web_trust))
            .assertIsDisplayed()
    }

    @Test
    fun navigationPolicyPreservesFrameAndProtocolBoundaries() {
        compose.runOnIdle {
            val loads = mutableListOf<String>()
            val view =
                object : WebView(compose.activity) {
                    override fun loadUrl(url: String) {
                        loads.add(url)
                    }
                }
            var warnings = 0
            val client = TrustedNavigationClient { warnings++ }
            try {
                for (mainFrame in listOf(false, true)) {
                    for (url in
                    listOf(
                        "https://pan.istudy.szpu.edu.cn/preview/test",
                        "https://captcha.chaoxing.com/test",
                    )) {
                        assertFalse(
                            url,
                            client.shouldOverrideUrlLoading(view, request(url, mainFrame)),
                        )
                    }
                    for (url in
                    listOf(
                        "jsbridge://NotificationReady",
                        "intent://example/#Intent;scheme=https;end",
                        "file:///etc/passwd",
                        "content://example/private",
                        "javascript:alert(1)",
                        "https://untrusted.invalid/",
                        "https://chaoxing.com.evil.invalid/",
                        "https://chaoxing.com@evil.invalid/",
                        "http://untrusted.invalid/",
                    )) {
                        val previousWarnings = warnings
                        assertTrue(
                            url,
                            client.shouldOverrideUrlLoading(view, request(url, mainFrame)),
                        )
                        assertEquals(url, previousWarnings + if (mainFrame) 1 else 0, warnings)
                        assertTrue(url, loads.isEmpty())
                    }
                }
                val http = "http://pan.istudy.szpu.edu.cn/login?refer=drive"
                val previousWarnings = warnings
                assertTrue(client.shouldOverrideUrlLoading(view, request(http, false)))
                assertTrue("Subframes must never navigate the top-level WebView", loads.isEmpty())
                assertEquals(previousWarnings, warnings)
                assertTrue(client.shouldOverrideUrlLoading(view, request(http, true)))
                assertEquals(listOf("https://pan.istudy.szpu.edu.cn/login?refer=drive"), loads)
                assertEquals(previousWarnings, warnings)
                assertFalse(trustedUrl("jsbridge://NotificationReady"))
                assertFalse(trustedUrl(http))
            } finally {
                view.destroy()
            }
        }
    }

    private fun request(address: String, mainFrame: Boolean) =
        object : WebResourceRequest {
            override fun getUrl() = address.toUri()

            override fun isForMainFrame() = mainFrame

            override fun isRedirect() = false

            override fun hasGesture() = false

            override fun getMethod() = "GET"

            override fun getRequestHeaders() = emptyMap<String, String>()
        }
}
