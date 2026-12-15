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
import androidx.compose.foundation.layout.imePadding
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
import app.nastavnik.data.Conversation
import app.nastavnik.data.Message
import app.nastavnik.learn.CoachPrompt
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.math.max

private const val COACH_RESTORE_WINDOW_MS = 48L * 60 * 60 * 1000
private const val COACH_TIMEOUT_MS = 90_000L

private data class CoachMessage(
    val role: Role,
    val text: String,
    val hadPhoto: Boolean = false,
    val solvedMilestone: Boolean = false,
    val condition: String? = null,
    val dbId: Long = 0L,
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
    initialConversationId: Long? = null,
    onInitialConsumed: () -> Unit = {},
    onBack: () -> Unit,
    onOpenProgram: (SchoolSubject) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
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
        val def = initialSubject ?: host.programs.lastCoachSubject() ?: host.programs.primaryMathSubject(grade)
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

    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()

    val messages = remember { mutableStateListOf<CoachMessage>() }
    var activeConversationId by rememberSaveable { mutableStateOf(initialConversationId) }
    var inputText by rememberSaveable { mutableStateOf("") }
    var pendingPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPhotoLabel by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var retryText by remember { mutableStateOf<String?>(null) }
    var subjectMenuOpen by remember { mutableStateOf(false) }

    suspend fun loadConversation(convId: Long) {
        val loaded = withContext(Dispatchers.IO) {
            val conv = host.db.conversations().get(convId) ?: return@withContext null
            val rows = host.db.messages().forConversation(convId).filterNot { it.isError }
            conv to rows
        } ?: return
        val (conv, rows) = loaded
        conv.subject.removePrefix("coach:").let { sid ->
            SchoolSubject.byId(sid)?.let { selectedSubjectId = it.id }
        }
        activeConversationId = conv.id
        messages.clear()
        rows.forEach { row ->
            val role = if (row.role == Role.USER.wire) Role.USER else Role.ASSISTANT
            if (role == Role.USER) {
                val (vis, cond) = CoachPrompt.decodeStoredUserMessage(row.text)
                messages += CoachMessage(role = role, text = vis, hadPhoto = row.hadImage, condition = cond, dbId = row.id)
            } else {
                val solved = row.text.contains(Prompts.DONE_MARKER)
                val clean = row.text.replace(Prompts.DONE_MARKER, "").trim()
                messages += CoachMessage(role = role, text = clean, solvedMilestone = solved, dbId = row.id)
            }
        }
    }

    LaunchedEffect(initialConversationId) {
        if (initialConversationId != null) {
            loadConversation(initialConversationId)
        } else if (initialPrompt.isNullOrBlank() && initialPhotoUri == null && messages.isEmpty()) {
            val subjectKey = "coach:${selectedSubject.id}"
            val cutoff = System.currentTimeMillis() - COACH_RESTORE_WINDOW_MS
            val recentId = withContext(Dispatchers.IO) {
                host.db.conversations().all()
                    .firstOrNull { it.subject == subjectKey && it.updatedAt >= cutoff }
                    ?.id
            }
            if (recentId != null) {
                loadConversation(recentId)
            }
        }
    }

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
        val photoLabel = pendingPhotoLabel
        if (textToSend.isEmpty() && photo == null) return
        if (!aiReady) {
            errorMsg = "Сначала подключи бесплатный ИИ по Сбер ID в карточке выше."
            return
        }

        val userPrompt = textToSend.ifEmpty {
            "Посмотри на фото моего задания / черновика и подскажи первый шаг или проверь, где ошибка (не давай готовый ответ)."
        }
        val prevInput = inputText
        if (explicitText == null) inputText = ""
        pendingPhotoBytes = null
        pendingPhotoLabel = null
        errorMsg = null
        retryText = null

        val userMsgIndex = messages.size
        messages += CoachMessage(role = Role.USER, text = userPrompt, hadPhoto = photo != null)
        busy = true

        val job = scope.launch {
            try {
                val curSettings = host.settings.load()
                val programLines = host.programs.promptContextFor(selectedSubject, grade)
                val learnerLines = if (selectedSubject.isMathTrack) {
                    withContext(Dispatchers.IO) { host.learning.learnerContextLines() }
                } else {
                    emptyList()
                }
                val systemPrompt = CoachPrompt.buildSystemPrompt(
                    learnerPhrase = Prompts.massLearnerPhrase(grade, curSettings.learnerGoal),
                    subject = selectedSubject,
                    grade = grade,
                    programLines = programLines,
                    learnerLines = learnerLines,
                    hasPhoto = photo != null,
                )
                val historyTurns = messages.takeLast(12).map { msg ->
                    ChatTurn(
                        role = msg.role,
                        text = CoachPrompt.formatTurnTextWithCondition(msg.text, msg.condition),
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
                val completion = withTimeout(COACH_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        host.programs.setLastCoachSubject(selectedSubject)
                        host.ai(curSettings).complete(host.settings.apiKey(curSettings.provider), req)
                    }
                }
                val parsed = CoachPrompt.parseReply(completion.text)
                val truncated = completion.stopReason.equals("max_tokens", ignoreCase = true) ||
                    completion.stopReason.equals("length", ignoreCase = true)
                val finalBody = if (truncated) {
                    "${parsed.body}\n\n(ответ обрезан — напиши «продолжи»)"
                } else {
                    parsed.body
                }

                if (parsed.condition != null && userMsgIndex < messages.size) {
                    messages[userMsgIndex] = messages[userMsgIndex].copy(condition = parsed.condition)
                }
                messages += CoachMessage(
                    role = Role.ASSISTANT,
                    text = finalBody,
                    solvedMilestone = parsed.solved,
                )

                val savedConvId = withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val convId = activeConversationId ?: host.db.conversations().insert(
                        Conversation(
                            title = userPrompt.take(60),
                            subject = "coach:${selectedSubject.id}",
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    host.db.conversations().touch(convId, now)
                    val storedUserText = CoachPrompt.encodeStoredUserMessage(userPrompt, parsed.condition)
                    host.db.messages().insert(
                        Message(
                            conversationId = convId,
                            role = Role.USER.wire,
                            text = storedUserText,
                            hadImage = photo != null,
                            createdAt = now,
                        ),
                    )
                    val storedAssistantText = if (parsed.solved) "$finalBody\n${Prompts.DONE_MARKER}" else finalBody
                    host.db.messages().insert(
                        Message(
                            conversationId = convId,
                            role = Role.ASSISTANT.wire,
                            text = storedAssistantText,
                            createdAt = now + 1,
                        ),
                    )
                    convId
                }
                activeConversationId = savedConvId

                if (parsed.solved) {
                    val topicHint = activeTopicLabel.ifBlank { selectedSubject.title }
                    runCatching {
                        withContext(Dispatchers.IO) {
                            host.learning.recordMentorEvidence(
                                topicText = topicHint,
                                hadError = false,
                                solvedDone = true,
                            )
                        }
                    }
                }
                scrollState.animateScrollTo(scrollState.maxValue + 600)
            } catch (e: TimeoutCancellationException) {
                if (userMsgIndex < messages.size) messages.removeAt(userMsgIndex)
                if (photo != null) {
                    pendingPhotoBytes = photo
                    pendingPhotoLabel = photoLabel
                }
                retryText = textToSend
                if (explicitText == null && inputText.isEmpty()) inputText = prevInput
                errorMsg = "ИИ долго не отвечает — попробуй ещё раз"
            } catch (e: CancellationException) {
                if (userMsgIndex < messages.size) messages.removeAt(userMsgIndex)
                if (photo != null) {
                    pendingPhotoBytes = photo
                    pendingPhotoLabel = photoLabel
                }
                if (explicitText == null && inputText.isEmpty()) inputText = prevInput
                throw e
            } catch (e: AiException) {
                if (userMsgIndex < messages.size) messages.removeAt(userMsgIndex)
                if (photo != null) {
                    pendingPhotoBytes = photo
                    pendingPhotoLabel = photoLabel
                }
                retryText = textToSend
                if (explicitText == null && inputText.isEmpty()) inputText = prevInput
                errorMsg = e.userMessage
            } catch (_: Exception) {
                if (userMsgIndex < messages.size) messages.removeAt(userMsgIndex)
                if (photo != null) {
                    pendingPhotoBytes = photo
                    pendingPhotoLabel = photoLabel
                }
                retryText = textToSend
                if (explicitText == null && inputText.isEmpty()) inputText = prevInput
                errorMsg = "Не удалось связаться с ИИ-наставником. Проверь интернет и попробуй ещё раз."
            } finally {
                busy = false
                activeJob = null
            }
        }
        activeJob = job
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
                                activeJob?.cancel()
                                activeConversationId = null
                                messages.clear()
                                errorMsg = null
                                retryText = null
                                scope.launch(Dispatchers.IO) {
                                    host.programs.setLastCoachSubject(subj)
                                    val cutoff = System.currentTimeMillis() - COACH_RESTORE_WINDOW_MS
                                    val recentId = host.db.conversations().all()
                                        .firstOrNull { it.subject == "coach:${subj.id}" && it.updatedAt >= cutoff }
                                        ?.id
                                    if (recentId != null) {
                                        withContext(Dispatchers.Main) { loadConversation(recentId) }
                                    }
                                }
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

            if (messages.isNotEmpty() || busy) {
                MassIconButton(R.drawable.ic_refresh, "Новый разбор") {
                    activeJob?.cancel()
                    activeConversationId = null
                    messages.clear()
                    errorMsg = null
                    retryText = null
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LinearProgressIndicator(Modifier.weight(1f), color = mc.green)
                    CoachPromptChip("Остановить") {
                        activeJob?.cancel()
                    }
                }
            }
            errorMsg?.let { err ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(mc.redSoft)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = mc.red, modifier = Modifier.weight(1f))
                    if (retryText != null || pendingPhotoBytes != null) {
                        CoachPromptChip("Повторить") {
                            sendToCoach(retryText?.ifEmpty { null })
                        }
                    }
                }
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
                    .imePadding()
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

