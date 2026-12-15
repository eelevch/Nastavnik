package app.nastavnik.ui.learn

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.ChatRequest
import app.nastavnik.ai.ChatTurn
import app.nastavnik.ai.ImagePart
import app.nastavnik.ai.Prompts
import app.nastavnik.ai.Role
import app.nastavnik.app
import app.nastavnik.capture.ImageUtils
import app.nastavnik.learn.ProgramMode
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.MascotIcon
import app.nastavnik.ui.RichText
import app.nastavnik.ui.mass.ChunkyCard
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassIconButton
import app.nastavnik.ui.mass.SubjectStyle
import app.nastavnik.ui.mass.TextbookCover
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private data class CoachMessage(
    val role: Role,
    val text: String,
    val hadPhoto: Boolean = false,
    val solvedMilestone: Boolean = false,
)

/**
 * Пошаговый ИИ-коуч для честного выполнения ДЗ и самостоятельного изучения тем по учебнику ученика.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuidedCoachScreen(
    initialSubject: SchoolSubject? = null,
    initialPrompt: String? = null,
    initialPhotoUri: Uri? = null,
    onInitialConsumed: () -> Unit = {},
    onBack: () -> Unit,
    onOpenProgram: (SchoolSubject) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLab: (String) -> Unit,
    onOpenPractice: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val grade = settings.learnerGrade.let { if (it <= 0) 9 else it }
    val progState by host.programs.flow.collectAsStateWithLifecycle()

    LaunchedEffect(grade) {
        withContext(Dispatchers.IO) {
            host.programs.ensureDefaultsForGrade(grade)
        }
    }

    val shelfSubjects = remember(progState, grade, initialSubject) {
        val base = host.programs.shelfSubjects(grade)
        if (initialSubject != null && initialSubject !in base) listOf(initialSubject) + base else base
    }

    var selectedSubjectId by rememberSaveable(initialSubject?.id, grade) {
        val def = initialSubject ?: host.programs.primaryMathSubject(grade)
        mutableStateOf(def.id)
    }
    val selectedSubject = shelfSubjects.firstOrNull { it.id == selectedSubjectId }
        ?: SchoolSubject.byId(selectedSubjectId)
        ?: shelfSubjects.first()

    val subjectProgram = remember(progState, selectedSubject, grade) {
        host.programs.programFor(selectedSubject, grade)
    }
    val activeBook = remember(progState, selectedSubject, grade) {
        host.programs.resolvedTextbook(selectedSubject, grade)
    }
    val activeTopicLabel = remember(progState, selectedSubject, grade) {
        host.programs.activeTopicLabel(selectedSubject, grade)
    }

    val aiReady = host.settings.notReadyReason(settings) == null

    val messages = remember { mutableStateListOf<CoachMessage>() }
    var inputText by rememberSaveable { mutableStateOf("") }
    var pendingPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPhotoLabel by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var subjectMenuOpen by remember { mutableStateOf(false) }

    suspend fun decodePhotoToJpeg(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val k = minOf(1f, 1400f / max(w, h))
                if (k < 1f) {
                    decoder.setTargetSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1))
                }
            }
            val bytes = ImageUtils.toJpeg(bmp, 84)
            bmp.recycle()
            bytes
        }.getOrNull()
    }

    val photoImporters = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            scope.launch {
                val bytes = decodePhotoToJpeg(first)
                if (bytes != null) {
                    pendingPhotoBytes = bytes
                    pendingPhotoLabel = "Фото прикреплено (${bytes.size / 1024} КБ)"
                    errorMsg = null
                } else {
                    errorMsg = "Не удалось прочитать снимок"
                }
            }
        },
        onPdf = { _ -> },
    )

    fun sendToCoach(explicitText: String? = null) {
        if (busy) return
        val textToSend = (explicitText ?: inputText).trim()
        val photo = pendingPhotoBytes
        if (textToSend.isEmpty() && photo == null) return
        if (!aiReady) {
            errorMsg = "Сначала подключи бесплатный ИИ по Сбер ID в карточке выше."
            return
        }

        val userPrompt = textToSend.ifEmpty {
            "Посмотри на фото моего задания / черновика и подскажи первый шаг или проверь, где ошибка (не давай готовый ответ)."
        }
        if (explicitText == null) inputText = ""
        pendingPhotoBytes = null
        pendingPhotoLabel = null
        errorMsg = null

        messages += CoachMessage(role = Role.USER, text = userPrompt, hadPhoto = photo != null)
        busy = true

        scope.launch {
            try {
                val curSettings = host.settings.load()
                val programLines = host.programs.promptContextFor(selectedSubject, grade)
                val learnerLines = host.learning.learnerContextLines()
                val systemPrompt = buildCoachSystemPrompt(
                    learnerPhrase = Prompts.learnerPhrase(grade, curSettings.learnerGoal),
                    subject = selectedSubject,
                    programLines = programLines,
                    learnerLines = learnerLines,
                )
                val historyTurns = messages.takeLast(12).map { msg ->
                    ChatTurn(
                        role = msg.role,
                        text = msg.text,
                        hadImage = msg.hadPhoto,
                    )
                }
                val req = ChatRequest(
                    modelId = curSettings.model,
                    system = systemPrompt,
                    turns = historyTurns,
                    images = if (photo != null) listOf(ImagePart(photo)) else emptyList(),
                    maxTokens = 900,
                    fast = curSettings.fastAnswers,
                )
                val completion = withContext(Dispatchers.IO) {
                    host.ai(curSettings).complete(host.settings.apiKey(curSettings.provider), req)
                }
                val rawReply = completion.text.trim()
                val solved = rawReply.contains(Prompts.DONE_MARKER)
                val cleanReply = rawReply.replace(Prompts.DONE_MARKER, "").trim()
                    .ifBlank { "Отлично, задача решена верно!" }

                messages += CoachMessage(
                    role = Role.ASSISTANT,
                    text = cleanReply,
                    solvedMilestone = solved,
                )
                if (solved) {
                    val topicHint = activeTopicLabel.ifBlank { selectedSubject.title }
                    runCatching {
                        host.learning.recordMentorEvidence(
                            topicText = topicHint,
                            hadError = false,
                            solvedDone = true,
                        )
                    }
                }
                scrollState.animateScrollTo(scrollState.maxValue + 600)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                errorMsg = e.userMessage
            } catch (e: Exception) {
                errorMsg = e.message ?: "Не удалось связаться с ИИ-наставником."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(initialPrompt, initialPhotoUri) {
        var consumed = false
        if (initialPhotoUri != null) {
            val bytes = decodePhotoToJpeg(initialPhotoUri)
            if (bytes != null) {
                pendingPhotoBytes = bytes
                pendingPhotoLabel = "Фото прикреплено (${bytes.size / 1024} КБ)"
            }
            consumed = true
        }
        if (!initialPrompt.isNullOrBlank()) {
            if (aiReady && initialPhotoUri == null) {
                sendToCoach(initialPrompt)
            } else {
                inputText = initialPrompt
            }
            consumed = true
        }
        if (consumed) onInitialConsumed()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Компактная шапка: назад + чип предмета с мини-обложкой + сброс
        Row(
            Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MassIconButton(R.drawable.ic_arrow_back, "Назад", onClick = onBack)

            Box(Modifier.weight(1f)) {
                val shape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .clip(shape)
                        .background(mc.surface)
                        .border(2.dp, mc.border, shape)
                        .clickable { subjectMenuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextbookCover(
                        subject = selectedSubject,
                        book = activeBook,
                        grade = grade,
                        experimental = subjectProgram.mode == ProgramMode.EXPERIMENTAL,
                        compact = true,
                        modifier = Modifier.width(24.dp),
                    )
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(
                            text = selectedSubject.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = mc.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subLine = when {
                            activeTopicLabel.isNotBlank() -> activeTopicLabel
                            subjectProgram.mode == ProgramMode.EXPERIMENTAL -> subjectProgram.customTitle.ifBlank { "Своя программа" }
                            activeBook != null -> activeBook.firstAuthorSurname.ifBlank { activeBook.gradeLabel }
                            else -> ""
                        }
                        if (subLine.isNotBlank()) {
                            Text(
                                text = subLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.inkSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron),
                        contentDescription = "Сменить предмет",
                        tint = mc.inkSoft,
                        modifier = Modifier.size(16.dp),
                    )
                }

                DropdownMenu(
                    expanded = subjectMenuOpen,
                    onDismissRequest = { subjectMenuOpen = false },
                ) {
                    shelfSubjects.forEach { subj ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(SubjectStyle.color(subj)),
                                    )
                                    Text(
                                        text = subj.title,
                                        fontWeight = if (subj == selectedSubject) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            },
                            onClick = {
                                selectedSubjectId = subj.id
                                subjectMenuOpen = false
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Открыть страницу предмета →", color = mc.blue, fontWeight = FontWeight.Bold) },
                        onClick = {
                            subjectMenuOpen = false
                            onOpenProgram(selectedSubject)
                        },
                    )
                }
            }

            if (messages.isNotEmpty()) {
                MassIconButton(R.drawable.ic_refresh, "Новый разбор") {
                    messages.clear()
                    errorMsg = null
                }
            }
        }

        HorizontalDivider(thickness = 2.dp, color = mc.border)

        // Область диалога
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!aiReady) {
                AiConnectBanner(
                    onMoreProviders = onOpenSettings,
                )
            }

            if (messages.isEmpty()) {
                ChunkyCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MascotIcon(sizeDp = 42.dp)
                        Text(
                            text = "Сфоткай условие или черновик — разберём по шагам без готовых ответов.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = mc.ink,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val topicTitle = activeTopicLabel.ifBlank { selectedSubject.title }
                    CoachPromptChip("Объясни «$topicTitle»") {
                        sendToCoach("Объясни тему «$topicTitle» на пальцах: главная идея, 1 короткий пример и частая ловушка, а потом дай мне 1 вопрос на понимание.")
                    }
                    CoachPromptChip("С чего начать задачу?") {
                        inputText = "Помоги начать задачу (без ответа): "
                    }
                    CoachPromptChip("Сфоткать черновик") {
                        photoImporters.camera()
                    }
                }
            } else {
                messages.forEach { msg ->
                    val isUser = msg.role == Role.USER
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 640.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 20.dp,
                                        topEnd = 20.dp,
                                        bottomStart = if (isUser) 20.dp else 6.dp,
                                        bottomEnd = if (isUser) 6.dp else 20.dp,
                                    ),
                                )
                                .background(if (isUser) mc.blue else mc.surface)
                                .then(
                                    if (!isUser) Modifier.border(2.dp, mc.border, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
                                    else Modifier,
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (msg.hadPhoto) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_camera),
                                        contentDescription = null,
                                        tint = if (isUser) Color.White else mc.blue,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        "Снимок задачи / черновика",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isUser) Color.White.copy(alpha = 0.88f) else mc.blue,
                                    )
                                }
                            }
                            if (isUser) {
                                Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            } else {
                                RichText(text = msg.text, sizePx = 16)
                            }
                            if (msg.solvedMilestone) {
                                Row(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(mc.greenSoft)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = mc.greenEdge, modifier = Modifier.size(14.dp))
                                    Text("Решено самостоятельно!", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = mc.greenEdge)
                                }
                            }
                        }
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = mc.green)
            }
            errorMsg?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = mc.red)
            }
            Spacer(Modifier.height(6.dp))
        }

        // Нижняя панель ввода
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(mc.surface),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalDivider(thickness = 2.dp, color = mc.border)
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (messages.isNotEmpty() && !busy) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CoachPromptChip("Объясни проще") {
                            sendToCoach("Объясни этот шаг проще, на маленьком примере с другими числами.")
                        }
                        CoachPromptChip("Какое правило?") {
                            sendToCoach("Напомни формулу или правило из нашей темы, которое здесь применяется, но сам шаг оставь мне.")
                        }
                        CoachPromptChip("Фото черновика") {
                            photoImporters.camera()
                        }
                    }
                }

                if (pendingPhotoLabel != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(mc.blueSoft)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(painterResource(R.drawable.ic_image), contentDescription = null, tint = mc.blue, modifier = Modifier.size(18.dp))
                            Text(pendingPhotoLabel!!, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = mc.blueEdge)
                        }
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = "Убрать фото",
                            tint = mc.blueEdge,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    pendingPhotoBytes = null
                                    pendingPhotoLabel = null
                                },
                        )
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MassIconButton(R.drawable.ic_camera, "Снять ДЗ", size = 44.dp) {
                        photoImporters.camera()
                    }
                    MassIconButton(R.drawable.ic_image, "Из галереи", size = 44.dp) {
                        photoImporters.gallery()
                    }
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        placeholder = { Text("Условие ДЗ или вопрос…") },
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendToCoach() }),
                    )
                    val canSend = !busy && (inputText.isNotBlank() || pendingPhotoBytes != null)
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(if (canSend) mc.green else mc.border)
                            .clickable(enabled = canSend) { sendToCoach() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_send),
                            contentDescription = "Отправить",
                            tint = if (canSend) Color.White else mc.inkSoft,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachPromptChip(text: String, onClick: () -> Unit) {
    val mc = MassColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(mc.surface)
            .border(2.dp, mc.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = mc.blue,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun buildCoachSystemPrompt(
    learnerPhrase: String,
    subject: SchoolSubject,
    programLines: List<String>,
    learnerLines: List<String>,
): String = buildString {
    appendLine("Ты — честный, тёплый и умный школьный ИИ-наставник для $learnerPhrase по предмету «${subject.title}».")
    appendLine("Мы разрешаем и поощряем использование ИИ в учёбе, НО только для настоящего понимания и САМОСТОЯТЕЛЬНОГО выполнения ДЗ — без списывания и ГДЗ.")
    appendLine()
    if (programLines.isNotEmpty()) {
        appendLine("ШКОЛЬНАЯ ПРОГРАММА И УЧЕБНИК УЧЕНИКА:")
        programLines.forEach { appendLine("- $it") }
        appendLine()
    }
    if (learnerLines.isNotEmpty()) {
        appendLine("ПРОФИЛЬ ЗНАНИЙ И ОШИБОК УЧЕНИКА:")
        learnerLines.forEach { appendLine("- $it") }
        appendLine()
    }
    appendLine("ЖЕЛЕЗНЫЕ ПРАВИЛА ВЕДЕНИЯ УЧЕНИКА:")
    appendLine("1. НИКОГДА не выдавай готовый финальный ответ и не решай всю задачу целиком за ученика. Даже если он пишет «просто дай ответ, мне срочно» — дружелюбно скажи, что вместе вы разберётесь за пару минут, и дай самый простой первый шаг.")
    appendLine("2. СТРОГО СОБЛЮДАЙ ПРОГРАММУ: объясняй и предлагай только те формулы, определения и методы, которые уже пройдены в учебнике ученика до текущей главы включительно (или в его материалах курса). Не используй производную, дискриминант, теоремы или приёмы из будущих глав, если их ещё не проходили!")
    appendLine("3. ОДИН ШАГ ЗА РАЗ: пиши компактно (2–5 коротких предложений, без воды), на «ты», по-русски. Формулы оформляй в LaTeX ($...$). В конце каждого ответа задай один конкретный простой вопрос или попроси ученика сделать следующий маленький шаг.")
    appendLine("4. ФОТО ЧЕРНОВИКА ИЛИ ТЕТРАДИ: если прислано фото рукописного решения — сначала отметь, что сделано верно, затем укажи точное место первой ошибки (не переписывая за него правильный ответ) и подскажи, как проверить этот переход.")
    appendLine("5. ЗАВЕРШЕНИЕ ЗАДАЧИ: когда ученик сам получил верный итоговый ответ — похвали, одной фразой сформулируй главный приём задачи, поставь маркер ${Prompts.DONE_MARKER} и предложи 1 короткую похожую задачку на других числах для закрепления.")
}
