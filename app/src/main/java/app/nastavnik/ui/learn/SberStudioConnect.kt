package app.nastavnik.ui.learn

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import app.nastavnik.BuildConfig
import app.nastavnik.NastavnikApp
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.GigaChatClient
import app.nastavnik.ai.ModelPresets
import app.nastavnik.app
import app.nastavnik.ui.Brand
import app.nastavnik.ui.mass.LocalMassPalette
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassButtonSize
import app.nastavnik.ui.mass.MassCard
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassErrorBox
import app.nastavnik.ui.mass.MassIconButton
import app.nastavnik.ui.mass.MassMascot
import app.nastavnik.ui.mass.MassTextField
import app.nastavnik.ui.mass.MassTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GigaChatConnectInfo(
    val visionAvailable: Boolean,
)

/**
 * Проверяет ключ авторизации Сбер GigaChat через OAuth-обмен и список моделей (`listModels`),
 * сохраняет ключ в защищённое хранилище и сообщает, доступна ли мультимодальная модель Pro/Max для фото.
 */
suspend fun connectAndVerifyGigaChatKeyWithInfo(host: NastavnikApp, rawKey: String): Result<GigaChatConnectInfo> {
    val normalized = GigaChatClient.normalizeBasicKey(rawKey)
    if (normalized.isBlank()) {
        return Result.failure(IllegalArgumentException("Вставь или скопируй ключ авторизации из Sber Studio"))
    }
    val defaultModel = ModelPresets.defaultMentor(AiProvider.GIGACHAT)
    return try {
        val models = withContext(Dispatchers.IO) {
            host.gigaChat.listModels(normalized)
        }
        val visionOk = models.isEmpty() || models.any { GigaChatClient.supportsImages(it) }
        host.settings.setProvider(AiProvider.GIGACHAT)
        host.settings.setModel(defaultModel, AiProvider.GIGACHAT)
        host.settings.setCleanModel(ModelPresets.defaultClean(AiProvider.GIGACHAT), AiProvider.GIGACHAT)
        host.settings.setApiKey(normalized, AiProvider.GIGACHAT)
        Result.success(GigaChatConnectInfo(visionAvailable = visionOk))
    } catch (e: CancellationException) {
        throw e
    } catch (e: AiException) {
        Result.failure(IllegalArgumentException(e.userMessage))
    } catch (_: Exception) {
        Result.failure(IllegalArgumentException("Не удалось проверить ключ GigaChat. Проверь интернет и попробуй снова."))
    }
}

suspend fun connectAndVerifyGigaChatKey(host: NastavnikApp, rawKey: String): Result<Unit> =
    connectAndVerifyGigaChatKeyWithInfo(host, rawKey).map { }

/**
 * Компактная спокойная карточка подключения бесплатного Сбер GigaChat по Сбер ID («Тихая полка»).
 */
@Composable
fun AiConnectBanner(
    modifier: Modifier = Modifier,
    onConnected: () -> Unit = {},
    onMoreProviders: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    var showSberWebDialog by rememberSaveable { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var connectedSuccess by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun submitKey(candidate: String) {
        if (connecting) return
        connecting = true
        errorText = null
        scope.launch {
            val res = connectAndVerifyGigaChatKey(host, candidate)
            connecting = false
            res.onSuccess {
                if (showSberWebDialog) {
                    connectedSuccess = true
                } else {
                    onConnected()
                }
            }.onFailure { e ->
                errorText = e.message ?: "Не удалось подключить GigaChat"
            }
        }
    }

    if (showSberWebDialog) {
        SberStudioConnectDialog(
            connecting = connecting,
            connectedSuccess = connectedSuccess,
            errorText = errorText,
            onKeyDetected = { detectedKey -> submitKey(detectedKey) },
            onFinishedSuccess = {
                connectedSuccess = false
                showSberWebDialog = false
                onConnected()
            },
            onDismiss = {
                connectedSuccess = false
                showSberWebDialog = false
            },
        )
    }

    MassCard(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = mc.surface,
        borderColor = mc.lineStrong,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(mc.accentSoft)
                    .border(1.dp, mc.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkle),
                    contentDescription = null,
                    tint = mc.accentText,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Подключить бесплатный ИИ",
                    style = MaterialTheme.typography.titleSmall,
                    color = mc.ink,
                )
                Text(
                    text = "Вход по Сбер ID за 1 минуту · работает в РФ без VPN",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                )
            }
        }

        errorText?.let { err ->
            MassErrorBox(message = err)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MassButton(
                text = "Подключить по Сбер ID",
                onClick = {
                    errorText = null
                    connectedSuccess = false
                    showSberWebDialog = true
                },
                modifier = Modifier.weight(1f),
                kind = MassButtonKind.Primary,
                size = MassButtonSize.Medium,
            )
            if (onMoreProviders != null) {
                MassButton(
                    text = "Свой ключ",
                    onClick = onMoreProviders,
                    kind = MassButtonKind.Text,
                    size = MassButtonSize.Medium,
                )
            }
        }
    }
}

private const val SBER_AUTO_HOOK_JS = """
(function() {
  if (window.__nastavnikHookedV2) return;
  window.__nastavnikHookedV2 = true;

  var TOKEN_RE = /[A-Za-z0-9+\/_-]{60,240}={0,2}/g;
  var sent = Object.create(null);

  function postToApp(type, value) {
    try {
      if (window.NastavnikSberMsg && window.NastavnikSberMsg.postMessage) {
        window.NastavnikSberMsg.postMessage(JSON.stringify({ type: type, value: value }));
        return true;
      }
      if (window.NastavnikSber) {
        if (type === 'key' && window.NastavnikSber.onCopied) { window.NastavnikSber.onCopied(value); return true; }
        if (type === 'stage' && window.NastavnikSber.onStage) { window.NastavnikSber.onStage(value); return true; }
      }
    } catch (e) {}
    return false;
  }

  function scanText(val) {
    try {
      if (typeof val !== 'string' || val.length < 44 || val.length > 100000) return;
      if (!window.NastavnikSberMsg && !window.NastavnikSber) return;
      if (val.length <= 260 && /^[A-Za-z0-9+\/_-]+={0,2}$/.test(val.trim())) {
        var t = val.trim();
        if (!sent[t]) { sent[t] = 1; postToApp('key', t); }
        return;
      }
      var matches = val.match(TOKEN_RE);
      if (!matches) return;
      for (var i = 0; i < matches.length && i < 12; i++) {
        var m = matches[i];
        if (!sent[m]) {
          sent[m] = 1;
          postToApp('key', m);
        }
      }
    } catch (e) {}
  }

  try {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      var origWrite = navigator.clipboard.writeText.bind(navigator.clipboard);
      navigator.clipboard.writeText = function(text) {
        scanText(text);
        return origWrite(text);
      };
    }
  } catch (e) {}

  document.addEventListener('copy', function() {
    try {
      var sel = window.getSelection ? String(window.getSelection()) : '';
      if (sel) scanText(sel);
    } catch (e) {}
  }, true);

  try {
    if (window.fetch) {
      var origFetch = window.fetch.bind(window);
      window.fetch = function() {
        var args = arguments;
        return origFetch.apply(window, args).then(function(resp) {
          try {
            var u = (resp && resp.url) ? String(resp.url) : '';
            if (!u || u.indexOf('developers.sber.ru') !== -1 || u.charAt(0) === '/') {
              var ct = (resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '') : '';
              if (ct.indexOf('json') !== -1 || ct.indexOf('text') !== -1 || ct === '') {
                resp.clone().text().then(scanText).catch(function() {});
              }
            }
          } catch (e) {}
          return resp;
        });
      };
    }
  } catch (e) {}

  try {
    var origOpen = XMLHttpRequest.prototype.open;
    var origSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function(method, url) {
      this.__nstUrl = typeof url === 'string' ? url : '';
      return origOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function() {
      this.addEventListener('load', function() {
        try {
          if (this.responseType === '' || this.responseType === 'text') {
            scanText(this.responseText);
          }
        } catch (e) {}
      });
      return origSend.apply(this, arguments);
    };
  } catch (e) {}

  function ensureHintCss() {
    if (document.getElementById('nastavnik-hint-css')) return;
    var st = document.createElement('style');
    st.id = 'nastavnik-hint-css';
    st.textContent = '@keyframes nstPulse{0%,100%{box-shadow:0 0 0 3px #3346D3,0 0 0 7px rgba(51,70,211,0.28);}50%{box-shadow:0 0 0 4px #3346D3,0 0 0 11px rgba(51,70,211,0.16);}}' +
      '.nastavnik-hint{outline:3px solid #3346D3 !important;outline-offset:2px !important;animation:nstPulse 1.5s infinite !important;border-radius:10px !important;}';
    (document.head || document.documentElement).appendChild(st);
  }

  var lastStage = '';
  function scanDomAndStage() {
    try {
      ensureHintCss();
      var nodes = document.querySelectorAll('input, textarea, [role="dialog"], .modal, code, pre');
      for (var i = 0; i < nodes.length && i < 80; i++) {
        var el = nodes[i];
        if (el.value) scanText(String(el.value));
        if (el.textContent && el.textContent.length >= 44) scanText(el.textContent);
      }

      var btns = document.querySelectorAll('button, a, [role="button"]');
      var prev = document.querySelectorAll('.nastavnik-hint');
      for (var p = 0; p < prev.length; p++) prev[p].classList.remove('nastavnik-hint');

      var stage = 'project';
      var href = (window.location && window.location.href) ? window.location.href.toLowerCase() : '';
      var bodyText = (document.body && document.body.innerText) ? document.body.innerText.toLowerCase() : '';

      if (href.indexOf('id.sber') !== -1 || href.indexOf('login') !== -1 || bodyText.indexOf('войти по сбер id') !== -1) {
        stage = 'login';
      } else if (bodyText.indexOf('получить ключ') !== -1 || bodyText.indexOf('получить новый ключ') !== -1 || bodyText.indexOf('настройки api') !== -1 || bodyText.indexOf('authorization key') !== -1) {
        stage = 'key';
      } else {
        stage = 'project';
      }

      if (stage !== lastStage && (window.NastavnikSberMsg || (window.NastavnikSber && window.NastavnikSber.onStage))) {
        lastStage = stage;
        postToApp('stage', stage);
      }

      var priorities = [
        ['получить ключ', 'получить новый ключ', 'сгенерировать ключ'],
        ['настройки api'],
        ['gigachat api'],
        ['создать проект'],
        ['войти по сбер id', 'сбер id']
      ];

      var matched = null;
      for (var pr = 0; pr < priorities.length && !matched; pr++) {
        var words = priorities[pr];
        for (var b = 0; b < btns.length && !matched; b++) {
          var btn = btns[b];
          var txt = (btn.innerText || btn.textContent || '').trim().toLowerCase();
          if (!txt || txt.length > 60) continue;
          for (var w = 0; w < words.length; w++) {
            if (txt.indexOf(words[w]) !== -1) {
              var r = btn.getBoundingClientRect();
              if (r.width > 20 && r.height > 16) {
                matched = btn;
                break;
              }
            }
          }
        }
      }
      if (matched) matched.classList.add('nastavnik-hint');
    } catch (e) {}
  }

  if (document.body) {
    scanDomAndStage();
  }
  try {
    var obs = new MutationObserver(function() { scanDomAndStage(); });
    obs.observe(document.documentElement || document.body, { childList: true, subtree: true });
  } catch (e) {}
  setInterval(scanDomAndStage, 1200);
})();
"""

/**
 * Диалог входа по Сбер ID в стиле «Тихая полка» с защищённым `WebMessageListener`,
 * очисткой сессии/буфера обмена и индикатором 3 шагов («1. Вход → 2. Проект → 3. Ключ»).
 */
@Composable
fun SberStudioConnectDialog(
    connecting: Boolean,
    connectedSuccess: Boolean = false,
    errorText: String?,
    onKeyDetected: (String) -> Unit,
    onFinishedSuccess: () -> Unit = onDismissFallback,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = LocalMassPalette.current?.dark ?: Brand.dark
    var loadProgress by remember { mutableIntStateOf(0) }
    var currentUrl by remember { mutableStateOf(GigaChatClient.STUDIO_URL) }
    var stage by remember { mutableStateOf("login") }
    var localHint by remember { mutableStateOf<String?>(null) }
    var webLoadError by remember { mutableStateOf<String?>(null) }
    var manualKeyDraft by remember { mutableStateOf("") }
    var lastAutoSubmittedKey by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    val latestOnKeyDetected by rememberUpdatedState(onKeyDetected)
    val latestOnFinishedSuccess by rememberUpdatedState(onFinishedSuccess)

    val clipboardManager = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    LaunchedEffect(connectedSuccess) {
        if (connectedSuccess) {
            clearPrimaryClipSafe(clipboardManager)
            delay(1400)
            latestOnFinishedSuccess()
        }
    }

    fun tryAutoPickup(raw: String?) {
        val strict = GigaChatClient.extractStrictAuthKey(raw) ?: return
        if (strict == lastAutoSubmittedKey) return
        lastAutoSubmittedKey = strict
        localHint = null
        wipeSberWebSession()
        clearPrimaryClipSafe(clipboardManager)
        latestOnKeyDetected(strict)
    }

    DisposableEffect(clipboardManager, lifecycleOwner) {
        val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            tryAutoPickup(readPrimaryClipText(clipboardManager))
        }
        clipboardManager?.addPrimaryClipChangedListener(clipListener)

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                tryAutoPickup(readPrimaryClipText(clipboardManager))
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            runCatching { clipboardManager?.removePrimaryClipChangedListener(clipListener) }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val webView = remember(context) {
        val mainHandler = Handler(Looper.getMainLooper())
        createHardenedSberWebView(
            context = context,
            onUrlChange = { url ->
                currentUrl = url
                if ("id.sber" in url || "sberbank.ru" in url) {
                    stage = "login"
                } else if (stage == "login") {
                    stage = "project"
                }
            },
            onProgress = { loadProgress = it },
            onStageChange = { nextStage ->
                mainHandler.post { stage = nextStage }
            },
            onCopiedInJs = { copied ->
                mainHandler.post { tryAutoPickup(copied) }
            },
            onLoadError = { msg ->
                mainHandler.post { webLoadError = msg }
            },
        ).also { it.loadUrl(GigaChatClient.STUDIO_URL) }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.removeJavascriptInterface("NastavnikSber")
                if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                    WebViewCompat.removeWebMessageListener(webView, "NastavnikSberMsg")
                }
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.stopLoading()
                webView.destroy()
            }
            wipeSberWebSession()
        }
    }

    val activeStep = when (stage) {
        "login" -> 1
        "project" -> 2
        else -> 3
    }
    val stepHint = when (activeStep) {
        1 -> "Войди по Сбер ID (через приложение или по СМС)"
        2 -> "Открой или создай проект «GigaChat API»"
        else -> "Нажми «Настройки API» → «Получить ключ» — он подхватится сам"
    }

    Dialog(
        onDismissRequest = { if (!connecting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
        ),
    ) {
        MassTheme(dark = isDark) {
            val mc = MassColors.current
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = mc.bg,
                contentColor = mc.ink,
            ) {
                Box(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding(),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(mc.surface)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MassIconButton(
                                icon = R.drawable.ic_close,
                                contentDescription = "Закрыть",
                                onClick = { if (!connecting) onDismiss() },
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StepBar(activeStep = activeStep)
                                Text(
                                    text = stepHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.inkSoft,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box {
                                MassIconButton(
                                    icon = R.drawable.ic_more,
                                    contentDescription = "Ещё",
                                    onClick = { menuOpen = true },
                                )
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Обновить страницу") },
                                        onClick = {
                                            menuOpen = false
                                            webLoadError = null
                                            webView.reload()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Открыть в браузере") },
                                        onClick = {
                                            menuOpen = false
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GigaChatClient.STUDIO_URL)))
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        if ((loadProgress in 1..99 && webLoadError == null) || connecting) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = mc.accent,
                                trackColor = mc.line,
                            )
                        } else {
                            HorizontalDivider(thickness = 1.dp, color = mc.line)
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clipToBounds(),
                        ) {
                            if (webLoadError == null) {
                                AndroidView(
                                    factory = {
                                        webView.apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (loadProgress < 45) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(mc.bg),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.padding(24.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(28.dp),
                                                strokeWidth = 2.5.dp,
                                                color = mc.accent,
                                                trackColor = mc.line,
                                            )
                                            Text(
                                                text = "Открываю вход по Сбер ID…",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = mc.ink,
                                            )
                                            Text(
                                                text = "Если страница грузится дольше пары секунд, можно войти в обычном браузере — ключ подхватится сам.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = mc.inkSoft,
                                                textAlign = TextAlign.Center,
                                            )
                                            MassButton(
                                                text = "Открыть в браузере",
                                                kind = MassButtonKind.Outline,
                                                size = MassButtonSize.Medium,
                                                icon = R.drawable.ic_open,
                                                onClick = {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GigaChatClient.STUDIO_URL)))
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    MassCard(contentPadding = PaddingValues(16.dp)) {
                                        Text(
                                            text = "Открой Sber Studio в своём браузере",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = mc.ink,
                                        )
                                        Text(
                                            text = webLoadError!! + "\n\nВойди по Сбер ID в обычном браузере (Яндекс, Chrome или Салют) и скопируй ключ GigaChat API — «Наставник» подхватит его автоматически при возврате.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.inkSoft,
                                        )
                                        MassButton(
                                            text = "Открыть Sber Studio в браузере",
                                            kind = MassButtonKind.Primary,
                                            modifier = Modifier.fillMaxWidth(),
                                            icon = R.drawable.ic_open,
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GigaChatClient.STUDIO_URL)))
                                                }
                                            },
                                        )
                                        MassButton(
                                            text = "Попробовать снова здесь",
                                            kind = MassButtonKind.Outline,
                                            size = MassButtonSize.Medium,
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = {
                                                webLoadError = null
                                                webView.loadUrl(GigaChatClient.STUDIO_URL)
                                            },
                                        )
                                    }

                                    MassCard(contentPadding = PaddingValues(16.dp)) {
                                        Text(
                                            text = "Или вставь ключ Authorization Key вручную",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = mc.ink,
                                        )
                                        MassTextField(
                                            value = manualKeyDraft,
                                            onValueChange = { manualKeyDraft = it },
                                            placeholder = "Вставь скопированный ключ GigaChat…",
                                            onClear = if (manualKeyDraft.isNotEmpty()) ({ manualKeyDraft = "" }) else null,
                                        )
                                        MassButton(
                                            text = "Подключить ключ",
                                            enabled = manualKeyDraft.trim().length >= 20 && !connecting,
                                            kind = MassButtonKind.Secondary,
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = {
                                                val norm = GigaChatClient.normalizeBasicKey(manualKeyDraft)
                                                if (norm.isNotBlank()) {
                                                    localHint = null
                                                    wipeSberWebSession()
                                                    latestOnKeyDetected(norm)
                                                }
                                            },
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = mc.line)

                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(mc.surface)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            errorText?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = mc.danger, textAlign = TextAlign.Center)
                            }
                            localHint?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = mc.warning, textAlign = TextAlign.Center)
                            }
                            if (connecting) {
                                Text(
                                    text = "Ключ найден — подключаю Сбер GigaChat…",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = mc.success,
                                )
                            } else {
                                MassButton(
                                    text = "Ключ уже скопирован? Вставить из буфера",
                                    kind = MassButtonKind.Text,
                                    size = MassButtonSize.Medium,
                                    onClick = {
                                        val clipText = readPrimaryClipText(clipboardManager).orEmpty().trim()
                                        val strict = GigaChatClient.extractStrictAuthKey(clipText)
                                        val fallback = GigaChatClient.normalizeBasicKey(clipText)
                                        when {
                                            strict != null -> {
                                                localHint = null
                                                wipeSberWebSession()
                                                clearPrimaryClipSafe(clipboardManager)
                                                latestOnKeyDetected(strict)
                                            }
                                            fallback.length >= 40 && !fallback.contains(' ') && !fallback.startsWith("http") -> {
                                                localHint = null
                                                wipeSberWebSession()
                                                clearPrimaryClipSafe(clipboardManager)
                                                latestOnKeyDetected(fallback)
                                            }
                                            else -> {
                                                localHint = "В буфере пока нет ключа. Нажми «Получить ключ» в настройках API — он подхватится сам."
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }

                    if (connectedSuccess) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(mc.bg.copy(alpha = 0.96f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(32.dp),
                            ) {
                                MassMascot(
                                    sizeDp = 80.dp,
                                    mascotColorId = context.app.settings.mascotColor(),
                                )
                                Text(
                                    text = "Готово, ИИ подключён",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = mc.success,
                                )
                                Text(
                                    text = "Сбер GigaChat работает напрямую без VPN",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = mc.inkSoft,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val onDismissFallback: () -> Unit = {}

@Composable
private fun StepBar(activeStep: Int) {
    val mc = MassColors.current
    val steps = listOf(1 to "Вход", 2 to "Проект", 3 to "Ключ")
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEach { (num, label) ->
            val done = num < activeStep
            val current = num == activeStep
            val dotBg = when {
                done -> mc.success
                current -> mc.accent
                else -> mc.surfaceAlt
            }
            val dotFg = when {
                done || current -> mc.onAccent
                else -> mc.inkMuted
            }
            val textColor = when {
                done -> mc.success
                current -> mc.accentText
                else -> mc.inkMuted
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(dotBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (done) "✓" else num.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = dotFg,
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun readPrimaryClipText(cm: ClipboardManager?): String? = runCatching {
    val clip = cm?.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    clip.getItemAt(0).text?.toString()
}.getOrNull()

private fun clearPrimaryClipSafe(cm: ClipboardManager?) {
    if (cm == null) return
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cm.clearPrimaryClip()
        }
    }
}

private fun wipeSberWebSession() {
    runCatching {
        val cm = CookieManager.getInstance()
        if (BuildConfig.MASS) {
            cm.removeAllCookies(null)
            cm.flush()
            WebStorage.getInstance().deleteAllData()
        } else {
            // В Сириусе очищаем только cookies доменов Сбера, чтобы не затронуть другие WebView-сессии.
            listOf(
                "https://developers.sber.ru",
                "https://id.sber.ru",
                "https://online.sberbank.ru",
                "https://giga.chat",
            ).forEach { origin ->
                val raw = cm.getCookie(origin).orEmpty()
                raw.split(';').forEach { part ->
                    val name = part.substringBefore('=').trim()
                    if (name.isNotEmpty()) {
                        cm.setCookie(origin, "$name=; Max-Age=0; Path=/")
                    }
                }
            }
            cm.flush()
        }
    }
}

internal fun isAllowedSberWebHost(host: String): Boolean {
    val h = host.lowercase().trimEnd('.')
    if (h.isEmpty()) return false
    return h == "sber.ru" || h.endsWith(".sber.ru") ||
        h == "sberbank.ru" || h.endsWith(".sberbank.ru") ||
        h == "sberid.ru" || h.endsWith(".sberid.ru") ||
        h == "sberdevices.ru" || h.endsWith(".sberdevices.ru") ||
        h == "giga.chat" || h.endsWith(".giga.chat")
}

internal fun isAllowedSberWebUrl(url: String?): Boolean {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return false
    val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    return isAllowedSberWebHost(uri.host.orEmpty())
}

@SuppressLint("SetJavaScriptEnabled")
private fun createHardenedSberWebView(
    context: Context,
    onUrlChange: (String) -> Unit,
    onProgress: (Int) -> Unit,
    onStageChange: (String) -> Unit,
    onCopiedInJs: (String) -> Unit,
    onLoadError: (String) -> Unit = {},
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.setSupportMultipleWindows(false)
    filterTouchesWhenObscured = true

    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

    val useWebMessage = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    if (useWebMessage) {
        WebViewCompat.addWebMessageListener(
            this,
            "NastavnikSberMsg",
            setOf("https://developers.sber.ru"),
        ) { _, message, _, isMainFrame, _ ->
            if (!isMainFrame) return@addWebMessageListener
            val raw = message.data ?: return@addWebMessageListener
            val obj = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return@addWebMessageListener
            val type = obj.optString("type")
            val value = obj.optString("value")
            when (type) {
                "key" -> if (GigaChatClient.extractStrictAuthKey(value) != null) onCopiedInJs(value)
                "stage" -> if (value == "login" || value == "project" || value == "key") onStageChange(value)
            }
        }
    } else {
        addJavascriptInterface(
            object {
                @JavascriptInterface
                fun onCopied(text: String) {
                    if (GigaChatClient.extractStrictAuthKey(text) != null) {
                        onCopiedInJs(text)
                    }
                }

                @JavascriptInterface
                fun onStage(stage: String) {
                    if (stage == "login" || stage == "project" || stage == "key") {
                        onStageChange(stage)
                    }
                }
            },
            "NastavnikSber",
        )
    }

    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        runCatching {
            WebViewCompat.addDocumentStartJavaScript(
                this,
                SBER_AUTO_HOOK_JS,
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

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            url?.let(onUrlChange)
            val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
            if (host.equals("developers.sber.ru", ignoreCase = true) &&
                !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
            ) {
                view.evaluateJavascript(SBER_AUTO_HOOK_JS, null)
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            url?.let(onUrlChange)
            val host = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
            if (host.equals("developers.sber.ru", ignoreCase = true)) {
                view.evaluateJavascript(SBER_AUTO_HOOK_JS, null)
            }
            CookieManager.getInstance().flush()
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            if (request?.isForMainFrame == true) {
                onLoadError("Встроенному окну не удалось загрузить страницу Sber Studio (нет сети или сервер недоступен).")
            }
        }

        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
            // Строго отклоняем недоверенный TLS-сертификат (никаких handler.proceed()!) и предлагаем внешний браузер с сертификатом Минцифры.
            handler?.cancel()
            onLoadError("На этом устройстве встроенный Android WebView не доверяет сертификату Минцифры для сайтов Сбера.")
        }
    }
}

private fun handleSberNavigation(context: Context, view: WebView, url: String): Boolean {
    if (url.startsWith("intent://", ignoreCase = true)) {
        val parsed = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull()
        if (parsed != null) {
            parsed.addCategory(Intent.CATEGORY_BROWSABLE)
            parsed.component = null
            parsed.selector = null
            val launched = runCatching {
                context.startActivity(parsed)
                true
            }.getOrDefault(false)
            if (!launched) {
                val fallback = parsed.getStringExtra("browser_fallback_url")
                if (isAllowedSberWebUrl(fallback)) {
                    view.loadUrl(fallback!!)
                } else if (!fallback.isNullOrBlank() && fallback.startsWith("https://", ignoreCase = true)) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            }
        }
        return true
    }

    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
    val scheme = uri.scheme?.lowercase().orEmpty()
    if (scheme != "https" && scheme != "http") {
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
    if (scheme != "https" || !isAllowedSberWebHost(host)) {
        if (scheme == "https") {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        return true
    }
    return false
}
