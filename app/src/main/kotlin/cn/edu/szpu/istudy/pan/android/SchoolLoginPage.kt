@file:OptIn(ExperimentalStdlibApi::class)

package cn.edu.szpu.istudy.pan.android

import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebView
import androidx.core.net.toUri
import java.util.UUID
import org.json.JSONObject

private const val PASSPORT = "https://passport.istudy.szpu.edu.cn"
internal val schoolLoginUrl =
    "$PASSPORT/mlogin?loginType=3&newversion=true&fid=1860&refer=${android.net.Uri.encode("$PAN/")}"

internal fun isSchoolLoginPage(address: String): Boolean {
    val uri = address.toUri()
    return uri.scheme == "https" &&
        uri.encodedAuthority == "passport.istudy.szpu.edu.cn" &&
        uri.path in listOf("/login", "/mlogin")
}

/** The port is transferred only to the official top-level passport origin. */
internal class SchoolLoginPage(
    private val takeSavedCredentials: () -> LoginCredentials?,
    private val onRejected: () -> Unit,
) {
    var acceptedCredentials: LoginCredentials? = null
        private set

    private var port: WebMessagePort? = null
    private var generation = 0

    fun disconnect() {
        generation++
        port?.close()
        port = null
    }

    fun connect(view: WebView) {
        disconnect()
        acceptedCredentials = null
        val page = generation
        val handshake = UUID.randomUUID().toString()
        view.evaluateJavascript(loginScript(handshake)) { installed ->
            if (page != generation || !isSchoolLoginPage(view.url.orEmpty())) return@evaluateJavascript
            if (installed != "true") {
                if (takeSavedCredentials() != null) onRejected()
                return@evaluateJavascript
            }
            val [native, browser] = view.createWebMessageChannel()
            port = native
            native.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                    if (page != generation) return
                    val data = runCatching { JSONObject(message.data.orEmpty()) }.getOrNull() ?: return
                    when (data.optString("event")) {
                        "ready" -> takeSavedCredentials()?.let {
                            port.postMessage(WebMessage(JSONObject()
                                .put("username", it.username)
                                .put("password", it.password)
                                .toString()))
                        }
                        "accepted" -> {
                            val username = data.optString("username")
                            val password = data.optString("password")
                            acceptedCredentials = ifOrNull(username.isNotBlank() && password.isNotEmpty()) {
                                LoginCredentials(username, password)
                            }
                        }
                        "rejected" -> {
                            acceptedCredentials = null
                            onRejected()
                        }
                    }
                }
            })
            view.postWebMessage(WebMessage(handshake, arrayOf(browser)), PASSPORT.toUri())
        }
    }
}

// Keep the school's login handler in charge of agreement prompts and captcha verification.
private fun loginScript(handshake: String) = """
    (() => {
        if (location.origin !== "$PASSPORT" ||
            !["/login", "/mlogin"].includes(location.pathname)) return false;
        const username = document.getElementById("uname");
        const password = document.getElementById("password");
        const button = document.getElementById("loginBtn");
        const school = document.getElementById("fid");
        if (!username || !password || !button || !school || !window.jQuery) return false;
        if (window.schoolDriveLoginInstalled) return false;
        window.schoolDriveLoginInstalled = true;
        let activePort;
        let automatic = null;
        const submissions = new WeakMap();
        const report = (event, fields = {}) => activePort?.postMessage(JSON.stringify({event, ...fields}));
        const loginRequest = settings => {
            const url = new URL(settings.url, location.href);
            return url.origin === location.origin && url.pathname === "/unitlogin";
        };
        jQuery(document).ajaxSend((event, request, settings) => {
            if (school.value === "1860" && loginRequest(settings)) {
                submissions.set(request, {username: username.value.trim(), password: password.value});
            }
        });
        function reject() {
            if (!automatic) return;
            if (username.value === automatic.username && password.value === automatic.password) {
                username.value = "";
                password.value = "";
            }
            automatic = null;
            report("rejected");
        }
        jQuery(document).ajaxSuccess((event, request, settings, data) => {
            const fields = submissions.get(request);
            if (!fields) return;
            if (data?.status && String(data.type) === "0") {
                automatic = null;
                report("accepted", fields);
            } else if (!data?.status || String(data.type) === "1") {
                reject();
            }
        });
        jQuery(document).ajaxError((event, request) => {
            if (submissions.has(request)) reject();
        });
        window.addEventListener("message", function connect(event) {
            if (event.data !== "$handshake" || !event.ports[0]) return;
            window.removeEventListener("message", connect);
            activePort = event.ports[0];
            activePort.onmessage = ({data}) => {
                if (username.value || password.value) return;
                automatic = JSON.parse(data);
                if (school.value !== "1860") {
                    reject();
                    return;
                }
                username.value = automatic.username;
                password.value = automatic.password;
                // Wait for the site's challenge to initialize before clicking Sign in.
                let attempts = 40;
                function submit() {
                    if (!automatic) return;
                    if (username.value !== automatic.username || password.value !== automatic.password) {
                        automatic = null;
                        return;
                    }
                    if (school.value !== "1860") reject();
                    else if (window.capInstance) button.click();
                    else if (--attempts > 0) setTimeout(submit, 200);
                    else reject();
                }
                submit();
            };
            report("ready");
        });
        return true;
    })()
""".trimIndent()
