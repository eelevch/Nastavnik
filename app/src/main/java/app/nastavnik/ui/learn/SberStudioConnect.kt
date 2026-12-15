package app.nastavnik.ui.learn

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.nastavnik.NastavnikApp
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.GigaChatClient
import app.nastavnik.ai.KeyCheck
import app.nastavnik.ai.ModelPresets
import app.nastavnik.app
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.RoundIconButton
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Проверяет ключ авторизации Сбер GigaChat через реальный OAuth-обмен и список моделей,
 * и только при успехе сохраняет провайдера `AiProvider.GIGACHAT` и ключ в защищённое хранилище.
 */
suspend fun connectAndVerifyGigaChatKey(host: NastavnikApp, rawKey: String): Result<Unit> {
    val normalized = GigaChatClient.normalizeBasicKey(rawKey)
    if (normalized.isBlank()) {
        return Result.failure(IllegalArgumentException("Вставь или скопируй Authorization Key из Sber Studio"))
    }
    val defaultModel = ModelPresets.defaultMentor(AiProvider.GIGACHAT)
    return try {
        val check = withContext(Dispatchers.IO) {
            host.gigaChat.checkKey(normalized, defaultModel)
        }
        when (check) {
            is KeyCheck.Ok, is KeyCheck.ModelMissing -> {
                host.settings.setProvider(AiProvider.GIGACHAT)
                host.settings.setModel(defaultModel, AiProvider.GIGACHAT)
                host.settings.setCleanModel(ModelPresets.defaultClean(AiProvider.GIGACHAT), AiProvider.GIGACHAT)
                host.settings.setApiKey(normalized, AiProvider.GIGACHAT)
                Result.success(Unit)
            }
            is KeyCheck.Failed -> Result.failure(IllegalArgumentException(check.message))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiException) {
        Result.failure(IllegalArgumentException(e.userMessage))
    } catch (e: Exception) {
        Result.failure(IllegalArgumentException(e.message ?: "Не удалось проверить ключ GigaChat"))
    }
}

/**
 * Карточка подключения бесплатного в РФ без VPN Сбер GigaChat по Сбер ID:
 * - Главная кнопка открывает встроенное окно входа по Сбер ID (`developers.sber.ru/studio/`)
 *   с автоматическим подхватом скопированного ключа в 1 клик;
 * - Опционально раскрывается поле для ручной вставки уже имеющегося ключа.
 */
@Composable
fun GigaChatQuickSetupCard(
    onConnected: () -> Unit = {},
    onMoreProviders: (() -> Unit)? = null,
    onOpenOfflinePractice: (() -> Unit)? = null,
    onOpenOfflineLab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()

    var showSberWebDialog by rememberSaveable { mutableStateOf(false) }
    var showManualInput by rememberSaveable { mutableStateOf(false) }
    var keyValue by rememberSaveable { mutableStateOf("") }
    var connecting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun submitKey(candidate: String) {
        if (connecting) return
        connecting = true
        errorText = null
        scope.launch {
            val res = connectAndVerifyGigaChatKey(host, candidate)
            connecting = false
            res.onSuccess {
                keyValue = ""
                showSberWebDialog = false
                onConnected()
            }.onFailure { e ->
                errorText = e.message ?: "Не удалось подключить GigaChat"
            }
        }
    }

    if (showSberWebDialog) {
        SberStudioConnectDialog(
            connecting = connecting,
            errorText = errorText,
            onKeyDetected = { detectedKey -> submitKey(detectedKey) },
            onDismiss = { showSberWebDialog = false },
        )
    }

    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(24.dp))
            .border(1.dp, Brand.Accent.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brand.OkSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_sparkle), contentDescription = null, tint = Brand.Ok, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("Бесплатный ИИ по Сбер ID без VPN", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Text("Сбер GigaChat · 365 млн токенов физлицам бесплатно (с поддержкой фото тетрадей)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Text(
            "Нажми кнопку ниже: прямо внутри приложения откроется Sber Studio. Войди по Сбер ID → создай проект «GigaChat API» → нажми «Получить ключ» и «Скопировать» — Наставник сам подхватит и подключит его!",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        InkButton(
            text = "Войти по Сбер ID в приложении",
            modifier = Modifier.fillMaxWidth(),
            enabled = !connecting,
            icon = R.drawable.ic_sparkle,
            onClick = {
                errorText = null
                showSberWebDialog = true
            },
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LinkText(if (showManualInput) "Скрыть ввод ключа" else "Уже есть ключ? Вставить") {
                showManualInput = !showManualInput
            }
            if (onMoreProviders != null) {
                LinkText("Yandex AI / ProxyAPI / шлюз", onClick = onMoreProviders)
            }
        }

        if (showManualInput) {
            OutlinedTextField(
                value = keyValue,
                onValueChange = { keyValue = it; errorText = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                label = { Text("Authorization Key (GigaChat)") },
                placeholder = { Text("Вставь ключ Base64 из Sber Studio") },
            )
            InkButton(
                text = if (connecting) "Проверяю подключение…" else "Подключить ключ",
                modifier = Modifier.fillMaxWidth(),
                enabled = !connecting && keyValue.isNotBlank(),
                icon = R.drawable.ic_check,
                onClick = { submitKey(keyValue) },
            )
        }

        if (connecting) LinearProgressIndicator(Modifier.fillMaxWidth())
        errorText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Error) }

        if (onOpenOfflinePractice != null && onOpenOfflineLab != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton("Офлайн-урок", Modifier.weight(1f), icon = R.drawable.ic_target, onClick = onOpenOfflinePractice)
                SoftButton("Живые графики", Modifier.weight(1f), icon = R.drawable.ic_axes, onClick = onOpenOfflineLab)
            }
        }
    }
}

private const val SBER_CLIPBOARD_HOOK_JS = """
(function() {
  if (window.__nastavnikHooked) return;
  window.__nastavnikHooked = true;
  function report(val) {
    try {
      if (typeof val === 'string' && val.length >= 44 && val.length <= 300 && window.NastavnikSber) {
        window.NastavnikSber.onCopied(val);
      }
    } catch (e) {}
  }
  if (navigator.clipboard && navigator.clipboard.writeText) {
    const orig = navigator.clipboard.writeText.bind(navigator.clipboard);
    navigator.clipboard.writeText = function(text) {
      report(text);
      return orig(text);
    };
  }
  document.addEventListener('copy', function() {
    try {
      const sel = window.getSelection ? String(window.getSelection()) : '';
      if (sel) report(sel);
    } catch (e) {}
  }, true);
})();
"""

/**
 * Полноэкранное встроенное окно входа по Сбер ID в Sber GigaChat Studio (`developers.sber.ru/studio/`):
 * - Доверяет сертификату НУЦ Минцифры через `network_security_config.xml`;
 * - Поддерживает бесшовный вход через приложение «СберБанк Онлайн» (`intent://`, `sberbankid://`) с мягким откатом на СМС-вход;
 * - Автоматически перехватывает скопированный Authorization Key (`Base64("<uuid>:<uuid>")`) и сразу подключает ИИ,
 *   очищая куки веб-сессии после сохранения ключа в KeyStore.
 */
@Composable
fun SberStudioConnectDialog(
    connecting: Boolean,
    errorText: String?,
    onKeyDetected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnKeyDetected by rememberUpdatedState(onKeyDetected)

    var currentUrl by remember { mutableStateOf(GigaChatClient.STUDIO_URL) }
    var loadProgress by remember { mutableIntStateOf(15) }
    var localHint by remember { mutableStateOf<String?>(null) }
    var lastAutoSubmittedKey by remember { mutableStateOf("") }

    fun tryAutoPickup(raw: String?) {
        val strict = GigaChatClient.extractStrictAuthKey(raw) ?: return
        if (strict == lastAutoSubmittedKey) return
        lastAutoSubmittedKey = strict
        localHint = null
        wipeSberWebSession()
        latestOnKeyDetected(strict)
    }

    val clipboardManager = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    // Слушатель системного буфера обмена + проверка при возврате из внешнего браузера / СберБанк Онлайн
    DisposableEffect(clipboardManager, lifecycleOwner) {
        val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            val text = readPrimaryClipText(clipboardManager)
            tryAutoPickup(text)
        }
        clipboardManager?.addPrimaryClipChangedListener(clipListener)

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val text = readPrimaryClipText(clipboardManager)
                tryAutoPickup(text)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            runCatching { clipboardManager?.removePrimaryClipChangedListener(clipListener) }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val webView = remember(context) {
        createHardenedSberWebView(
            context = context,
            onUrlChange = { currentUrl = it },
            onProgress = { loadProgress = it },
            onCopiedInJs = { copied ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    tryAutoPickup(copied)
                }
            },
        ).also { it.loadUrl(GigaChatClient.STUDIO_URL) }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching { webView.destroy() }
        }
    }

    Dialog(
        onDismissRequest = { if (!connecting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Brand.Paper,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Шапка окна с подсказкой текущего шага
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RoundIconButton(R.drawable.ic_close, "Закрыть") {
                        if (!connecting) onDismiss()
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Вход по Сбер ID · GigaChat",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val stepText = if ("id.sber" in currentUrl || "sberbank.ru" in currentUrl) {
                            "Шаг 1 из 2: войди по Сбер ID (через СберБанк Онлайн или по СМС)"
                        } else {
                            "Шаг 2 из 2: проект GigaChat API → Настройки API → Получить ключ → Скопировать"
                        }
                        Text(
                            stepText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Brand.Accent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RoundIconButton(R.drawable.ic_refresh, "Обновить") {
                        webView.reload()
                    }
                    RoundIconButton(R.drawable.ic_open, "Открыть в браузере") {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GigaChatClient.STUDIO_URL)))
                        }
                    }
                }

                if (loadProgress in 1..99 || connecting) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider(color = Brand.Line)
                }

                // Встроенный WebView с кабинетом Sber Studio и входом по Сбер ID
                AndroidView(
                    factory = { webView },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )

                HorizontalDivider(color = Brand.Line)

                // Нижняя панель статуса автоподхвата и кнопки 1-клик подключения из буфера
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Brand.Paper)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    errorText?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Error)
                    }
                    localHint?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Theory)
                    }

                    if (connecting) {
                        Text(
                            "Ключ подхвачен! Проверяю подключение к Сбер GigaChat…",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Brand.Ok,
                        )
                    } else {
                        InkButton(
                            text = "Я скопировал ключ — подключить",
                            modifier = Modifier.fillMaxWidth(),
                            icon = R.drawable.ic_check,
                            onClick = {
                                val clipText = readPrimaryClipText(clipboardManager).orEmpty().trim()
                                val strict = GigaChatClient.extractStrictAuthKey(clipText)
                                val fallback = GigaChatClient.normalizeBasicKey(clipText)
                                when {
                                    strict != null -> {
                                        localHint = null
                                        wipeSberWebSession()
                                        latestOnKeyDetected(strict)
                                    }
                                    fallback.length >= 40 && !fallback.contains(' ') && !fallback.startsWith("http") -> {
                                        localHint = null
                                        wipeSberWebSession()
                                        latestOnKeyDetected(fallback)
                                    }
                                    else -> {
                                        localHint = "В буфере пока нет ключа. В проекте GigaChat API открой «Настройки API» → «Получить ключ» и нажми значок копирования."
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun readPrimaryClipText(cm: ClipboardManager?): String? = runCatching {
    val clip = cm?.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    clip.getItemAt(0).text?.toString()
}.getOrNull()

private fun wipeSberWebSession() {
    runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }
}

private fun isAllowedSberWebHost(host: String): Boolean {
    val h = host.lowercase()
    return h == "sber.ru" || h.endsWith(".sber.ru") ||
        h == "sberbank.ru" || h.endsWith(".sberbank.ru") ||
        h == "sberid.ru" || h.endsWith(".sberid.ru") ||
        h == "sberdevices.ru" || h.endsWith(".sberdevices.ru") ||
        h == "giga.chat" || h.endsWith(".giga.chat")
}

@SuppressLint("SetJavaScriptEnabled")
private fun createHardenedSberWebView(
    context: Context,
    onUrlChange: (String) -> Unit,
    onProgress: (Int) -> Unit,
    onCopiedInJs: (String) -> Unit,
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.databaseEnabled = true
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.setSupportMultipleWindows(false)
    filterTouchesWhenObscured = true

    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

    addJavascriptInterface(
        object {
            @JavascriptInterface
            fun onCopied(text: String) {
                if (GigaChatClient.extractStrictAuthKey(text) != null) {
                    onCopiedInJs(text)
                }
            }
        },
        "NastavnikSber",
    )

    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        runCatching {
            WebViewCompat.addDocumentStartJavaScript(
                this,
                SBER_CLIPBOARD_HOOK_JS,
                setOf("https://developers.sber.ru"),
            )
        }
    }

    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            onProgress(newProgress)
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
            request?.deny()
        }
    }

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            handleSberNavigation(context, view, request.url.toString())

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
            handleSberNavigation(context, view, url)

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            url?.let(onUrlChange)
            val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
            if (host.equals("developers.sber.ru", ignoreCase = true) &&
                !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            ) {
                view.evaluateJavascript(SBER_CLIPBOARD_HOOK_JS, null)
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            url?.let(onUrlChange)
            val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
            if (host.equals("developers.sber.ru", ignoreCase = true)) {
                view.evaluateJavascript(SBER_CLIPBOARD_HOOK_JS, null)
            }
            CookieManager.getInstance().flush()
        }
    }
}

private fun handleSberNavigation(context: Context, view: WebView, url: String): Boolean {
    if (url.startsWith("intent://", ignoreCase = true)) {
        val parsed = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull()
        if (parsed != null) {
            // Защита от intent redirection на внутренние компоненты
            parsed.addCategory(Intent.CATEGORY_BROWSABLE)
            parsed.component = null
            parsed.selector = null
            val launched = runCatching {
                context.startActivity(parsed)
                true
            }.getOrDefault(false)
            if (!launched) {
                val fallback = parsed.getStringExtra("browser_fallback_url")
                if (!fallback.isNullOrBlank() && fallback.startsWith("https://", ignoreCase = true)) {
                    view.loadUrl(fallback)
                }
            }
        }
        return true
    }

    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
    val scheme = uri.scheme?.lowercase().orEmpty()
    if (scheme != "https" && scheme != "http") {
        // Deep-link входа через приложение СберБанк Онлайн (sberbankid://, sbolonline:// и т.п.)
        runCatching {
            val ext = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(ext)
        }
        return true
    }

    val host = uri.host.orEmpty()
    if (!isAllowedSberWebHost(host)) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return true
    }
    return false
}
