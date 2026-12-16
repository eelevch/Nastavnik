package app.nastavnik.ui.mass

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.data.Conversation
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val HOME_RECENT_COACH_MS = 48L * 60 * 60 * 1000

/**
 * Главный экран массовой версии (вкладка «Наставник»):
 * лаконичная фокус-сцена с живым круглым маскотом-сферой и единым полем ввода
 * («Галерея», камера, вопрос текстом и «Отправить» в 1 нажатие — без лишних карточек и витрин).
 */
@Composable
fun MentorHomeScreen(
    resumeTick: Int,
    onOpenCoach: (SchoolSubject?, String?, Uri?) -> Unit,
    onOpenCoachConversation: (Long) -> Unit,
    onOpenCoachHistory: () -> Unit,
    onConnectAi: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val mc = MassColors.current
    val haptics = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()

    var selectedSubjectId by rememberSaveable { mutableStateOf("") }
    val selectedSubject = remember(selectedSubjectId) {
        selectedSubjectId.takeIf { it.isNotBlank() }?.let(SchoolSubject::byId)
    }

    var draftText by rememberSaveable { mutableStateOf("") }
    var attachedUriStr by rememberSaveable { mutableStateOf("") }
    val attachedUri = remember(attachedUriStr) {
        attachedUriStr.takeIf { it.isNotBlank() }?.let(Uri::parse)
    }
    var isInputFocused by remember { mutableStateOf(false) }
    var showContextSheet by remember { mutableStateOf(false) }
    var showGradeSheet by remember { mutableStateOf(false) }
    var happyPulse by remember { mutableStateOf(false) }
    var recentCoach by remember { mutableStateOf<Conversation?>(null) }

    LaunchedEffect(happyPulse) {
        if (happyPulse) {
            delay(680)
            happyPulse = false
        }
    }

    LaunchedEffect(grade) {
        withContext(Dispatchers.IO) {
            host.programs.ensureDefaultsForGrade(grade)
        }
    }

    LaunchedEffect(resumeTick) {
        withContext(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - HOME_RECENT_COACH_MS
            recentCoach = runCatching {
                host.db.conversations().all()
                    .firstOrNull { it.subject.startsWith("coach:") && it.updatedAt >= cutoff }
            }.getOrNull()
        }
    }

    val shelfSubjects = remember(progState, grade) { host.programs.shelfSubjects(grade) }
    val activeTextbook = remember(progState, grade, selectedSubject) {
        selectedSubject?.let { host.programs.resolvedTextbook(it, grade) }
    }

    var attachError by remember { mutableStateOf<String?>(null) }

    val importers = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            scope.launch {
                val staged = stageCoachAttachment(context, first)
                if (staged != null) {
                    attachedUriStr = staged.toString()
                    attachError = null
                } else {
                    attachedUriStr = ""
                    attachError = "Не удалось прочитать выбранный снимок"
                }
            }
        },
        onPdf = { _ -> },
    )

    val thumbBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = attachedUriStr) {
        val uri = attachedUri
        if (uri == null) {
            value = null
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openUriInputStream(context, uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 240) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                openUriInputStream(context, uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
        if (decoded == null && attachedUriStr.isNotBlank()) {
            attachedUriStr = ""
            attachError = "Снимок больше недоступен — выбери фото заново"
        }
        value = decoded
    }

    val canSend = attachedUri != null || draftText.isNotBlank()
    val sendNow: () -> Unit = {
        if (canSend) {
            val subj = selectedSubject
            val textArg = draftText.trim().takeIf { it.isNotEmpty() }
            val photoArg = attachedUri
            draftText = ""
            attachedUriStr = ""
            focusManager.clearFocus()
            onOpenCoach(subj, textArg, photoArg)
        }
    }

    val gradeLabel = when (grade) {
        12 -> "Вуз"
        13 -> "Для себя"
        else -> "$grade кл."
    }
    val fullGradeLabel = when (grade) {
        12 -> "Программа вуза"
        13 -> "Самообразование"
        else -> "$grade класс"
    }
    val contextPillText = if (selectedSubject != null) {
        "$gradeLabel · ${SubjectStyle.shelfTitle(selectedSubject)}"
    } else {
        "$gradeLabel · Все предметы"
    }
    val subtitleLine = if (selectedSubject != null) {
        val author = activeTextbook?.firstAuthorSurname?.takeIf { it.isNotBlank() }
        if (author != null) "$fullGradeLabel · ${selectedSubject.title} ($author)"
        else "$fullGradeLabel · ${selectedSubject.title}"
    } else {
        "$fullGradeLabel · по школьным учебникам без готового ответа"
    }

    val gazeDown = isInputFocused || draftText.isNotEmpty() || attachedUri != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Верхняя минималистичная полоса контекста
        Row(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Пилюля контекста «8 кл. · Все предметы ▾»
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(mc.surface)
                    .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { showContextSheet = true }
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (selectedSubject != null) SubjectStyle.color(selectedSubject) else mc.accent),
                )
                Text(
                    text = contextPillText,
                    style = MaterialTheme.typography.labelMedium,
                    color = mc.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    tint = mc.inkMuted,
                    modifier = Modifier
                        .size(12.dp)
                        .graphicsLayer { rotationZ = 90f },
                )
            }

            Spacer(Modifier.weight(1f))

            if (!aiReady) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(mc.accentSoft)
                        .border(1.dp, mc.accent.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onConnectAi)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_sparkle),
                        contentDescription = null,
                        tint = mc.accentText,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Сбер ID",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = mc.accentText,
                        maxLines = 1,
                    )
                }
            }

            MassIconButton(
                icon = R.drawable.ic_history,
                contentDescription = "История разборов",
                onClick = onOpenCoachHistory,
            )
        }

        // 2. Центральная сцена: живой круглый маскот + единый блок ввода
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.75f))
            Spacer(Modifier.height(12.dp))

            // Круглый живой маскот-сфера (120 FPS)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        happyPulse = true
                    }
                    .semantics { contentDescription = "Наставник" }
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                MassMascot(
                    sizeDp = 104.dp,
                    mascotColorId = settings.mascotColor,
                    writing = happyPulse,
                    gazeTarget = if (gazeDown) Offset(0f, 0.72f) else null,
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = "Покажи задание или спроси тему",
                style = MaterialTheme.typography.titleLarge,
                color = mc.ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitleLine,
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkMuted,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(22.dp))

            // Единый архитектурный блок ввода (Галерея / Камера / Текст / Отправить)
            val composerShape = RoundedCornerShape(12.dp)
            val composerBorder = if (isInputFocused || attachedUri != null) mc.focus else mc.lineStrong
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(composerShape)
                    .background(mc.surface)
                    .border(1.dp, composerBorder, composerShape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Вложенное превью выбранного фото из галереи или камеры
                if (attachedUri != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(mc.surfaceAlt)
                            .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(mc.surface)
                                .border(1.dp, mc.line, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = thumbBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Прикреплённое фото",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_image),
                                    contentDescription = null,
                                    tint = mc.inkSoft,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = "Снимок прикреплён",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = mc.ink,
                            )
                            Text(
                                text = "Нажми «Отправить» или уточни вопрос ниже",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.inkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        MassIconButton(
                            icon = R.drawable.ic_close,
                            contentDescription = "Убрать фото",
                            size = 30.dp,
                            bordered = false,
                            backgroundColor = mc.surface,
                            onClick = { attachedUriStr = "" },
                        )
                    }
                }

                // Чистое поле ввода на всю высоту области (без мёртвой зоны на второй строке плейсхолдера)
                BasicTextField(
                    value = draftText,
                    onValueChange = {
                        draftText = it
                        attachError = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isInputFocused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = mc.ink),
                    cursorBrush = SolidColor(mc.accent),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = { sendNow() },
                    ),
                    decorationBox = { innerTextField ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            contentAlignment = Alignment.TopStart,
                        ) {
                            if (draftText.isEmpty()) {
                                Text(
                                    text = if (attachedUri != null) {
                                        "Комментарий к снимку (необязательно)…"
                                    } else {
                                        "Напиши условие задачи или выбери фото из галереи…"
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = mc.inkMuted,
                                )
                            }
                            innerTextField()
                        }
                    },
                )

                // Панель действий: «Галерея», камера и «Отправить»
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Прямая кнопка выбора из галереи
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(mc.surfaceAlt)
                            .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                role = Role.Button,
                                onClick = { importers.gallery() },
                            )
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_image),
                            contentDescription = null,
                            tint = mc.ink,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Галерея",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = mc.ink,
                        )
                    }

                    // Компактная кнопка камеры (единый clickable без дублирования семантики)
                    val camInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable(
                                interactionSource = camInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = { importers.camera() },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(mc.surfaceAlt)
                                .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                .indication(camInteraction, ripple()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_camera),
                                contentDescription = "Камера",
                                tint = mc.inkSoft,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    // Кнопка «Отправить»
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (canSend) mc.accent else mc.surfaceAlt)
                            .then(
                                if (!canSend) Modifier.border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                else Modifier,
                            )
                            .clickable(
                                enabled = canSend,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(),
                                role = Role.Button,
                                onClick = sendNow,
                            )
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Отправить",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canSend) mc.onAccent else mc.inkMuted,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_send),
                            contentDescription = null,
                            tint = if (canSend) mc.onAccent else mc.inkMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            attachError?.let { err ->
                Spacer(Modifier.height(10.dp))
                MassErrorBox(message = err)
            }

            // Тихая однострочная ссылка продолжения прошлого разбора (только если есть диалог за 48 ч)
            recentCoach?.let { recent ->
                Spacer(Modifier.height(12.dp))
                val subj = recent.subject.removePrefix("coach:").takeIf { it.isNotBlank() }?.let(SchoolSubject::byId)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(mc.surface)
                        .border(1.dp, mc.line, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onOpenCoachConversation(recent.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (subj != null) SubjectStyle.color(subj) else mc.accent),
                    )
                    Text(
                        text = "Продолжить: ${recent.title.ifBlank { subj?.title ?: "разбор задания" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron),
                        contentDescription = null,
                        tint = mc.inkMuted,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Spacer(Modifier.navigationBarsPadding().height(104.dp))
        }
    }

    // Компактный шит выбора контекста (предмет с полки или «Все предметы», плюс смена класса)
    if (showContextSheet) {
        MassSheet(
            onDismiss = { showContextSheet = false },
            title = "Контекст разбора",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Текущий уровень: $fullGradeLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                )
                MassButton(
                    text = "Сменить класс",
                    onClick = {
                        showContextSheet = false
                        showGradeSheet = true
                    },
                    kind = MassButtonKind.Text,
                    size = MassButtonSize.Medium,
                )
            }

            MassGroupCard {
                MassGroupRow(
                    title = "Все предметы (определять по заданию)",
                    subtitle = "Наставник сам поймёт предмет по тексту или снимку",
                    showChevron = false,
                    showDivider = shelfSubjects.isNotEmpty(),
                    trailing = if (selectedSubject == null) {
                        {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                tint = mc.accentText,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    } else null,
                    onClick = {
                        selectedSubjectId = ""
                        showContextSheet = false
                    },
                )
                shelfSubjects.forEachIndexed { idx, subj ->
                    val book = host.programs.resolvedTextbook(subj, grade)
                    val isSel = selectedSubject == subj
                    MassGroupRow(
                        title = subj.title,
                        subtitle = book?.let { "${it.firstAuthorSurname.ifBlank { it.authors }} · ${it.gradeLabel}" },
                        showChevron = false,
                        showDivider = idx < shelfSubjects.lastIndex,
                        trailing = if (isSel) {
                            {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = mc.accentText,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        } else null,
                        onClick = {
                            selectedSubjectId = subj.id
                            showContextSheet = false
                        },
                    )
                }
            }
        }
    }

    if (showGradeSheet) {
        GradePickerSheet(
            currentGrade = grade,
            onSelect = { newGrade ->
                host.settings.setLearnerGrade(newGrade)
                scope.launch(Dispatchers.IO) {
                    host.programs.ensureDefaultsForGrade(newGrade)
                }
                showGradeSheet = false
            },
            onDismiss = { showGradeSheet = false },
        )
    }
}

private fun openUriInputStream(context: Context, uri: Uri) =
    if (uri.scheme == "file") uri.path?.let(::File)?.takeIf(File::exists)?.inputStream()
    else context.contentResolver.openInputStream(uri)

/**
 * Копирует выбранный снимок из временного URI Photo Picker во внутренний кеш приложения,
 * чтобы вложение переживало перезапуск процесса Android (и очищает файлы старше 24 часов).
 */
internal suspend fun stageCoachAttachment(context: Context, sourceUri: Uri): Uri? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.cacheDir, "coach_attachments").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        dir.listFiles()?.forEach { f ->
            if (f.lastModified() < cutoff) f.delete()
        }
        val outFile = File(dir, "att_${System.currentTimeMillis()}.img")
        openUriInputStream(context, sourceUri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        } ?: return@runCatching null
        if (outFile.length() <= 0L) {
            outFile.delete()
            null
        } else {
            Uri.fromFile(outFile)
        }
    }.getOrNull()
}
