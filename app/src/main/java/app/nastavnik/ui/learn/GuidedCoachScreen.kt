package app.nastavnik.ui.learn

import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.ChatRequest
import app.nastavnik.ai.ChatTurn
import app.nastavnik.ai.ImagePart
import app.nastavnik.ai.Prompts
import app.nastavnik.ai.Role as AiRole
import app.nastavnik.app
import app.nastavnik.capture.ImageUtils
import app.nastavnik.data.Conversation
import app.nastavnik.data.Message
import app.nastavnik.learn.CoachPrompt
import app.nastavnik.learn.ProgramMode
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.RichText
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassButtonSize
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassErrorBox
import app.nastavnik.ui.mass.MassIconButton
import app.nastavnik.ui.mass.MassMascot
import app.nastavnik.ui.mass.MassTextField
import app.nastavnik.ui.mass.SubjectStyle
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.math.max

private const val COACH_RESTORE_WINDOW_MS = 48L * 60 * 60 * 1000
private const val COACH_TIMEOUT_MS = 90_000L

private data class CoachMessage(
    val role: AiRole,
    val text: String,
    val hadPhoto: Boolean = false,
    val photoPreviewBytes: ByteArray? = null,
    val solvedMilestone: Boolean = false,
    val condition: String? = null,
    val dbId: Long = 0L,
)

/**
 * Пошаговый ИИ-наставник («Тихая полка»):
 * ответы наставника — чистый текст на бумажном фоне без пузыря, сообщения ученика — справа в `accentSoft` с миниатюрой фото,
 * поле ввода защищено `.imePadding()`, индикатор печати с кнопкой «Остановить» и автосохранение в Room.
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
        mutableStateOf(initialSubject?.id.orEmpty())
    }
    val selectedSubject: SchoolSubject? = remember(selectedSubjectId, shelfSubjects) {
        selectedSubjectId.takeIf { it.isNotBlank() }?.let { id ->
            shelfSubjects.firstOrNull { it.id == id } ?: SchoolSubject.byId(id)
        }
    }

    val subjectProgram = remember(progState, selectedSubject, grade) {
        selectedSubject?.let { host.programs.programFor(it, grade) }
    }
    val activeBook = remember(progState, selectedSubject, grade) {
        selectedSubject?.let { host.programs.resolvedTextbook(it, grade) }
    }
    val activeTopicLabel = remember(progState, selectedSubject, grade) {
        selectedSubject?.let { host.programs.activeTopicLabel(it, grade) }.orEmpty()
    }

    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()

    val messages = remember { mutableStateListOf<CoachMessage>() }
    var activeConversationId by rememberSaveable { mutableStateOf(initialConversationId) }
    var inputText by rememberSaveable { mutableStateOf("") }
    var isInputFocused by remember { mutableStateOf(false) }
    var pendingPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPhotoLabel by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var retryText by remember { mutableStateOf<String?>(null) }
    var subjectMenuOpen by remember { mutableStateOf(false) }
    var showSberConnectDialog by rememberSaveable { mutableStateOf(false) }
    var connectingSber by remember { mutableStateOf(false) }
    var connectedSberSuccess by remember { mutableStateOf(false) }
    var connectSberError by remember { mutableStateOf<String?>(null) }
    var pendingAutoSendAfterAuth by rememberSaveable { mutableStateOf(false) }

    suspend fun loadConversation(convId: Long) {
        val loaded = withContext(Dispatchers.IO) {
            val conv = host.db.conversations().get(convId) ?: return@withContext null
            val rows = host.db.messages().forConversation(convId).filterNot { it.isError }
            conv to rows
        } ?: return
        val (conv, rows) = loaded
        conv.subject.removePrefix("coach:").let { sid ->
            selectedSubjectId = if (sid == "auto" || sid.isBlank()) "" else SchoolSubject.byId(sid)?.id.orEmpty()
        }
        activeConversationId = conv.id
        messages.clear()
        rows.forEach { row ->
            val role = if (row.role == AiRole.USER.wire) AiRole.USER else AiRole.ASSISTANT
            if (role == AiRole.USER) {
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
        }
    }

    suspend fun decodePhotoToJpeg(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val src = if (uri.scheme == "file") {
                val f = uri.path?.let(::File)?.takeIf(File::exists) ?: return@runCatching null
                ImageDecoder.createSource(f)
            } else {
                ImageDecoder.createSource(context.contentResolver, uri)
            }
            val bmp = ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val k = minOf(1f, 1280f / max(w, h).coerceAtLeast(1))
                if (k < 1f) {
                    decoder.setTargetSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1))
                }
            }
            val bytes = ImageUtils.toJpeg(bmp, 82)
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
                    pendingPhotoLabel = "Фото прикреплено · ${bytes.size / 1024} КБ"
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
            if (explicitText != null && inputText.isBlank()) {
                inputText = explicitText
            }
            pendingAutoSendAfterAuth = true
            connectSberError = null
            connectedSberSuccess = false
            showSberConnectDialog = true
            return
        }
        pendingAutoSendAfterAuth = false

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
        messages += CoachMessage(
            role = AiRole.USER,
            text = userPrompt,
            hadPhoto = photo != null,
            photoPreviewBytes = photo,
        )
        busy = true

        val job = scope.launch {
            try {
                val curSettings = host.settings.load()
                val curSubj = selectedSubject
                val programLines = if (curSubj != null) host.programs.promptContextFor(curSubj, grade) else emptyList()
                val learnerLines = if (curSubj == null || curSubj.isMathTrack) {
                    withContext(Dispatchers.IO) { host.learning.learnerContextLines() }
                } else {
                    emptyList()
                }
                val systemPrompt = CoachPrompt.buildSystemPrompt(
                    learnerPhrase = Prompts.massLearnerPhrase(grade, curSettings.learnerGoal),
                    subject = curSubj,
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
                        if (curSubj != null) host.programs.setLastCoachSubject(curSubj)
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
                    role = AiRole.ASSISTANT,
                    text = finalBody,
                    solvedMilestone = parsed.solved,
                )

                val savedConvId = withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val subjTag = curSubj?.id ?: "auto"
                    val convId = activeConversationId ?: host.db.conversations().insert(
                        Conversation(
                            title = userPrompt.take(60),
                            subject = "coach:$subjTag",
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    host.db.conversations().touch(convId, now)
                    val storedUserText = CoachPrompt.encodeStoredUserMessage(userPrompt, parsed.condition)
                    host.db.messages().insert(
                        Message(
                            conversationId = convId,
                            role = AiRole.USER.wire,
                            text = storedUserText,
                            hadImage = photo != null,
                            createdAt = now,
                        ),
                    )
                    val storedAssistantText = if (parsed.solved) "$finalBody\n${Prompts.DONE_MARKER}" else finalBody
                    host.db.messages().insert(
                        Message(
                            conversationId = convId,
                            role = AiRole.ASSISTANT.wire,
                            text = storedAssistantText,
                            createdAt = now + 1,
                        ),
                    )
                    convId
                }
                activeConversationId = savedConvId

                if (parsed.solved) {
                    val topicHint = activeTopicLabel.ifBlank { curSubj?.title ?: "Школьное задание" }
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
            } catch (_: TimeoutCancellationException) {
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
        var decodedPhoto = false
        if (initialPhotoUri != null) {
            val bytes = decodePhotoToJpeg(initialPhotoUri)
            if (bytes != null) {
                pendingPhotoBytes = bytes
                pendingPhotoLabel = "Фото прикреплено · ${bytes.size / 1024} КБ"
                decodedPhoto = true
            } else {
                errorMsg = "Не удалось прочитать прикреплённый снимок. Выбери фото заново."
            }
            consumed = true
        }
        val hasPrompt = !initialPrompt.isNullOrBlank()
        if (hasPrompt || decodedPhoto) {
            if (aiReady) {
                sendToCoach(initialPrompt)
            } else {
                if (hasPrompt) inputText = initialPrompt!!
                pendingAutoSendAfterAuth = true
            }
            consumed = true
        }
        if (consumed) onInitialConsumed()
    }

    LaunchedEffect(aiReady) {
        if (aiReady && pendingAutoSendAfterAuth && !busy && (inputText.isNotBlank() || pendingPhotoBytes != null)) {
            pendingAutoSendAfterAuth = false
            sendToCoach()
        }
    }

    if (showSberConnectDialog) {
        SberStudioConnectDialog(
            connecting = connectingSber,
            connectedSuccess = connectedSberSuccess,
            errorText = connectSberError,
            onKeyDetected = { candidate ->
                if (!connectingSber) {
                    connectingSber = true
                    connectSberError = null
                    scope.launch {
                        val res = connectAndVerifyGigaChatKey(host, candidate)
                        connectingSber = false
                        res.onSuccess {
                            connectedSberSuccess = true
                        }.onFailure { e ->
                            connectSberError = e.message ?: "Не удалось подключить GigaChat"
                        }
                    }
                }
            },
            onFinishedSuccess = {
                connectedSberSuccess = false
                showSberConnectDialog = false
            },
            onDismiss = {
                connectedSberSuccess = false
                showSberConnectDialog = false
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Шапка: Назад · Чип предмета · Новый разбор
        Row(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MassIconButton(
                icon = R.drawable.ic_arrow_back,
                contentDescription = "Назад",
                onClick = onBack,
            )

            Box(Modifier.weight(1f)) {
                val shape = RoundedCornerShape(12.dp)
                val interaction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(shape)
                        .background(mc.surface)
                        .border(1.dp, mc.line, shape)
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(),
                            role = Role.DropdownList,
                            onClick = { subjectMenuOpen = true },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (selectedSubject != null) SubjectStyle.color(selectedSubject) else mc.accent),
                    )
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(
                            text = selectedSubject?.title ?: "Все предметы",
                            style = MaterialTheme.typography.titleSmall,
                            color = mc.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subLine = when {
                            selectedSubject == null -> "Автоопределение по заданию"
                            activeTopicLabel.isNotBlank() -> activeTopicLabel
                            subjectProgram?.mode == ProgramMode.EXPERIMENTAL -> subjectProgram.customTitle.ifBlank { "Своя программа" }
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
                        contentDescription = null,
                        tint = mc.inkMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }

                DropdownMenu(
                    expanded = subjectMenuOpen,
                    onDismissRequest = { subjectMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(mc.accent),
                                )
                                Text(
                                    text = "Все предметы (по заданию)",
                                    fontWeight = if (selectedSubject == null) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        },
                        onClick = {
                            selectedSubjectId = ""
                            subjectMenuOpen = false
                            activeJob?.cancel()
                            activeConversationId = null
                            messages.clear()
                            errorMsg = null
                            retryText = null
                        },
                    )
                    shelfSubjects.forEach { subj ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(SubjectStyle.color(subj)),
                                    )
                                    Text(
                                        text = subj.title,
                                        fontWeight = if (subj == selectedSubject) FontWeight.SemiBold else FontWeight.Normal,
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
                                }
                            },
                        )
                    }
                    if (selectedSubject != null) {
                        HorizontalDivider(color = mc.line)
                        DropdownMenuItem(
                            text = { Text("Страница предмета →", color = mc.accentText, fontWeight = FontWeight.SemiBold) },
                            onClick = {
                                subjectMenuOpen = false
                                onOpenProgram(selectedSubject)
                            },
                        )
                    }
                }
            }

            if (messages.isNotEmpty() || busy) {
                MassIconButton(
                    icon = R.drawable.ic_plus,
                    contentDescription = "Новый разбор",
                    onClick = {
                        activeJob?.cancel()
                        activeConversationId = null
                        messages.clear()
                        errorMsg = null
                        retryText = null
                    },
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = mc.line)

        // 2. Лента диалога
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!aiReady) {
                AiConnectBanner(onMoreProviders = onOpenSettings)
            }

            if (messages.isEmpty() && !busy) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MassMascot(
                        sizeDp = 56.dp,
                        mascotColorId = settings.mascotColor,
                    )
                    Text(
                        text = "Разберём задание вместе",
                        style = MaterialTheme.typography.titleLarge,
                        color = mc.ink,
                    )
                    val programHint = when {
                        activeTopicLabel.isNotBlank() -> "Опираюсь на тему «$activeTopicLabel» и не забегаю в будущие главы."
                        activeBook != null -> "Опираюсь на учебник «${activeBook.title}» (${activeBook.firstAuthorSurname})."
                        else -> "Веду по шагам, без готового ответа — чтобы тема осталась в голове."
                    }
                    Text(
                        text = programHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.inkSoft,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val topicRef = activeTopicLabel.ifBlank { selectedSubject?.title ?: "текущего урока" }
                        CoachStarterChip("Объясни тему урока") {
                            sendToCoach("Объясни тему «$topicRef» простыми словами по нашей программе: главная идея, один пример и вопрос на проверку.")
                        }
                        CoachStarterChip("Проверь моё решение") {
                            photoImporters.gallery()
                        }
                        CoachStarterChip("Дай похожую задачу") {
                            sendToCoach("Придумай одну тренировочную задачу по теме «$topicRef» строго по нашей программе и не давай ответ — решим вместе.")
                        }
                    }
                }
            } else {
                messages.forEach { msg ->
                    if (msg.role == AiRole.USER) {
                        // Сообщение ученика: справа, карточка `accentSoft` с миниатюрой фото
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 520.dp)
                                    .clip(RoundedCornerShape(12.dp, 12.dp, 4.dp, 12.dp))
                                    .background(mc.accentSoft)
                                    .border(1.dp, mc.accent.copy(alpha = 0.25f), RoundedCornerShape(12.dp, 12.dp, 4.dp, 12.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (msg.photoPreviewBytes != null) {
                                    val thumb = remember(msg.photoPreviewBytes) {
                                        runCatching {
                                            BitmapFactory.decodeByteArray(msg.photoPreviewBytes, 0, msg.photoPreviewBytes.size)
                                                ?.asImageBitmap()
                                        }.getOrNull()
                                    }
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = "Прикреплённое фото",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .height(120.dp)
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                } else if (msg.hadPhoto) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_image),
                                            contentDescription = null,
                                            tint = mc.accentText,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "Приложено фото задания",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.accentText,
                                        )
                                    }
                                }
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = mc.ink,
                                )
                            }
                        }
                    } else {
                        // Ответ наставника: на всю ширину колонки прямо на спокойном фоне `bg`, без пузыря
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                MassMascot(
                                    sizeDp = 20.dp,
                                    mascotColorId = settings.mascotColor,
                                )
                                Text(
                                    text = "Наставник",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.inkMuted,
                                )
                            }
                            RichText(
                                text = msg.text,
                            )
                            if (msg.solvedMilestone) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(mc.successSoft)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = mc.success,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Решено самостоятельно",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = mc.success,
                                    )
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MassMascot(
                            sizeDp = 28.dp,
                            mascotColorId = settings.mascotColor,
                            thinking = true,
                        )
                        Text(
                            text = "Разбираю шаг…",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                        )
                    }
                    MassButton(
                        text = "Остановить",
                        onClick = { activeJob?.cancel() },
                        kind = MassButtonKind.Outline,
                        size = MassButtonSize.Medium,
                    )
                }
            }

            errorMsg?.let { err ->
                MassErrorBox(
                    message = err,
                    onRetry = if (retryText != null || pendingPhotoBytes != null) {
                        { sendToCoach(retryText?.ifEmpty { null }) }
                    } else {
                        null
                    },
                )
            }

            Spacer(Modifier.height(4.dp))
        }

        // 3. Нижний композер с `.imePadding()` и `navigationBarsPadding()`
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(mc.surface),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HorizontalDivider(thickness = 1.dp, color = mc.line)
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (messages.isNotEmpty() && !busy) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CoachStarterChip("Объясни проще") {
                            sendToCoach("Объясни этот шаг проще, на маленьком примере с другими числами.")
                        }
                        CoachStarterChip("Какое правило?") {
                            sendToCoach("Напомни формулу или правило из нашей темы, которое здесь применяется, но сам шаг оставь мне.")
                        }
                        CoachStarterChip("Фото черновика") {
                            photoImporters.camera()
                        }
                    }
                }

                // Единый архитектурный блок ввода 12.dp (полная ширина текста на 360dp, без круглого FAB)
                val composerShape = RoundedCornerShape(12.dp)
                val composerBorder = if (isInputFocused || pendingPhotoBytes != null) mc.focus else mc.lineStrong
                val canSend = !busy && (inputText.isNotBlank() || pendingPhotoBytes != null)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(composerShape)
                        .background(mc.bg)
                        .border(1.dp, composerBorder, composerShape)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pendingPhotoLabel != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(mc.surface)
                                .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_image),
                                    contentDescription = null,
                                    tint = mc.accentText,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = pendingPhotoLabel!!,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mc.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            MassIconButton(
                                icon = R.drawable.ic_close,
                                contentDescription = "Убрать фото",
                                size = 28.dp,
                                bordered = false,
                                backgroundColor = mc.surface,
                                onClick = {
                                    pendingPhotoBytes = null
                                    pendingPhotoLabel = null
                                },
                            )
                        }
                    }

                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { isInputFocused = it.isFocused },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = mc.ink),
                        cursorBrush = SolidColor(mc.accent),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send,
                        ),
                        keyboardActions = KeyboardActions(onSend = { sendToCoach() }),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 38.dp)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                contentAlignment = Alignment.TopStart,
                            ) {
                                if (inputText.isEmpty()) {
                                    Text(
                                        text = if (messages.isEmpty()) "Условие задачи или вопрос…" else "Твой ответ или следующий шаг…",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = mc.inkMuted,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val galInter = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(mc.surface)
                                .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = galInter,
                                    indication = ripple(),
                                    role = Role.Button,
                                    onClick = { photoImporters.gallery() },
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_image),
                                contentDescription = null,
                                tint = mc.ink,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Галерея",
                                style = MaterialTheme.typography.labelMedium,
                                color = mc.ink,
                            )
                        }

                        val camInter = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(
                                    interactionSource = camInter,
                                    indication = null,
                                    role = Role.Button,
                                    onClick = { photoImporters.camera() },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(mc.surface)
                                    .border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                    .indication(camInter, ripple()),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_camera),
                                    contentDescription = "Камера",
                                    tint = mc.inkSoft,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        val sendInter = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (canSend) mc.accent else mc.surface)
                                .then(
                                    if (!canSend) Modifier.border(1.dp, mc.line, RoundedCornerShape(8.dp))
                                    else Modifier,
                                )
                                .clickable(
                                    enabled = canSend,
                                    interactionSource = sendInter,
                                    indication = ripple(),
                                    role = Role.Button,
                                    onClick = { sendToCoach() },
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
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
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachStarterChip(text: String, onClick: () -> Unit) {
    val mc = MassColors.current
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(mc.surface)
            .border(1.dp, mc.line, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 11.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = mc.accentText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
