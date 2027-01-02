package app.nastavnik.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.unit.sp
import app.nastavnik.ai.MentorActionKind
import app.nastavnik.ai.MentorPageAction
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.font.FontWeight
import app.nastavnik.theme.MentorVisionStyle
import kotlin.math.sin
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.Mark
import app.nastavnik.ai.QuickAction
import app.nastavnik.app
import app.nastavnik.ink.PageDrawer
import app.nastavnik.ink.Paper
import app.nastavnik.ink.Tool
import app.nastavnik.overlay.NoteColors
import app.nastavnik.overlay.SpeechInput
import app.nastavnik.session.AnswerUi
import app.nastavnik.session.AskKind
import app.nastavnik.study.ruPlural
import app.nastavnik.study.PracticeTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------- наставник ----------------

/** Быстрые вопросы наставнику: значок, название и что он сделает. */
internal class Ask(val action: QuickAction, val icon: Int, val title: String, val hint: String)

internal val ASKS = listOf(
    Ask(QuickAction.NEXT_STEP, R.drawable.ic_bulb, "Подсказка", "подскажет шаг"),
    Ask(QuickAction.FIND_ERROR, R.drawable.ic_search, "Где ошибка?", "проверит записи"),
    Ask(QuickAction.CHECK_ANSWER, R.drawable.ic_check, "Проверить ответ", "верно ли всё"),
    Ask(QuickAction.THEORY, R.drawable.ic_book, "Теория", "формулы и правила"),
    Ask(QuickAction.SHOW_STEP, R.drawable.ic_chevron, "Показать шаг", "ход решения"),
)

/**
 * Панель наставника в виде спокойного, чистого чата.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MentorPanel(
    ctl: NotebookController,
    listening: Boolean,
    voiceRms: Float,
    partialVoiceText: String,
    speechProblem: String?,
    onToggleVoice: () -> Unit,
    onAskExternal: (String, AskKind) -> Unit,
    onClose: () -> Unit,
    onCleanReady: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val speaker = context.app.speaker
    val isSpeaking by speaker.isSpeaking.collectAsState()

    var problem by remember { mutableStateOf<String?>(null) }
    var question by remember { mutableStateOf("") }
    var selectPages by remember { mutableStateOf(false) }
    var voiceOnly by rememberSaveable { mutableStateOf(false) }

    val mentorState by ctl.mentor.state.collectAsState()
    val effectiveAnswer = mentorState.answer ?: ctl.debugVisionAnswer
    val busy = mentorState.busy || (ctl.debugVisionAnswer?.streaming == true)
    var lastSpokenSeq by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val latestAnswer = ctl.chatMessages.lastOrNull { !it.isUser }?.answer ?: effectiveAnswer
    LaunchedEffect(voiceOnly, latestAnswer?.seq, latestAnswer?.streaming) {
        if (voiceOnly && latestAnswer != null && !latestAnswer.streaming && latestAnswer.seq != lastSpokenSeq && latestAnswer.marks.isNotEmpty()) {
            lastSpokenSeq = latestAnswer.seq
            speaker.speak(latestAnswer.marks.joinToString(". ") { it.text })
        }
    }

    fun ask(text: String, kind: AskKind) {
        val reason = context.app.settings.notReadyReason()
        if (reason != null) {
            problem = if (BuildConfig.MASS) {
                "$reason. Открой «Настройки» → «ИИ-наставник»."
            } else {
                "$reason. Открой настройки → «Нейросеть»."
            }
            return
        }
        problem = null
        onAskExternal(text, kind)
    }

    Box(modifier.glass(RoundedCornerShape(28.dp), 14.dp)) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides Brand.Ink,
        ) {
        Column(Modifier.fillMaxSize()) {
            // Верхняя шапка окна наставника: заголовок, голосовой режим, страницы, глазик, очистка и закрытие
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (voiceOnly) "Голосовой режим" else "Наставник", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!voiceOnly && ctl.chatMessages.isNotEmpty()) {
                        val count = ctl.chatMessages.count { it.isUser }
                        Text(
                            "$count ${if (count == 1) "вопрос" else if (count in 2..4) "вопроса" else "вопросов"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.InkSoft,
                        )
                    }
                }
                // Кнопка переключения в онли-голосовой режим (маскот на всю панель + формулы и боксы)
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (voiceOnly) Color(0xFF2563EB) else Brand.Accent.copy(alpha = 0.12f))
                        .clickable {
                            voiceOnly = !voiceOnly
                            if (!voiceOnly) {
                                if (listening) onToggleVoice()
                                speaker.stop()
                            }
                        }
                        .semantics { contentDescription = if (voiceOnly) "Выйти из голосового режима" else "Голосовой режим" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (voiceOnly) R.drawable.ic_note else R.drawable.ic_mic),
                        contentDescription = null,
                        tint = if (voiceOnly) Color.White else Brand.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                // Память всего предмета (RAG по прошлым конспектам того же предмета)
                if (!BuildConfig.MASS) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(if (ctl.subjectMemory) Brand.Accent.copy(alpha = 0.14f) else Brand.Ink.copy(alpha = 0.06f))
                            .border(
                                0.7.dp,
                                if (ctl.subjectMemory) Brand.Accent.copy(alpha = 0.4f) else Brand.Line.copy(alpha = 0.5f),
                                CircleShape,
                            )
                            .clickable { ctl.toggleSubjectMemory() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .semantics {
                                contentDescription = if (ctl.subjectMemory) {
                                    "Контекст предмета включён"
                                } else {
                                    "Контекст предмета выключен"
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_layers),
                            contentDescription = null,
                            tint = if (ctl.subjectMemory) Brand.Accent else Brand.InkSoft,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            "Предмет",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ctl.subjectMemory) Brand.Accent else Brand.InkSoft,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                // Контекст страниц ИЛИ индикатор режима «Без скрина» (переключаемый по нажатию)
                if (ctl.textOnlyChat) {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Brand.Accent)
                            .clickable { ctl.toggleTextOnlyChat() }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                            .semantics { contentDescription = "Режим без скриншота включён — нажми, чтобы вернуть скриншоты" },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_image_off), contentDescription = null, tint = Brand.OnAccent, modifier = Modifier.size(13.dp))
                        Text(
                            "Без скрина",
                            style = MaterialTheme.typography.labelSmall,
                            color = Brand.OnAccent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    Box(
                        Modifier
                            .clip(if (BuildConfig.MASS) RoundedCornerShape(6.dp) else CircleShape)
                            .background(Brand.Accent.copy(alpha = 0.12f))
                            .then(if (!BuildConfig.MASS) Modifier.clickable { selectPages = true } else Modifier)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        val count = if (BuildConfig.MASS) 1 else (ctl.selectedContextPages?.size ?: ctl.pages.size)
                        Text(
                            if (count <= 1) "Стр. ${ctl.index + 1}" else "$count стр.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Brand.Accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (ctl.ink.marks.isNotEmpty() || !ctl.marksVisible) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { ctl.toggleMarks() }
                            .semantics { contentDescription = if (ctl.marksVisible) "Скрыть выделение" else "Показать выделение" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(if (ctl.marksVisible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                            contentDescription = null,
                            tint = Brand.InkSoft,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                if (ctl.chatMessages.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { ctl.clearChat() }
                            .semantics { contentDescription = "Очистить чат" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_trash), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(17.dp))
                    }
                }
                // Крестик закрытия панели наставника
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose)
                        .semantics { contentDescription = "Закрыть наставника" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Brand.Ink, modifier = Modifier.size(18.dp))
                }
            }

            HorizontalDivider(color = Brand.Line.copy(alpha = 0.4f), thickness = 0.8.dp)

            if (ctl.examActive) {
                Box(Modifier.weight(1f).padding(14.dp)) {
                    ExamCard(ctl)
                }
                return@Column
            }

            (problem ?: speechProblem)?.let { p ->
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Column {
                        StatusLine(p, Tone.ERROR)
                        if (p.contains("настройки", ignoreCase = true)) LinkText("Открыть настройки", onClick = onSettings)
                    }
                }
            }

            // Центральная зона: онли-голосовой режим ИЛИ текстовый чат
            if (voiceOnly) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Большой живой маскот по центру — реагирует на голос и размышления
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clickable { onToggleVoice() }
                            .semantics { contentDescription = if (listening) "Остановить запись" else "Спросить голосом" },
                        contentAlignment = Alignment.Center,
                    ) {
                        MascotIcon(
                            thinking = busy,
                            speaking = isSpeaking,
                            listening = listening,
                            voiceLevel = voiceRms,
                            sizeDp = 148.dp,
                        )
                    }

                    val voiceStatus = when {
                        listening && partialVoiceText.isNotBlank() -> "«$partialVoiceText»"
                        listening -> "Слушаю тебя…"
                        busy -> latestAnswer?.status ?: "Думаю над задачей…"
                        isSpeaking -> "Объясняю голосом…"
                        else -> "Нажми на бота или микрофон, чтобы спросить"
                    }
                    Text(
                        voiceStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (listening || isSpeaking) Color(0xFF2563EB) else Brand.InkSoft,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VoiceWaveButton(
                            listening = listening,
                            voiceRms = voiceRms,
                            onClick = onToggleVoice,
                        )
                        if (isSpeaking) {
                            SoftButton("Стоп", icon = R.drawable.ic_close) { speaker.stop() }
                        }
                    }

                    // Ниже под маскотом — формулы, подсказки и переходы к выделенным боксам на листе
                    val marks = latestAnswer?.marks.orEmpty()
                    if (marks.isNotEmpty()) {
                        HorizontalDivider(color = Brand.Line.copy(alpha = 0.4f), thickness = 0.8.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            marks.forEachIndexed { i, m ->
                                CalmNoteCard(
                                    number = i + 1,
                                    m = m,
                                    topic = ctl.meta?.title.orEmpty(),
                                    streaming = latestAnswer?.streaming == true,
                                    isLatest = true,
                                    onLocate = { ctl.focusMark(i + 1) },
                                    onNotHere = { ctl.onMarkNotHere(i + 1) },
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            } else {
            // Центральная зона: если чат пуст — экран первого запуска с плитками; если есть сообщения — лента чата
            if (ctl.chatMessages.isEmpty()) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ctl.meta?.tasks?.takeIf { it.isNotEmpty() }?.let { VariantCard(it) }
                    if (ctl.textOnlyChat) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brand.Accent.copy(alpha = 0.09f))
                                .border(0.7.dp, Brand.Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(painterResource(R.drawable.ic_image_off), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(18.dp))
                            Text(
                                "Режим обычной переписки: сообщения уходят без скриншота листа. Нажми значок снимка внизу, чтобы вернуть проверку листа.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Brand.Ink,
                            )
                        }
                    } else {
                        Text(
                            "Быстрые действия:",
                            style = MaterialTheme.typography.labelMedium,
                            color = Brand.InkSoft,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                        )
                        ASKS.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { a ->
                                    AskTile(a, enabled = !busy, modifier = Modifier.weight(1f)) {
                                        ask(a.action.prompt, AskKind.QUICK)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(ctl.chatMessages.size, ctl.chatMessages.lastOrNull()?.answer?.marks?.size, ctl.chatMessages.lastOrNull()?.answer?.streaming) {
                    if (ctl.chatMessages.isNotEmpty()) {
                        listState.animateScrollToItem(ctl.chatMessages.lastIndex)
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 10.dp, bottom = 10.dp),
                ) {
                    items(ctl.chatMessages.size, key = { idx -> ctl.chatMessages[idx].id }) { idx ->
                        val msg = ctl.chatMessages[idx]
                        val isLatest = idx >= ctl.chatMessages.lastIndex - 1
                        Box(Modifier.fillMaxWidth().animateItem()) {
                            if (msg.isUser) {
                                UserChatBubble(msg)
                            } else {
                                AssistantChatBubble(
                                    ctl = ctl,
                                    msg = msg,
                                    isLatestTurn = isLatest,
                                    onSettings = onSettings,
                                    onCleanReady = onCleanReady,
                                    onRetry = { ask(msg.answer?.question.orEmpty(), msg.kind) },
                                )
                            }
                        }
                    }
                }
            }

            // Нижняя панель действий: быстрое меню, живой значок микрофона и компактный ввод своего вопроса
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brand.Glass.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Если чат уже ведётся и включён режим со скриншотом, прямо под ним ряд быстрых действий
                if (ctl.chatMessages.isNotEmpty() && !ctl.textOnlyChat) {
                    QuickAskChips(enabled = !busy, onAsk = ::ask)
                }

                // Индикатор распознавания речи на лету (живая фраза)
                androidx.compose.animation.AnimatedVisibility(
                    visible = listening && partialVoiceText.isNotBlank(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brand.Accent.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "«$partialVoiceText»",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.Accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Постоянная компактная строка (38dp): «без скриншота» + микрофон + инлайн-поле
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NoScreenshotToggleButton(
                        active = ctl.textOnlyChat,
                        onClick = { ctl.toggleTextOnlyChat() },
                    )
                    VoiceWaveButton(
                        listening = listening,
                        voiceRms = voiceRms,
                        onClick = onToggleVoice,
                    )

                    CompactInputField(
                        value = question,
                        onValueChange = { question = it },
                        onSend = {
                            if (question.isNotBlank()) {
                                ask(question.trim(), AskKind.USER)
                                question = ""
                            }
                        },
                        enabled = !busy,
                        placeholder = if (ctl.textOnlyChat) "Обычный чат (без скрина)…" else "Свой вопрос…",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            }
        }
        }
    }

    if (selectPages) {
        SelectPagesDialog(ctl) { selectPages = false }
    }
}

@Composable
private fun UserChatBubble(msg: NotebookController.MentorChatMessage) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        val label = when (msg.text) {
            QuickAction.NEXT_STEP.prompt -> "Подсказка"
            QuickAction.FIND_ERROR.prompt -> "Где ошибка?"
            QuickAction.CHECK_ANSWER.prompt -> "Проверить"
            QuickAction.THEORY.prompt -> "Теория"
            QuickAction.SHOW_STEP.prompt -> "Покажи шаг"
            QuickAction.SIMILAR.prompt -> "Похожая задача"
            else -> msg.text
        }
        val icon = when (msg.text) {
            QuickAction.NEXT_STEP.prompt -> R.drawable.ic_bulb
            QuickAction.FIND_ERROR.prompt -> R.drawable.ic_search
            QuickAction.CHECK_ANSWER.prompt -> R.drawable.ic_check
            QuickAction.THEORY.prompt -> R.drawable.ic_book
            QuickAction.SHOW_STEP.prompt -> R.drawable.ic_chevron
            QuickAction.SIMILAR.prompt -> R.drawable.ic_refresh
            else -> null
        }
        Box(
            Modifier.fillMaxWidth(0.86f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(
                Modifier
                    .wrapContentWidth()
                    .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                    .background(Brand.Ink.copy(alpha = if (Brand.dark) 0.14f else 0.06f))
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                if (icon != null) {
                    Icon(painterResource(icon), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(14.dp))
                }
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium.copy(color = Brand.Ink, fontWeight = FontWeight.Medium),
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

@Composable
private fun AssistantChatBubble(
    ctl: NotebookController,
    msg: NotebookController.MentorChatMessage,
    isLatestTurn: Boolean,
    onSettings: () -> Unit,
    onCleanReady: () -> Unit,
    onRetry: () -> Unit,
) {
    val answer = msg.answer
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            answer == null -> {
                ThinkingRow(msg.id, "Думаю…", ctl.detectedPageLines.size)
            }
            answer.errorText != null -> {
                StatusLine(answer.errorText, Tone.ERROR)
                if (answer.error?.needsSettings == true) {
                    LinkText("Открыть настройки", onClick = onSettings)
                } else {
                    SoftButton("Повторить", icon = R.drawable.ic_refresh, onClick = onRetry)
                }
            }
            else -> {
                if (answer.streaming && answer.marks.isEmpty() && answer.actions.isEmpty()) {
                    ThinkingRow(answer.seq, answer.status ?: "Думаю…", ctl.detectedPageLines.size)
                }
                answer.marks.forEachIndexed { i, m ->
                    CalmNoteCard(
                        number = i + 1,
                        m = m,
                        topic = ctl.meta?.title.orEmpty(),
                        streaming = answer.streaming,
                        isLatest = isLatestTurn,
                        onLocate = { ctl.focusMark(i + 1) },
                        onNotHere = { ctl.onMarkNotHere(i + 1) },
                    )
                }
                if (answer.actions.isNotEmpty() && !answer.streaming) {
                    PermissionCard(
                        actions = answer.actions,
                        state = ctl.actionStates[answer.seq] ?: "PENDING",
                        onApprove = { ctl.approveActions(answer) },
                        onDismiss = { ctl.dismissActions(answer) },
                    )
                }
                if (answer.streaming && (answer.marks.isNotEmpty() || answer.actions.isNotEmpty())) {
                    ThinkingRow(answer.seq, "Дописываю…", ctl.detectedPageLines.size)
                }
                if (answer.done && !answer.streaming && isLatestTurn && answer.marks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brand.Ink.copy(alpha = 0.06f))
                                .clickable {
                                    context.app.speaker.speak(answer.marks.joinToString(". ") { it.text })
                                }
                                .semantics { contentDescription = "Прочитать ответ вслух" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_volume),
                                contentDescription = null,
                                tint = Brand.InkSoft,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAskChips(
    enabled: Boolean,
    onAsk: (String, AskKind) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
    ) {
        item {
            QuickChip(
                title = "Подсказка",
                icon = R.drawable.ic_bulb,
                highlight = false,
                enabled = enabled,
                onClick = { onAsk(QuickAction.NEXT_STEP.prompt, AskKind.QUICK) },
            )
        }
        item {
            QuickChip(
                title = "Где ошибка?",
                icon = R.drawable.ic_search,
                highlight = false,
                enabled = enabled,
                onClick = { onAsk(QuickAction.FIND_ERROR.prompt, AskKind.QUICK) },
            )
        }
        item {
            QuickChip(
                title = "Проверить",
                icon = R.drawable.ic_check,
                highlight = false,
                enabled = enabled,
                onClick = { onAsk(QuickAction.CHECK_ANSWER.prompt, AskKind.QUICK) },
            )
        }
        item {
            QuickChip(
                title = "Теория",
                icon = R.drawable.ic_book,
                highlight = false,
                enabled = enabled,
                onClick = { onAsk(QuickAction.THEORY.prompt, AskKind.QUICK) },
            )
        }
        item {
            QuickChip(
                title = "Покажи шаг",
                icon = R.drawable.ic_chevron,
                highlight = false,
                enabled = enabled,
                onClick = { onAsk(QuickAction.SHOW_STEP.prompt, AskKind.QUICK) },
            )
        }
        item {
            QuickChip(
                title = "Похожая",
                icon = R.drawable.ic_refresh,
                highlight = false,
                enabled = enabled,
                onClick = { onAsk(QuickAction.SIMILAR.prompt, AskKind.QUICK) },
            )
        }
    }
}

@Composable
internal fun QuickChip(
    title: String,
    icon: Int,
    highlight: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.6f, stiffness = 800f), label = "chipScale")
    val bg = if (highlight) Brand.Accent.copy(alpha = 0.15f) else Brand.Glass.copy(alpha = 0.8f)
    val borderColor = if (highlight) Brand.Accent else Brand.Line
    val textColor = if (highlight) Brand.Accent else Brand.Ink

    Row(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = textColor, modifier = Modifier.size(15.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelMedium.copy(
                color = textColor,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
            ),
        )
    }
}

/**
 * Компактный значок голосового ввода: реагирует на голос в реальном времени,
 * анимирует пульсирующий ореол и динамические звуковые волны в зависимости от громкости речи.
 */
@Composable
internal fun VoiceWaveButton(
    listening: Boolean,
    voiceRms: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (listening) 1f + voiceRms * 0.22f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "voiceScale",
    )
    val haloScale by animateFloatAsState(
        targetValue = if (listening) 1f + voiceRms * 0.5f else 1f,
        animationSpec = spring(stiffness = 500f),
        label = "voiceHaloScale",
    )
    val haloAlpha by animateFloatAsState(
        targetValue = if (listening) (0.25f + voiceRms * 0.45f).coerceIn(0f, 0.7f) else 0f,
        animationSpec = tween(140),
        label = "voiceHaloAlpha",
    )
    val bgColor by animateColorAsState(
        targetValue = if (listening) Brand.Accent else Brand.Glass.copy(alpha = 0.8f),
        animationSpec = tween(220),
        label = "voiceBg",
    )
    val iconTint by animateColorAsState(
        targetValue = if (listening) Brand.OnAccent else Brand.Ink,
        animationSpec = tween(220),
        label = "voiceTint",
    )

    Box(
        modifier = modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        if (listening) {
            Box(
                Modifier
                    .size(38.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                    }
                    .clip(CircleShape)
                    .background(Brand.Accent.copy(alpha = haloAlpha))
            )
        }

        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(0.8.dp, if (listening) Brand.Accent else Brand.Line, CircleShape)
                .clickable(onClick = onClick)
                .semantics { contentDescription = if (listening) "Остановить запись" else "Спросить голосом" },
            contentAlignment = Alignment.Center,
        ) {
            if (listening) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val w1 by animateDpAsState((6 + voiceRms * 14).dp, label = "v1")
                    val w2 by animateDpAsState((10 + voiceRms * 18).dp, label = "v2")
                    val w3 by animateDpAsState((5 + voiceRms * 12).dp, label = "v3")
                    Box(Modifier.width(2.5.dp).height(w1).clip(CircleShape).background(Brand.OnAccent))
                    Box(Modifier.width(2.5.dp).height(w2).clip(CircleShape).background(Brand.OnAccent))
                    Box(Modifier.width(2.5.dp).height(w3).clip(CircleShape).background(Brand.OnAccent))
                }
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

/**
 * Компактная фиксированная строка ввода своего вопроса:
 * Всегда ровно 38dp, аккуратная капсула, без трансформаций и раздувания.
 * Инлайн-поле ввода, при наборе текста справа появляется кнопка отправки.
 */
/** Кнопка-переключатель «без скриншота» в чате: обычная переписка vs отправка скриншота листа. */
@Composable
internal fun NoScreenshotToggleButton(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) Brand.Accent else Brand.Glass.copy(alpha = 0.7f),
        animationSpec = tween(180),
        label = "noShotBg",
    )
    val tint by animateColorAsState(
        targetValue = if (active) Brand.OnAccent else Brand.InkSoft,
        animationSpec = tween(180),
        label = "noShotTint",
    )
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.8.dp, if (active) Brand.Accent else Brand.Line, CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = if (active) {
                    "Без скриншота (включён обычный чат)"
                } else {
                    "Выключить скриншот (обычный чат)"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (active) R.drawable.ic_image_off else R.drawable.ic_image),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun CompactInputField(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "Свой вопрос…",
) {
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Brand.Glass.copy(alpha = 0.7f))
            .border(0.8.dp, Brand.Line, RoundedCornerShape(19.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_keyboard),
            contentDescription = null,
            tint = Brand.InkSoft,
            modifier = Modifier.size(18.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Brand.Ink),
            cursorBrush = SolidColor(Brand.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (enabled) onSend() }),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Brand.InkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        AnimatedVisibility(
            visible = value.isNotBlank(),
            enter = fadeIn(tween(120)) + scaleIn(spring(stiffness = 800f)),
            exit = fadeOut(tween(100)) + scaleOut(spring(stiffness = 800f)),
        ) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Brand.Accent)
                    .clickable(enabled = enabled && value.isNotBlank(), onClick = onSend)
                    .semantics { contentDescription = "Отправить вопрос" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_send),
                    contentDescription = null,
                    tint = Brand.OnAccent,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectPagesDialog(ctl: NotebookController, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Страницы для наставника") },
        text = {
            Column {
                Text("Текущая страница отправляется всегда.")
                Row {
                    LinkText("Все", onClick = { ctl.selectAllContextPages() })
                    Spacer(Modifier.width(24.dp))
                    LinkText("Снять все", onClick = { ctl.selectNoContextPages() })
                }
                Column(Modifier.height(240.dp).verticalScroll(rememberScrollState())) {
                    ctl.pages.forEachIndexed { i, p ->
                        val current = i == ctl.index
                        val checked = current || ctl.selectedContextPages?.contains(p.id) != false
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !current) { ctl.selectContextPage(p.id, !checked) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, enabled = !current, onCheckedChange = { ctl.selectContextPage(p.id, it) })
                            Text("Страница ${i + 1}" + if (current) " · текущая" else "")
                        }
                    }
                }
                if (!BuildConfig.MASS) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Brand.Line.copy(alpha = 0.6f))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { ctl.toggleSubjectMemory() }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Память предмета", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Подтягивать теоремы и заметки из прошлых конспектов" +
                                    (ctl.meta?.subject?.takeIf { it.isNotBlank() }?.let { " («$it»)" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = Brand.InkSoft,
                            )
                        }
                        AppSwitch(checked = ctl.subjectMemory, onChange = { ctl.toggleSubjectMemory() })
                    }
                    Spacer(Modifier.height(6.dp))
                    SoftButton(
                        text = ctl.indexingStatus ?: "Проиндексировать рукопись",
                        icon = R.drawable.ic_search,
                        modifier = Modifier.fillMaxWidth(),
                    ) { ctl.indexCurrentNotebookHandwriting() }
                }
            }
        },
        confirmButton = { LinkText("Готово", onClick = onDismiss) },
    )
}

/** Плитка вопроса: значок, название и коротко — что будет. Нажатие «проседает». */
@Composable
private fun AskTile(a: Ask, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.6f, stiffness = 800f), label = "tile")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(16.dp))
            .background(Brand.Glass.copy(alpha = 0.7f))
            .border(0.6.dp, Brand.Line, RoundedCornerShape(16.dp))
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .semantics { contentDescription = a.title },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Brand.Accent.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(a.icon), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(a.title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Brand.Ink, maxLines = 1)
            Text(a.hint, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Наставник читает/анализирует страницу: живая сфера, этап работы, распознанные строки и нейроволна. */
@Composable
private fun ThinkingRow(seq: Long, status: String?, lineCount: Int = 0) {
    val start = remember(seq) { System.currentTimeMillis() }
    val seconds by produceState(0, seq) {
        while (true) {
            value = ((System.currentTimeMillis() - start) / 1000).toInt()
            delay(250)
        }
    }
    val stops = Brand.mascotColor.resolveStops(Brand.Accent.toArgb())
    val accent = Color(stops.midArgb)
    val pulse = rememberInfiniteTransition(label = "thinking")
    val stageTitle = when {
        status?.contains("Смотрю") == true -> "Читаю рукопись на странице…"
        status?.contains("Дописываю") == true -> "Отмечаю подсказки на листе…"
        else -> "Разбираю шаги и формулы…"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(20.dp), 4.dp, strong = true)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MascotIcon(thinking = true, sizeDp = 30.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stageTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (lineCount > 0) {
                Text(
                    "Найдено строк: $lineCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.InkSoft,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(4) { i ->
                val a by pulse.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(460, delayMillis = i * 110, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                    label = "wave$i",
                )
                Box(
                    Modifier
                        .width(3.dp)
                        .height((6f + 12f * a).dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.55f + 0.45f * a)),
                )
            }
        }
        if (seconds > 0) Text("$seconds с", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}



/**
 * Спокойная карточка заметки наставника в чате: без пёстрой «радуги»,
 * старые сообщения автоматически сворачивают второстепенные кнопки и раскрываются по нажатию.
 */
@Composable
private fun CalmNoteCard(
    number: Int,
    m: Mark,
    topic: String,
    streaming: Boolean = false,
    isLatest: Boolean = true,
    onLocate: () -> Unit,
    onNotHere: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val speak: (String) -> Unit = context.app.speaker::speak
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable(number, m.text) { mutableStateOf(false) }
    var actionsExpanded by remember(number, isLatest) { mutableStateOf(isLatest) }
    var notHereReported by rememberSaveable(number) { mutableStateOf(false) }
    val dotColor = when (m.kind) {
        app.nastavnik.ai.MarkKind.ERROR -> Brand.Error
        app.nastavnik.ai.MarkKind.OK -> Brand.Ok
        else -> Brand.InkSoft
    }
    Column(
        Modifier
            .fillMaxWidth()
            .animateContentSize(tween(200))
            .clip(RoundedCornerShape(18.dp))
            .background(Brand.Ink.copy(alpha = if (Brand.dark) 0.08f else 0.035f))
            .border(0.6.dp, Brand.Line.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .clickable(enabled = m.box != null || !isLatest) {
                if (m.box != null) onLocate() else actionsExpanded = !actionsExpanded
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
            Text(
                NoteColors.title(m.kind) + if (m.box != null) " · №$number" else "",
                style = MaterialTheme.typography.labelMedium,
                color = Brand.InkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (m.box != null) {
                Text(
                    "↗",
                    style = MaterialTheme.typography.labelMedium,
                    color = Brand.InkSoft,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onLocate)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (!isLatest) {
                Text(
                    if (actionsExpanded) "Скрыть" else "···",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.InkSoft,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { actionsExpanded = !actionsExpanded }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (actionsExpanded) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable { speak(if (expanded && m.detail != null) "${m.text}. ${m.detail}" else m.text) }
                        .semantics { contentDescription = "Прочитать вслух" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_volume), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(15.dp))
                }
            }
        }
        RichText(m.text, sizePx = 15, streaming = streaming)
        if (m.detail != null && expanded) RichText(m.detail, sizePx = 15, streaming = streaming)
        if (actionsExpanded) {
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (m.detail != null) {
                    Text(
                        if (expanded) "Свернуть ↑" else "Подробнее",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.InkSoft,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 2.dp),
                    )
                }
                if (m.box != null && onNotHere != null) {
                    Text(
                        if (notHereReported) "✓ промах" else "Не здесь",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.InkSoft,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.clickable(enabled = !notHereReported) {
                            notHereReported = true
                            onNotHere()
                        }.padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** Запрос явного разрешения перед записью или изменением страниц со стороны наставника. */
@Composable
internal fun PermissionCard(
    actions: List<MentorPageAction>,
    state: String,
    onApprove: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brand.Ink.copy(alpha = if (Brand.dark) 0.12f else 0.05f))
            .border(0.9.dp, Brand.Line, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (state == "APPROVED") Brand.Ok else if (state == "DISMISSED") Brand.InkSoft else Brand.Accent),
            )
            Text(
                when (state) {
                    "APPROVED" -> "Выполнено на конспекте"
                    "DISMISSED" -> "Изменение отклонено"
                    else -> "Наставник просит разрешение"
                },
                style = MaterialTheme.typography.labelLarge,
                color = Brand.Ink,
            )
        }
        actions.forEach { act ->
            Text(
                "• ${act.summaryLabel()}",
                style = MaterialTheme.typography.bodySmall,
                color = Brand.InkSoft,
            )
        }
        if (state == "PENDING") {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InkButton("Разрешить", modifier = Modifier.weight(1f), onClick = onApprove)
                SoftButton("Отклонить", onClick = onDismiss)
            }
        }
    }
}

/** Задачи тренировочного варианта: условия всегда под рукой, ответы знает только наставник. */
@Composable
private fun VariantCard(tasks: List<PracticeTask>) {
    var open by rememberSaveable { mutableStateOf(true) }
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(20.dp), 4.dp, strong = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Вариант · ${tasks.size} ${ruPlural(tasks.size, "задача", "задачи", "задач")}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(if (open) "свернуть" else "показать", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) {
            tasks.forEachIndexed { i, t ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${i + 1}.", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 2.dp))
                    RichText(t.task, sizePx = 15)
                }
            }
        }
    }
}

/** Идёт контрольная: сколько осталось, «Сдать работу». Подсказок нет — как на настоящей контрольной. */
@Composable
private fun ExamCard(ctl: NotebookController) {
    val left by produceState(ctl.examEndsAt - System.currentTimeMillis(), ctl.examEndsAt) {
        while (true) {
            value = (ctl.examEndsAt - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1000)
        }
    }
    val min = left / 60_000
    val sec = (left / 1000) % 60
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brand.Accent)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(R.drawable.ic_timer), contentDescription = null, tint = Brand.OnAccent, modifier = Modifier.size(22.dp))
            Text("Контрольная · осталось %d:%02d".format(min, sec), style = MaterialTheme.typography.titleMedium, color = Brand.OnAccent)
        }
        Text(
            "Наставник молчит, пока не сдашь работу. Потом он проверит всё целиком и поставит оценку.",
            style = MaterialTheme.typography.bodySmall,
            color = Brand.OnAccent.copy(alpha = 0.78f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Brand.OnAccent)
                    .clickable { ctl.submitExam() }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            ) { Text("Сдать работу", style = MaterialTheme.typography.labelLarge, color = Brand.Accent) }
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Brand.OnAccent.copy(alpha = 0.16f))
                    .clickable { ctl.cancelExam() }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            ) { Text("Прервать", style = MaterialTheme.typography.labelLarge, color = Brand.OnAccent) }
        }
    }
}

@Composable
internal fun ExamDialog(onStart: (Int) -> Unit, onDismiss: () -> Unit) {
    var minutes by remember { androidx.compose.runtime.mutableIntStateOf(45) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Контрольная") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Реши задачи в тетради без подсказок. Когда время выйдет или ты нажмёшь «Сдать работу», наставник " +
                        "проверит всё целиком, отметит ошибки и поставит оценку от 2 до 5.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Segmented(listOf(20 to "20 мин", 45 to "45 мин", 60 to "60 мин", 90 to "90 мин"), minutes) { minutes = it }
            }
        },
        confirmButton = { InkButton("Начать", icon = R.drawable.ic_timer) { onStart(minutes) } },
        dismissButton = { SoftButton("Отмена", onClick = onDismiss) },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(28.dp),
    )
}

/** Переключатель в общем стиле: графитовый, когда включён. */
@Composable
fun AppSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    if (Brand.telegramIos) return TelegramSwitch(checked, onChange)
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedTrackColor = Brand.Accent,
            checkedThumbColor = Brand.OnInk,
            uncheckedTrackColor = Brand.Accent.copy(alpha = 0.12f),
            uncheckedThumbColor = Color.White,
            uncheckedBorderColor = Brand.Ink.copy(alpha = 0.2f),
        ),
    )
}
