package cn.edu.szpu.istudy.pan.android

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun TrustedWebView(
    url: String,
    modifier: Modifier,
    isLogin: Boolean,
    onLogin: (Session, LoginCredentials?) -> Unit,
    onError: (UiText) -> Unit,
    onScrollChanged: (Boolean) -> Unit = {},
    takeSavedCredentials: () -> LoginCredentials? = { null },
) {
    val reportScroll by rememberUpdatedState(onScrollChanged)
    var error by remember { mutableStateOf<UiText?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var completed by remember { mutableStateOf(false) }
    var bootstrapping by remember { mutableStateOf(false) }
    var loginPageConnected by remember { mutableStateOf(false) }
    var automaticRejected by remember { mutableStateOf(false) }
    val schoolLogin = remember {
        SchoolLoginPage(takeSavedCredentials) { automaticRejected = true }
    }
    DisposableEffect(Unit) {
        onDispose {
            schoolLogin.disconnect()
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }
    LaunchedEffect(loading) {
        if (loading) {
            delay(30000.milliseconds)
            if (loading) {
                webView?.stopLoading()
                loading = false
                error = uiText(R.string.error_web_timeout)
            }
        }
    }
    Column(modifier) {
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (automaticRejected) {
            Text(
                stringResource(R.string.saved_login_failed),
                Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.error,
            )
        }
        error?.let {
            Text(it.asString(), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            Row(Modifier.padding(horizontal = 16.dp)) {
                TextButton(
                    onClick = {
                        error = null
                        loading = true
                        webView?.reload()
                    }
                ) {
                    Text(stringResource(R.string.retry))
                }
                TextButton(onClick = { error = null }) {
                    Text(stringResource(R.string.close))
                }
                // Dismissing the banner only clears the current alert without reloading or relaxing navigation rules.
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    webView = this
                    setOnScrollChangeListener { _, _, scrollY, _, _ -> reportScroll(scrollY > 0) }
                    // Official login and file preview require JavaScript; no native bridge is exposed.
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = object : TrustedNavigationClient(
                        onBlockedMainFrame = {
                            error = uiText(R.string.error_web_trust)
                            loading = false
                        }
                    ) {
                        override fun onPageStarted(
                            view: WebView,
                            address: String,
                            icon: Bitmap?,
                        ) {
                            loginPageConnected = false
                            loading = true
                            error = null
                        }

                        override fun onReceivedHttpError(
                            view: WebView,
                            request: WebResourceRequest,
                            response: WebResourceResponse,
                        ) {
                            if (request.isForMainFrame) {
                                loading = false
                                error = uiText(R.string.error_web_http, response.statusCode)
                            }
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            e: WebResourceError,
                        ) {
                            if (request.isForMainFrame) {
                                loading = false
                                error = uiText(R.string.error_web_load, e.description.toString())
                            }
                        }

                        override fun onPageFinished(view: WebView, address: String) {
                            loading = false
                            if (isLogin && isSchoolLoginPage(address) && view.url == address) {
                                bootstrapping = false
                                if (!loginPageConnected) {
                                    loginPageConnected = true
                                    schoolLogin.connect(view)
                                }
                                return
                            }
                            if (
                                !isLogin ||
                                address.toUri().host != "pan.istudy.szpu.edu.cn" ||
                                completed
                            ) return
                            if (!bootstrapping) {
                                // Upstream routes mobile UA to the mobile web UI after login, which
                                // omits desktop session globals. Keep mobile UA for login, then switch
                                // to desktop UA upon reaching the pan domain to read root variables.
                                bootstrapping = true
                                view.settings.userAgentString =
                                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/145.0.0.0 Safari/537.36"
                                view.loadUrl("$PAN/")
                                return
                            }
                            if (address.toUri().path != "/") return
                            view.evaluateJavascript(
                                """JSON.stringify({puid:typeof currentPuid==='undefined'?'':String(currentPuid),root:typeof rootdir==='undefined'?'':String(rootdir),enc:typeof encstr==='undefined'?'':String(encstr),token:typeof _token==='undefined'?'':String(_token),fid:typeof currentFid==='undefined'?'':String(currentFid),cx:typeof cx_p_token==='undefined'?'':String(cx_p_token)})"""
                            ) { value ->
                                val _ = runCatching {
                                    val j = JSONObject(JSONTokener(value).nextValue() as String)
                                    val parsed = Session.parse(j)
                                    val cookieToken =
                                        CookieManager.getInstance()
                                            .getCookie(PAN)
                                            .orEmpty()
                                            .split(';')
                                            .map { it.trim() }
                                            .firstOrNull { it.startsWith("cx_p_token=") }
                                            ?.substringAfter('=')
                                            .orEmpty()
                                    val s = parsed.copy(cx = parsed.cx.ifBlank { cookieToken })
                                    if (
                                        s.puid.isNotEmpty() &&
                                        s.enc.isNotEmpty() &&
                                        s.root.isNotEmpty()
                                    ) {
                                        completed = true
                                        onLogin(s, schoolLogin.acceptedCredentials)
                                    }
                                }
                            }
                        }
                    }
                    if (trustedUrl(url)) {
                        loadUrl(url)
                    } else {
                        onError(uiText(R.string.error_preview_trust))
                    }
                }
            },
        )
    }
}
