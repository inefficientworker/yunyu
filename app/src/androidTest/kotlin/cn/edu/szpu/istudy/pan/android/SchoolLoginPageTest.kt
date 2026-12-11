@file:OptIn(ExperimentalStdlibApi::class)

package cn.edu.szpu.istudy.pan.android

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SchoolLoginPageTest {
    @Test
    fun savedCredentialsWaitForVerificationAndCaptureAcceptedSubmission() = exerciseLogin(true)

    @Test
    fun rejectedSavedCredentialsAreClearedForManualEntry() = exerciseLogin(false)

    private fun exerciseLogin(accept: Boolean) {
        var diagnostic = ""
        val filled = CountDownLatch(1)
        val submitted = CountDownLatch(1)
        val rejected = CountDownLatch(1)
        val saved = LoginCredentials("school-test", "dummy-password")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val page = SchoolLoginPage({ saved }) {
            rejected.countDown()
        }
        lateinit var web: WebView
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                web = WebView(activity)
                activity.setContentView(web)
                web.settings.javaScriptEnabled = true
                web.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? = ifOrNull(request.isForMainFrame) {
                        WebResourceResponse("text/html", "UTF-8", fixture.byteInputStream())
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        page.connect(view)
                    }
                }
                web.loadUrl(schoolLoginUrl)
            }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (filled.count != 0L && System.nanoTime() < deadline) {
                instrumentation.runOnMainSync {
                    web.evaluateJavascript("[location.href, location.origin, window.schoolDriveLoginInstalled === true, window.challengeOpened === true]") {
                        diagnostic = it
                        if (it.endsWith(",true]")) {
                            filled.countDown()
                        }
                    }
                }
                filled.await(100, TimeUnit.MILLISECONDS)
            }
            assertTrue("The official sign-in handler should open the challenge: $diagnostic", filled.count == 0L)
            instrumentation.runOnMainSync {
                web.evaluateJavascript("verify($accept)") {
                    assertEquals("true", it)
                    submitted.countDown()
                }
            }
            assertTrue(submitted.await(5, TimeUnit.SECONDS))
            if (accept) {
                while (System.nanoTime() < deadline) {
                    var captured = false
                    instrumentation.runOnMainSync {
                        captured = page.acceptedCredentials != null
                    }
                    if (captured) break
                    Thread.sleep(25)
                }
                instrumentation.runOnMainSync {
                    val credentials = page.acceptedCredentials
                    assertNotNull(credentials)
                    assertEquals(saved.username, credentials?.username)
                    assertEquals(saved.password, credentials?.password)
                }
            } else {
                assertTrue(rejected.await(5, TimeUnit.SECONDS))
            }
            scenario.onActivity {
                page.disconnect()
                it.setContentView(android.view.View(it))
                web.destroy()
            }
        }
    }

    // Emulate the school's DOM and jQuery login events without an account or network.
    private val fixture = """
        <input id="uname"><input id="password" type="password">
        <input id="fid" value="1860">
        <button id="loginBtn" onclick="window.challengeOpened = true">Sign in</button>
        <script>
          window.capInstance = {};
          const handlers = {};
          window.jQuery = () => ({
            ajaxSend: handler => handlers.send = handler,
            ajaxSuccess: handler => handlers.success = handler,
            ajaxError: handler => handlers.error = handler
          });
          function verify(accept) {
            const u = document.getElementById("uname"), p = document.getElementById("password");
            if (!challengeOpened || u.value !== "school-test" || p.value !== "dummy-password") {
                return false;
            }
            const request = {}, settings = {url: "/unitlogin"};
            handlers.send(null, request, settings);
            handlers.success(null, request, settings, {status: accept, type: accept ? 0 : 1});
            return accept || (!u.value && !p.value);
          }
        </script>
    """.trimIndent()
}
