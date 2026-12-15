package app.nastavnik.ui.learn

import android.content.Intent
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.AiException
import app.nastavnik.ai.AiProvider
import app.nastavnik.ai.ChatRequest
import app.nastavnik.ai.ChatTurn
import app.nastavnik.ai.ImagePart
import app.nastavnik.ai.ModelPresets
import app.nastavnik.ai.Prompts
import app.nastavnik.ai.Role
import app.nastavnik.app
import app.nastavnik.capture.ImageUtils
import app.nastavnik.learn.ProgramMode
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.LinkText
import app.nastavnik.ui.MascotIcon
import app.nastavnik.ui.RichText
import app.nastavnik.ui.RoundIconButton
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import app.nastavnik.ui.paperBackdrop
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
 * Пошаговый ИИ-коуч для честного выполнения ДЗ и самостоятельного изучения тем по учебнику ученика:
 * - опирается на выбранный учебник ФПУ (до текущей главы включительно) или материалы экспериментального курса;
 * - никогда не выдаёт готовый ответ для списывания — ведёт по одному шагу;
 * - принимает фото условия из учебника и фото рукописного черновика ученика;
 * - включает быструю настройку бесплатного в РФ без VPN Сбер GigaChat прямо на месте, если ИИ ещё не подключён.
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

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val grade = settings.learnerGrade.let { if (it <= 0) 9 else it }
    val subjects = remember(grade) { SchoolSubject.forGrade(grade) }
    val progState by host.programs.flow.collectAsStateWithLifecycle()

    LaunchedEffect(grade) {
        host.programs.ensureDefaultsForGrade(grade)
    }

    var selectedSubjectId by rememberSaveable(initialSubject?.id, grade) {
        val def = initialSubject?.takeIf { it in subjects } ?: host.programs.primaryMathSubject(grade)
        mutableStateOf(def.id)
    }
    val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId } ?: subjects.first()
    val subjectProgram = remember(progState, selectedSubject, grade) {
        host.programs.programFor(selectedSubject, grade)
    }
    val activeBook = remember(progState, selectedSubject, grade) {
        host.programs.resolvedTextbook(selectedSubject, grade)
    }
    val activeChapter = remember(activeBook, subjectProgram) {
        activeBook?.chapters?.let { list ->
            if (list.isEmpty()) null else list[subjectProgram.currentChapter.coerceIn(0, list.lastIndex)]
        }
    }

    val aiReady = host.settings.notReadyReason(settings) == null

    val messages = remember { mutableStateListOf<CoachMessage>() }
    var inputText by rememberSaveable { mutableStateOf("") }
    var pendingPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingPhotoLabel by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Быстрое подключение бесплатного GigaChat (РФ без VPN) прямо на экране коуча
    var gigaKeyInput by rememberSaveable { mutableStateOf("") }
    var gigaConnecting by remember { mutableStateOf(false) }
    var gigaError by remember { mutableStateOf<String?>(null) }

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
            errorMsg = "Сначала подключи бесплатный GigaChat (или свой ключ) в карточке ниже."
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
                    val topicHint = activeChapter?.title ?: selectedSubject.title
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
            .paperBackdrop()
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Верхняя шапка с выбором предмета и плашкой текущего учебника / главы
        Column(
            Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RoundIconButton(R.drawable.ic_arrow_back, "Назад", onBack)
                Column(Modifier.weight(1f)) {
                    Text("ИИ-коуч по программе", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
                    val programTag = if (subjectProgram.mode == ProgramMode.EXPERIMENTAL) {
                        subjectProgram.customTitle.ifBlank { "Своя программа · материалы уроков" }
                    } else if (activeBook != null && activeChapter != null) {
                        "${ProgramRepo.primaryAuthorLabel(activeBook)} · ${activeChapter.number} ${activeChapter.title}"
                    } else {
                        selectedSubject.title
                    }
                    Row(
                        modifier = Modifier.clickable { onOpenProgram(selectedSubject) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            programTag,
                            style = MaterialTheme.typography.labelMedium,
                            color = Brand.Accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(14.dp))
                    }
                }
                if (messages.isNotEmpty()) {
                    RoundIconButton(R.drawable.ic_refresh, "Новый разбор") {
                        messages.clear()
                        errorMsg = null
                    }
                }
            }

            // Лента предметов
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                subjects.forEach { subj ->
                    val sel = subj.id == selectedSubject.id
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (sel) Brand.Accent else Brand.Glass)
                            .border(1.dp, if (sel) Brand.Accent else Brand.Line, CircleShape)
                            .clickable { selectedSubjectId = subj.id }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            subj.shortTitle,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (sel) Brand.OnAccent else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Основная область диалога или стартового экрана
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!aiReady) {
                GigaChatQuickSetupCard(
                    keyValue = gigaKeyInput,
                    onKeyChange = { gigaKeyInput = it; gigaError = null },
                    connecting = gigaConnecting,
                    errorText = gigaError,
                    onOpenStudio = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developers.sber.ru/studio")))
                        }
                    },
                    onConnect = {
                        val trimmed = gigaKeyInput.trim()
                        if (trimmed.isEmpty()) {
                            gigaError = "Вставь Authorization Key из Sber Studio"
                            return@GigaChatQuickSetupCard
                        }
                        gigaConnecting = true
                        gigaError = null
                        scope.launch {
                            try {
                                host.settings.setProvider(AiProvider.GIGACHAT)
                                host.settings.setModel(ModelPresets.defaultMentor(AiProvider.GIGACHAT), AiProvider.GIGACHAT)
                                host.settings.setCleanModel(ModelPresets.defaultClean(AiProvider.GIGACHAT), AiProvider.GIGACHAT)
                                host.settings.setApiKey(trimmed, AiProvider.GIGACHAT)
                                withContext(Dispatchers.IO) {
                                    host.ai().checkKey(trimmed, ModelPresets.defaultMentor(AiProvider.GIGACHAT))
                                }
                                gigaKeyInput = ""
                            } catch (e: AiException) {
                                gigaError = e.userMessage
                            } catch (e: Exception) {
                                gigaError = e.message ?: "Не удалось проверить ключ GigaChat"
                            } finally {
                                gigaConnecting = false
                            }
                        }
                    },
                    onMoreProviders = onOpenSettings,
                    onOpenOfflinePractice = onOpenPractice,
                    onOpenOfflineLab = { onOpenLab("parabola") },
                )
            }

            if (messages.isEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MascotIcon(sizeDp = 44.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Решаем ДЗ честно — без ГДЗ и списывания",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            buildString {
                                append("Напиши условие или сфоткай задачу и свой черновик. ")
                                if (activeBook != null && activeChapter != null && subjectProgram.mode == ProgramMode.TEXTBOOK) {
                                    append("Я веду тебя строго по учебнику «${activeBook.title}» до главы «${activeChapter.title}» — по одному понятному шагу.")
                                } else {
                                    append("Я подскажу первый шаг, проверю твои выкладки и помогу дойти до ответа самому.")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val chapterTitle = activeChapter?.title ?: selectedSubject.title
                    CoachPromptChip("Объясни «$chapterTitle» на пальцах") {
                        sendToCoach("Объясни тему «$chapterTitle» на пальцах: главная идея, 1 короткий пример и частая ловушка, а потом дай мне 1 вопрос на понимание.")
                    }
                    CoachPromptChip("С чего начать задачу ДЗ?") {
                        inputText = "Помоги начать задачу ДЗ (не давай ответ): "
                    }
                    CoachPromptChip("Сфоткать черновик на проверку") {
                        photoImporters.camera()
                    }
                    CoachPromptChip("Фото из галереи") {
                        photoImporters.gallery()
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
                                .widthIn(max = 620.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 20.dp,
                                        topEnd = 20.dp,
                                        bottomStart = if (isUser) 20.dp else 6.dp,
                                        bottomEnd = if (isUser) 6.dp else 20.dp,
                                    ),
                                )
                                .background(if (isUser) Brand.Accent else Brand.Glass)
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
                                        tint = if (isUser) Brand.OnAccent else Brand.Accent,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        "Снимок задачи / черновика",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isUser) Brand.OnAccent.copy(alpha = 0.85f) else Brand.Accent,
                                    )
                                }
                            }
                            if (isUser) {
                                Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = Brand.OnAccent)
                            } else {
                                RichText(text = msg.text, sizePx = 16)
                            }
                            if (msg.solvedMilestone) {
                                Row(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(Brand.OkSoft)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Brand.Ok, modifier = Modifier.size(14.dp))
                                    Text("Решено самостоятельно · учтено в карте знаний", style = MaterialTheme.typography.labelSmall, color = Brand.Ok)
                                }
                            }
                        }
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            errorMsg?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Error)
            }
            Spacer(Modifier.height(6.dp))
        }

        // Нижняя панель ввода с быстрыми шагами и кнопками фото черновика
        BottomBar {
            if (messages.isNotEmpty() && !busy) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CoachPromptChip("Не понял этот шаг") {
                        sendToCoach("Объясни этот шаг проще, на маленьком примере с другими числами.")
                    }
                    CoachPromptChip("Какое правило здесь нужно?") {
                        sendToCoach("Напомни формулу или правило из нашей главы, которое здесь применяется, но сам шаг оставь мне.")
                    }
                    CoachPromptChip("Фото моего черновика") {
                        photoImporters.camera()
                    }
                    CoachPromptChip("Дай похожую задачу") {
                        sendToCoach("Придумай одну похожую задачу по нашей главе на других числах для самопроверки (без ответа).")
                    }
                }
            }

            if (pendingPhotoLabel != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.AccentSoft)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.ic_image), contentDescription = null, tint = Brand.Accent, modifier = Modifier.size(18.dp))
                        Text(pendingPhotoLabel!!, style = MaterialTheme.typography.labelMedium, color = Brand.Accent)
                    }
                    Icon(
                        painterResource(R.drawable.ic_close),
                        contentDescription = "Убрать фото",
                        tint = Brand.Accent,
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
                RoundIconButton(R.drawable.ic_camera, "Снять ДЗ или черновик") {
                    photoImporters.camera()
                }
                RoundIconButton(R.drawable.ic_image, "Выбрать фото из галереи") {
                    photoImporters.gallery()
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    maxLines = 3,
                    placeholder = { Text("Условие ДЗ, твой шаг или вопрос…") },
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendToCoach() }),
                )
                val canSend = !busy && (inputText.isNotBlank() || pendingPhotoBytes != null)
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (canSend) Brand.Accent else Brand.Line)
                        .clickable(enabled = canSend) { sendToCoach() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_send),
                        contentDescription = "Отправить",
                        tint = if (canSend) Brand.OnAccent else Brand.InkSoft,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CoachPromptChip(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(Brand.Glass)
            .border(1.dp, Brand.Line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = Brand.Accent)
    }
}

@Composable
internal fun GigaChatQuickSetupCard(
    keyValue: String,
    onKeyChange: (String) -> Unit,
    connecting: Boolean,
    errorText: String?,
    onOpenStudio: () -> Unit,
    onConnect: () -> Unit,
    onMoreProviders: () -> Unit,
    onOpenOfflinePractice: (() -> Unit)? = null,
    onOpenOfflineLab: (() -> Unit)? = null,
) {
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
                Text("Бесплатный ИИ в России без VPN", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Text("Сбер GigaChat · 365 млн токенов физлицам по Сбер ID (с поддержкой фото тетрадей)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Text(
            "1. Открой developers.sber.ru/studio и войди по Сбер ID.\n" +
                "2. Нажми «Создать проект» → «GigaChat API» → «Получить ключ».\n" +
                "3. Вставь Authorization Key сюда — сертификат Минцифры уже встроен в приложение!",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SoftButton(
            text = "Открыть Sber Studio за бесплатным ключом ↗",
            modifier = Modifier.fillMaxWidth(),
            icon = R.drawable.ic_open,
            onClick = onOpenStudio,
        )

        OutlinedTextField(
            value = keyValue,
            onValueChange = onKeyChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            label = { Text("Authorization Key (GigaChat)") },
            placeholder = { Text("Вставь ключ Base64 из Sber Studio") },
        )

        if (connecting) LinearProgressIndicator(Modifier.fillMaxWidth())
        errorText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Error) }

        InkButton(
            text = if (connecting) "Проверяю подключение…" else "Подключить GigaChat без VPN",
            modifier = Modifier.fillMaxWidth(),
            enabled = !connecting && keyValue.isNotBlank(),
            icon = R.drawable.ic_check,
            onClick = onConnect,
        )

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LinkText("Yandex AI / ProxyAPI / свой шлюз", onClick = onMoreProviders)
        }

        if (onOpenOfflinePractice != null && onOpenOfflineLab != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton("Офлайн-урок", Modifier.weight(1f), icon = R.drawable.ic_target, onClick = onOpenOfflinePractice)
                SoftButton("Живые графики", Modifier.weight(1f), icon = R.drawable.ic_axes, onClick = onOpenOfflineLab)
            }
        }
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
