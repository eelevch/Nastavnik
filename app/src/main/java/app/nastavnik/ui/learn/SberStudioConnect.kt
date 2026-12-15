package app.nastavnik.ui.learn

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import app.nastavnik.NastavnikApp
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.GigaChatClient
import app.nastavnik.ai.KeyCheck
import app.nastavnik.ai.ModelPresets
import app.nastavnik.app
import app.nastavnik.ui.MascotIcon
import app.nastavnik.ui.mass.ChunkyButton
import app.nastavnik.ui.mass.ChunkyCard
import app.nastavnik.ui.mass.ChunkyStyle
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassIconButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * Компактный баннер подключения бесплатного в РФ Сбер GigaChat по Сбер ID (без VPN).
 * Открывает [SberStudioConnectDialog] с автоматическим подхватом ключа без ручного копирования.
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
    var showManualInput by rememberSaveable { mutableStateOf(false) }
    var keyValue by rememberSaveable { mutableStateOf("") }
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
                keyValue = ""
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

    ChunkyCard(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = mc.greenSoft,
        borderColor = mc.green.copy(alpha = 0.55f),
        edgeColor = mc.greenEdge.copy(alpha = 0.45f),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(mc.green),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sparkle),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Бесплатный ИИ по Сбер ID",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                )
                Text(
                    text = "Работает в РФ без VPN · ключ подхватится сам",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                )
            }
        }

        ChunkyButton(
            text = "Войти по Сбер ID",
            onClick = {
                errorText = null
                connectedSuccess = false
                showSberWebDialog = true
            },
            modifier = Modifier.fillMaxWidth(),
            color = mc.green,
            edgeColor = mc.greenEdge,
            icon = R.drawable.ic_sparkle,
            enabled = !connecting,
            minHeight = 50.dp,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (showManualInput) "Скрыть поле ключа" else "Уже есть ключ? Вставить",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = mc.blue,
                modifier = Modifier.clickable { showManualInput = !showManualInput },
            )
            if (onMoreProviders != null) {
                Text(
                    text = "Другой провайдер",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = mc.inkSoft,
                    modifier = Modifier.clickable(onClick = onMoreProviders),
                )
            }
        }

        if (showManualInput) {
            OutlinedTextField(
                value = keyValue,
                onValueChange = { keyValue = it; errorText = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                label = { Text("Authorization Key") },
                placeholder = { Text("Вставь Base64-ключ из Sber Studio") },
                shape = RoundedCornerShape(14.dp),
            )
            ChunkyButton(
                text = if (connecting) "Проверяю…" else "Подключить",
                onClick = { submitKey(keyValue) },
                modifier = Modifier.fillMaxWidth(),
                style = ChunkyStyle.Outline,
                color = mc.green,
                textColor = mc.greenEdge,
                icon = R.drawable.ic_check,
                enabled = !connecting && keyValue.isNotBlank(),
                minHeight = 46.dp,
            )
        }

        if (connecting) LinearProgressIndicator(Modifier.fillMaxWidth(), color = mc.green)
        errorText?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = mc.red)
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

  // 1) Clipboard hooks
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

  // 2) Same-origin fetch response scanner (zero-copy capture)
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

  // 3) XMLHttpRequest response scanner (zero-copy capture)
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

  // 4) Visual hint style (NEVER auto-clicks — purely highlights the next button)
  function ensureHintCss() {
    if (document.getElementById('nastavnik-hint-css')) return;
    var st = document.createElement('style');
    st.id = 'nastavnik-hint-css';
    st.textContent = '@keyframes nstPulse{0%,100%{box-shadow:0 0 0 3px #58CC02,0 0 0 7px rgba(88,204,2,0.32);}50%{box-shadow:0 0 0 4px #1CB0F6,0 0 0 11px rgba(28,176,246,0.22);}}' +
      '.nastavnik-hint{outline:3px solid #58CC02 !important;outline-offset:2px !important;animation:nstPulse 1.5s infinite !important;border-radius:10px !important;}';
    (document.head || document.documentElement).appendChild(st);
  }

  var lastStage = '';
  function scanDomAndStage() {
    try {
      ensureHintCss();
      // Scan inputs, dialogs, modals, code blocks for generated key
      var nodes = document.querySelectorAll('input, textarea, [role="dialog"], .modal, code, pre');
      for (var i = 0; i < nodes.length && i < 80; i++) {
        var el = nodes[i];
        if (el.value) scanText(String(el.value));
        if (el.textContent && el.textContent.length >= 44) scanText(el.textContent);
      }

      // Detect stage & highlight next target button (without clicking)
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
      outer: for (var g = 0; g < priorities.length; g++) {
        var kws = priorities[g];
        for (var b = 0; b < btns.length && b < 200; b++) {
          var bt = (btns[b].innerText || btns[b].textContent || '').trim().toLowerCase();
          if (!bt || bt.length > 60) continue;
          for (var k = 0; k < kws.length; k++) {
            if (bt.indexOf(kws[k]) !== -1) {
              btns[b].classList.add('nastavnik-hint');
              break outer;
            }
          }
        }
      }
    } catch (e) {}
  }

  var timer = null;
  function scheduleScan() {
    if (timer) return;
    timer = setTimeout(function() {
      timer = null;
      scanDomAndStage();
    }, 700);
  }

  if (document.documentElement && window.MutationObserver) {
    new MutationObserver(scheduleScan).observe(document.documentElement, {
      childList: true,
      subtree: true,
      characterData: true
    });
  }
  setTimeout(scanDomAndStage, 600);
})();
"""

/**
 * Полноэкранное встроенное окно входа по Сбер ID в Sber GigaChat Studio (`developers.sber.ru/studio/`):
 * - Доверяет сертификату НУЦ Минцифры через `network_security_config.xml`;
 * - Поддерживает бесшовный вход через приложение «СберБанк Онлайн» (`intent://`, `sberbankid://`);
 * - Автоматически перехватывает сгенерированный Authorization Key из `fetch`/`XHR`/DOM/буфера обмена
 *   без необходимости вручную копировать (с проверкой через `GigaChatClient.extractStrictAuthKey`);
 * - Подсвечивает следующую кнопку-шаг на странице (никогда не кликает за пользователя).
 */
@Composable
fun SberStudioConnectDialog(
    connecting: Boolean,
    connectedSuccess: Boolean = false,
    errorText: String?,
    onKeyDetected: (String) -> Unit,
    onFinishedSuccess: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnKeyDetected by rememberUpdatedState(onKeyDetected)
    val latestOnFinishedSuccess by rememberUpdatedState(onFinishedSuccess)
    val mc = MassColors.current

    var currentUrl by remember { mutableStateOf(GigaChatClient.STUDIO_URL) }
    var stage by remember { mutableStateOf("login") }
    var loadProgress by remember { mutableIntStateOf(15) }
    var localHint by remember { mutableStateOf<String?>(null) }
    var lastAutoSubmittedKey by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    val clipboardManager = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    LaunchedEffect(connectedSuccess) {
        if (connectedSuccess) {
            clearPrimaryClipSafe(clipboardManager)
            delay(1500)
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
        else -> "Нажми «Настройки API» → «Получить ключ» — я подхвачу его сам"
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
                    // Компактная шапка: закрыть · 3-шаговый индикатор · меню ⋯
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MassIconButton(R.drawable.ic_close, "Закрыть", size = 40.dp, onClick = {
                            if (!connecting) onDismiss()
                        })
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StepBar(activeStep = activeStep)
                            Text(
                                text = stepHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.inkSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box {
                            MassIconButton(R.drawable.ic_more, "Ещё", size = 40.dp, onClick = { menuOpen = true })
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Обновить страницу") },
                                    onClick = {
                                        menuOpen = false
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

                    if (loadProgress in 1..99 || connecting) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = mc.green)
                    } else {
                        HorizontalDivider(thickness = 2.dp, color = mc.border)
                    }

                    AndroidView(
                        factory = { webView },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )

                    HorizontalDivider(thickness = 2.dp, color = mc.border)

                    // Компактная нижняя строка вместо громоздкой кнопки
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(mc.surface)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        errorText?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = mc.red, textAlign = TextAlign.Center)
                        }
                        localHint?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = mc.orange, textAlign = TextAlign.Center)
                        }
                        if (connecting) {
                            Text(
                                text = "Ключ найден! Подключаю Сбер GigaChat…",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = mc.greenEdge,
                            )
                        } else {
                            Text(
                                text = "Ключ уже скопирован? Вставить",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = mc.blue,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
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
                                                localHint = "В буфере пока нет ключа. Нажми «Получить ключ» в настройках API — я подхвачу его сам."
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                // Радостный экран успеха с маскотом (закрывается сам через 1.5 сек)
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
                            MascotIcon(sizeDp = 88.dp)
                            Text(
                                text = "Готово! ИИ подключён",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = mc.greenEdge,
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

@Composable
private fun StepBar(activeStep: Int) {
    val mc = MassColors.current
    val steps = listOf(1 to "Вход", 2 to "Проект", 3 to "Ключ")
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEach { (num, label) ->
            val done = num < activeStep
            val current = num == activeStep
            val dotBg = when {
                done -> mc.green
                current -> mc.blue
                else -> mc.surfaceAlt
            }
            val textColor = when {
                done -> mc.greenEdge
                current -> mc.blue
                else -> mc.inkSoft
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(dotBg)
                        .then(if (!done && !current) Modifier.border(1.5.dp, mc.border, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = num.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = if (done || current) Color.White else mc.inkSoft,
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (current) FontWeight.ExtraBold else FontWeight.SemiBold,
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
    onStageChange: (String) -> Unit,
    onCopiedInJs: (String) -> Unit,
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
