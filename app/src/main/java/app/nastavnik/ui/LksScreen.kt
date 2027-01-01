package app.nastavnik.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.grades.LksExtract
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive

const val LKS_URL = "https://lks.siriusuniversity.ru"

internal fun isAllowedLksWebUrl(url: String?): Boolean {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return false
    val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
    if (host.isEmpty()) return false
    return host == "lks.siriusuniversity.ru" || host.endsWith(".siriusuniversity.ru") ||
        host.endsWith(".yandexcloud.net") || host.endsWith(".yandex.ru") || host.endsWith(".yandex.net")
}

/**
 * Встроенное окно ЛКС. Сайт пускает только с российских адресов, поэтому работает именно с телефона.
 * Укреплённая песочница: без доступа к локальным файлам/контенту, защита от tapjacking (filterTouchesWhenObscured),
 * внешняя навигация открывается в браузере, а данные сессии зачищаются сразу после извлечения cookie.
 */
class LksWeb(private val context: android.content.Context, @Suppress("UNUSED_PARAMETER") private val onCapture: (String, String) -> Unit) {
    var onPage: ((String) -> Unit)? = null

    @SuppressLint("SetJavaScriptEnabled")
    val view: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        filterTouchesWhenObscured = true
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                return handleNavigation(request.url.toString())
            }

            @Suppress("OVERRIDE_DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                return handleNavigation(url)
            }

            private fun handleNavigation(url: String): Boolean {
                if (isAllowedLksWebUrl(url)) return false
                val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return true
                val scheme = uri.scheme?.lowercase().orEmpty()
                if (scheme == "https") {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                }
                return true
            }

            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean = true

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                url?.let { onPage?.invoke(it) }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                CookieManager.getInstance().flush()
                onPage?.invoke(url)
            }

            override fun onPageFinished(view: WebView, url: String) {
                CookieManager.getInstance().flush()
                onPage?.invoke(url)
            }
        }
    }

    fun wipeData() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            view.clearCache(true)
            view.clearFormData()
            view.clearHistory()
            android.webkit.WebStorage.getInstance().deleteAllData()
        }
    }

    fun load(url: String) { view.loadUrl(url) }

    /** Таблицы со страницы как JSON (или null). */
    fun extract(done: (String?) -> Unit) {
        view.evaluateJavascript(LksExtract.EXTRACT_JS) { raw ->
            done(runCatching { Json.parseToJsonElement(raw).jsonPrimitive.content }.getOrNull())
        }
    }
}

/**
 * Вход в ЛКС внутри приложения: на сайте капча, поэтому входит сам человек (почта, пароль, «я не робот»).
 * Галочку «Запомнить меня» ставим за него. Как только сайт пустил дальше страницы входа — берём куки
 * сессии, и дальше оценки приложение забирает само, без этого окна.
 */
@Composable
fun LksScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    val activity = context as? android.app.Activity
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Войди как обычно: почта, пароль и «я не робот». Это нужно один раз.") }
    var done by remember { mutableStateOf(false) }
    val web = remember { LksWeb(context) { _, _ -> } }

    BackHandler {
        if (web.view.canGoBack()) web.view.goBack() else onBack()
    }

    DisposableEffect(activity) {
        val isRelease = !BuildConfig.DEBUG
        if (isRelease && activity != null) {
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (isRelease && activity != null) {
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    DisposableEffect(Unit) {
        fun tryCaptureCookies(url: String) {
            if (done) return
            val path = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault("")
            if (path.startsWith("/login")) {
                // «Запомнить меня» — чтобы сессия жила долго и входить приходилось редко.
                web.view.evaluateJavascript("(function(){var r=document.querySelector(\"input[name='remember']\");if(r&&!r.checked){r.click();}})()", null)
                return
            }
            if (url.startsWith(LKS_URL)) {
                CookieManager.getInstance().flush()
                val cookies = CookieManager.getInstance().getCookie(LKS_URL).orEmpty()
                if (cookies.isNotBlank()) {
                    done = true
                    status = "Проверяю вход и забираю оценки…"
                    scope.launch {
                        runCatching { app.grades.connectLksSession(cookies) }
                        if (app.grades.needLogin.value) {
                            // Ещё не завершился вход (промежуточный редирект) — продолжаем в этом же окне.
                            app.settings.clearLks()
                            done = false
                            status = "Заверши вход в ЛКС на странице ниже."
                        } else {
                            runCatching { web.wipeData() }
                            onDone()
                        }
                    }
                }
            }
        }

        web.onPage = { url -> tryCaptureCookies(url) }
        web.load("$LKS_URL/login")
        onDispose {
            web.onPage = null
            runCatching { (web.view.parent as? android.view.ViewGroup)?.removeView(web.view) }
            web.wipeData()
            runCatching { web.view.destroy() }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RoundIconButton(R.drawable.ic_arrow_back, "Назад") { if (web.view.canGoBack()) web.view.goBack() else onBack() }
            Column(Modifier.weight(1f)) {
                Text("Вход в ЛКС", style = MaterialTheme.typography.titleLarge)
                Text(status, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
            }
        }
        Box(Modifier.weight(1f).navigationBarsPadding()) {
            AndroidView(factory = { web.view }, modifier = Modifier.fillMaxSize())
        }
    }
}
