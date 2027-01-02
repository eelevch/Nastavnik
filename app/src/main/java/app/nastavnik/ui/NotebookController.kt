package app.nastavnik.ui

import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.nastavnik.BuildConfig
import app.nastavnik.NastavnikApp
import app.nastavnik.ai.Mark
import app.nastavnik.ai.MarkKind
import app.nastavnik.ai.MentorActionKind
import app.nastavnik.ai.MentorPageAction
import app.nastavnik.ai.NBox
import app.nastavnik.ai.Prompts
import app.nastavnik.capture.ImageUtils
import app.nastavnik.data.DeviceProfile
import app.nastavnik.geom.IRect
import app.nastavnik.ink.CanvasBookmark
import app.nastavnik.ink.InkPage
import app.nastavnik.ink.InkView
import app.nastavnik.ink.LectureAudioController
import app.nastavnik.ink.LectureAudioTrack
import app.nastavnik.ink.NotebookMeta
import app.nastavnik.ink.NotebookPdfExporter
import app.nastavnik.ink.NotebookStore
import app.nastavnik.ink.SavedChatCodec
import app.nastavnik.ink.PageRenderer
import app.nastavnik.study.AppWidgets
import android.graphics.Bitmap
import app.nastavnik.ink.A4_H
import app.nastavnik.ink.PAGE_W
import app.nastavnik.ink.PageMark
import app.nastavnik.ink.PageSnippet
import app.nastavnik.ink.Paper
import app.nastavnik.ink.Tool
import app.nastavnik.ink.EditTool
import app.nastavnik.ink.ShapeKind
import app.nastavnik.ink.Stroke
import app.nastavnik.ink.TextBox
import app.nastavnik.ink.UndoStack
import app.nastavnik.notes.NotebookIndexLogic
import app.nastavnik.session.AnswerUi
import app.nastavnik.session.AskKind
import app.nastavnik.session.MentorSession
import app.nastavnik.study.PracticePrompts
import app.nastavnik.session.ShotGeometry
import app.nastavnik.session.ShotResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Всё, что происходит в открытой тетради: страницы, сохранение, инструменты и наставник, который видит
 * текущую страницу (с номерами строк) и остальные страницы тетради как контекст.
 */
/**
 * На какой странице открыть тетрадь: тетрадь → страница. Действует 15 секунд после [set] — экран тетради при переходе
 * может собраться дважды, и оба раза должен открыться на этой странице.
 */
object NotebookStart {
    @Volatile private var target: Triple<Long, Long, Long>? = null

    fun set(notebookId: Long, pageId: Long) { target = Triple(notebookId, pageId, System.currentTimeMillis()) }

    fun take(notebookId: Long): Long? =
        target?.takeIf { it.first == notebookId && System.currentTimeMillis() - it.third < 15_000L }?.second
}

object NotebookVisionDemoStart {
    @Volatile private var pending: Triple<Long, String, Long>? = null

    fun put(notebookId: Long, mode: String) {
        pending = Triple(notebookId, mode, System.currentTimeMillis())
    }

    fun take(notebookId: Long): String? =
        pending?.takeIf { it.first == notebookId && System.currentTimeMillis() - it.third < 20_000L }
            ?.also { pending = null }
            ?.second
}

class NotebookController(val app: NastavnikApp, val notebookId: Long, private val scope: CoroutineScope) : InkView.Listener {
    private val nbs = app.notebooks
    val ink = InkView(app).also {
        it.listener = this
        it.contentDescription = "Лист тетради"
    }

    var meta by mutableStateOf<NotebookMeta?>(null)
        private set
    var pages by mutableStateOf<List<InkPage>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set

    // Инструменты (цвет ручки и «писать пальцем» запоминаются между тетрадями).
    var editTool by mutableStateOf(EditTool.PEN)
        private set
    var penColor by mutableIntStateOf(app.settings.penColor())
        private set
    var markerColor by mutableIntStateOf(MARKERS.first())
        private set
    var penWidth by mutableFloatStateOf(3.2f)
        private set
    var markerWidth by mutableFloatStateOf(InkView.HIGHLIGHTER_W)
        private set
    var partialEraser by mutableStateOf(false)
        private set
    var shapeKind by mutableStateOf(ShapeKind.LINE)
        private set
    var textSize by mutableFloatStateOf(TEXT_SIZES[1])
        private set
    var fingerDraws by mutableStateOf(app.settings.fingerDraws())
        private set

    /** Где плашка инструментов: у правого края или у левого, и на какой высоте (0 — сверху, 1 — снизу). */
    var railRight by mutableStateOf(app.settings.railRight())
        private set
    var railY by mutableFloatStateOf(app.settings.railY())
        private set

    /** Панель кистей всегда закреплена наверху в верхней строке конспекта. */
    val toolBarTop: Boolean = true

    /** Развёрнута ли верхняя панель кистей во всю ширину экрана. */
    var toolBarExpanded by mutableStateOf(app.settings.toolBarExpanded())
        private set

    fun toggleToolBarExpanded() {
        toolBarExpanded = !toolBarExpanded
        app.settings.setToolBarExpanded(toolBarExpanded)
    }

    /** Настраиваемый порядок элементов верхней панели редактора. */
    var topBarItems by mutableStateOf(NotebookBarItem.decode(app.settings.notebookTopBarItems()))
        private set

    fun updateTopBarItems(items: List<NotebookBarItem>) {
        topBarItems = items.distinct()
        app.settings.setNotebookTopBarItems(NotebookBarItem.encode(topBarItems))
    }

    fun resetTopBarItems() {
        topBarItems = NotebookBarItem.DEFAULT_ORDER
        app.settings.resetNotebookTopBarItems()
    }

    /** Обычная переписка в чате без отправки скриншота листа. */
    var textOnlyChat by mutableStateOf(app.settings.notebookTextOnlyChat())
        private set

    fun toggleTextOnlyChat() {
        textOnlyChat = !textOnlyChat
        app.settings.setNotebookTextOnlyChat(textOnlyChat)
        showHint(if (textOnlyChat) "Режим чата без скриншота" else "Режим со скриншотом листа")
    }

    /** Память всего предмета (RAG): подтягивать выжимки прошлых конспектов того же предмета. */
    var subjectMemory by mutableStateOf(!BuildConfig.MASS && app.settings.subjectMemory())
        private set

    fun toggleSubjectMemory() {
        if (BuildConfig.MASS) return
        subjectMemory = !subjectMemory
        app.settings.setSubjectMemory(subjectMemory)
        showHint(
            if (subjectMemory) "Память предмета включена — наставник видит прошлые лекции"
            else "Память предмета выключена",
        )
    }

    /** Индексация рукописи текущей тетради для поиска по смыслу и памяти предмета. */
    var indexingNotebook by mutableStateOf(false)
        private set
    var indexingStatus by mutableStateOf<String?>(null)
        private set
    private var indexJob: Job? = null

    fun indexCurrentNotebookHandwriting() {
        if (BuildConfig.MASS) return
        if (indexingNotebook) {
            indexJob?.cancel()
            indexingNotebook = false
            indexingStatus = null
            showHint("Индексация остановлена")
            return
        }
        val reason = app.settings.notReadyReason()
        if (reason != null) {
            showHint("$reason. Подключи нейросеть в настройках")
            return
        }
        indexingNotebook = true
        indexingStatus = "Подготовка…"
        indexJob = scope.launch {
            try {
                flushSaveNow()
                val res = app.notebookIndex.indexHandwritingWithAi(listOf(notebookId)) { done, total, _ ->
                    indexingStatus = if (total > 0) "Индексирую $done / $total…" else null
                }
                when {
                    res.error != null -> showHint(res.error)
                    res.indexedNow > 0 -> showHint("Проиндексировано страниц: ${res.indexedNow}")
                    res.skippedCached > 0 -> showHint("Все рукописные страницы уже в индексе")
                    else -> showHint("На страницах пока нет рукописи для индексации")
                }
            } finally {
                indexingNotebook = false
                indexingStatus = null
            }
        }
    }

    /** Свободная позиция плавающей кнопки наставника на листе (нормированные 0..1). */
    var dockScale by mutableIntStateOf(app.settings.mentorDockScale())
        private set

    fun resizeDock(percent: Int) {
        dockScale = percent.coerceIn(100, 200)
        app.settings.setMentorDockScale(dockScale)
    }

    var dockX by mutableFloatStateOf(app.settings.mentorDockX())
        private set
    var dockY by mutableFloatStateOf(app.settings.mentorDockY())
        private set

    fun moveDock(x: Float, y: Float) {
        dockX = x.coerceIn(0f, 1f)
        dockY = y.coerceIn(0f, 1f)
        app.settings.setMentorDockPosition(dockX, dockY)
    }

    /** Режим фиксации: перемещение строго двумя пальцами, а зум закреплён. */
    var lockMode by mutableStateOf(false)
        private set

    fun toggleLockMode() {
        lockMode = !lockMode
        ink.lockMode = lockMode
        showHint(if (lockMode) "Фиксация листа: перемещение 2 пальцами, зум закреплён" else "Свободное перемещение и зум")
    }

    /** Полноэкранный режим чтения конспекта: без боковых плашек, плавающие элементы и кнопка наставника. */
    var fullScreen by mutableStateOf(false)
        private set

    fun toggleFullScreen() {
        fullScreen = !fullScreen
    }

    fun attachContext(context: android.content.Context) {
        ink.updateContext(context)
    }

    fun moveRail(right: Boolean, y: Float) {
        railRight = right
        railY = y
        app.settings.setRail(right, y)
    }

    /** Перо задержали — сейчас работает временный ластик (подсвечиваем его в палитре). */
    var tempEraser by mutableStateOf(false)
        private set

    /** Выделение лассо: рамка на экране, количество и метаданные выделенного. */
    var selection by mutableStateOf<RectF?>(null)
        private set
    var selectionCount by mutableIntStateOf(0)
        private set
    var hasColorableSelection by mutableStateOf(false)
        private set
    var selectedLinkedSnippet by mutableStateOf<PageSnippet?>(null)
        private set

    /** Скопированное лассо (можно вставить на другую страницу). */
    private var clipboard: Triple<List<Stroke>, List<TextBox>, List<PageSnippet>>? = null
    var canPaste by mutableStateOf(false)
        private set

    /** Коллбэк открытия учебника на странице по тапу на бейдж вырезки. */
    var onOpenReferencePage: ((bookId: String, pageIndex: Int) -> Unit)? = null

    /** Короткая подсказка поверх листа: что произошло или как пользоваться инструментом. */
    var hint by mutableStateOf<String?>(null)
        private set
    var hintSeq by mutableIntStateOf(0)
        private set

    /** Просят напечатать текст: место на странице и текст, который правят (или null — новый). */
    var textRequest by mutableStateOf<Triple<Float, Float, TextBox?>?>(null)
        private set

    /** Сам проверять страницу, когда студент перестал писать. */
    var autoCheck by mutableStateOf(app.settings.notebookAutoCheck())
        private set

    /** Контрольная: до какого момента идёт (0 — не идёт). Наставник молчит, пока её не сдадут. */
    var examEndsAt by mutableLongStateOf(0L)
        private set
    val examActive: Boolean get() = examEndsAt > 0L
    private var examJob: Job? = null

    private val undos = HashMap<Long, UndoStack>()
    private var saveJob: Job? = null
    private var backgroundJob: Job? = null
    private val unsaved = mutableSetOf<Long>()
    private var lastSave: Job? = null
    private var generation = 0L
    var saveFailed by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    private var autoJob: Job? = null
    private var lastAutoAt = 0L
    private var lastAutoCheckedPageKey: Pair<Long, Long>? = null

    val mentor = MentorSession(app, scope, bindToSettings = false) { conv -> rememberConversation(conv) }

    /** Диктофон и плеер «Аудио-чернил» лекции (таймкоды привязаны к штрихам). */
    val audio = LectureAudioController(app, scope) { audioId, posMs ->
        ink.setAudioPlaybackPosition(audioId, posMs)
    }
    var audioHudOpen by mutableStateOf(false)
        private set
    val audioTracks: List<LectureAudioTrack> get() = meta?.audioTracks.orEmpty()

    private fun refreshAudioTapState() {
        ink.tapToReplayAudio = audioHudOpen || audioTracks.isNotEmpty() || audio.isPlaying
    }

    fun setAudioHudVisible(open: Boolean) {
        audioHudOpen = open
        refreshAudioTapState()
    }

    fun toggleAudioHud() = setAudioHudVisible(!audioHudOpen)

    fun startLectureRecording(): Boolean {
        val m = meta ?: return false
        val trackId = nbs.store.newId()
        val file = nbs.store.audioFile(notebookId, trackId)
        val ok = audio.startRecording(trackId, file)
        if (ok) {
            audioHudOpen = true
            refreshAudioTapState()
            showHint("Запись лекции идёт — пиши, штрихи привяжутся к голосу")
        } else {
            audio.errorMessage?.let(::showHint)
        }
        return ok
    }

    fun toggleLecturePause() {
        if (audio.toggleRecordingPause()) {
            showHint(if (audio.isRecordingPaused) "Запись на паузе" else "Запись продолжена")
        }
    }

    fun stopLectureRecording() {
        val res = audio.stopRecording()
        if (res == null) {
            showHint("Запись слишком короткая и не сохранена")
            refreshAudioTapState()
            return
        }
        val (trackId, durationMs) = res
        val m = meta ?: return
        val nextNum = m.audioTracks.size + 1
        val track = LectureAudioTrack(
            id = trackId,
            title = "Лекция $nextNum",
            durationMs = durationMs,
            createdAt = System.currentTimeMillis(),
            pageId = page?.id ?: 0L,
        )
        meta = m.copy(audioTracks = m.audioTracks + track, updatedAt = System.currentTimeMillis())
        refreshAudioTapState()
        enqueueSave()
        showHint("Аудио-чернила сохранены (${LectureAudioController.formatTime(durationMs)})")
    }

    fun playAudioTrack(trackId: Long, seekMs: Int = 0) {
        val file = nbs.store.audioFile(notebookId, trackId)
        if (audio.playTrack(trackId, file, seekMs)) {
            audioHudOpen = true
            refreshAudioTapState()
        } else {
            audio.errorMessage?.let(::showHint)
        }
    }

    fun togglePlayAudioTrack(trackId: Long) {
        val file = nbs.store.audioFile(notebookId, trackId)
        audio.togglePlayPause(trackId, file)
        audio.errorMessage?.let(::showHint)
        refreshAudioTapState()
    }

    fun deleteAudioTrack(trackId: Long) {
        val m = meta ?: return
        if (audio.playingTrackId == trackId) audio.stopPlayback()
        meta = m.copy(audioTracks = m.audioTracks.filterNot { it.id == trackId }, updatedAt = System.currentTimeMillis())
        app.appScope.launch(nbs.disk) { nbs.store.deleteAudioFile(notebookId, trackId) }
        refreshAudioTapState()
        enqueueSave()
        showHint("Аудиодорожка удалена")
    }

    override fun onAudioStrokeTapped(audioId: Long, offsetMs: Int) {
        if (audio.isRecording) return
        val track = audioTracks.firstOrNull { it.id == audioId } ?: return
        val preRoll = (offsetMs - 1500).coerceAtLeast(0)
        playAudioTrack(track.id, preRoll)
        showHint("▶ ${track.title} · ${LectureAudioController.formatTime(preRoll.toLong())}")
    }

    override fun onSnippetBadgeTapped(snippet: PageSnippet) {
        if (snippet.bookId.isBlank()) return
        onOpenReferencePage?.invoke(snippet.bookId, snippet.bookPage)
    }

    /** Вставить вырезку из учебника на текущую страницу с обратной гиперссылкой на книгу и страницу. */
    fun pasteReferenceSnippet(bitmap: Bitmap, bookId: String, bookTitle: String, pageIndex: Int) {
        val targetPage = page
        if (targetPage == null || closed) {
            if (!bitmap.isRecycled) bitmap.recycle()
            return
        }
        val bmpW = bitmap.width.coerceAtLeast(1)
        val bmpH = bitmap.height.coerceAtLeast(1)
        scope.launch {
            val snippetId = nbs.store.newId()
            val saved = try {
                nbs.saveSnippetImage(notebookId, snippetId, bitmap)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            if (saved == null) {
                showHint("Не удалось вставить вырезку на лист")
                return@launch
            }
            val (fileName, readyBmp) = saved
            val curPage = page ?: return@launch
            val vp = RectF()
            val hasVp = ink.viewportInPage(vp)
            val aspect = bmpH.toFloat() / bmpW.toFloat()
            val baseW = if (hasVp) minOf(PAGE_W * 0.68f, vp.width() * 0.72f) else PAGE_W * 0.64f
            var snipW = baseW.coerceIn(220f, 760f)
            var snipH = snipW * aspect
            val maxH = if (curPage.infinite) 900f else minOf(curPage.height * 0.55f, 760f)
            if (snipH > maxH) {
                snipH = maxH
                snipW = (snipH / aspect).coerceIn(120f, 760f)
            }
            var sx = if (hasVp) vp.centerX() - snipW * 0.5f else (PAGE_W - snipW) * 0.5f
            var sy = if (hasVp) vp.centerY() - snipH * 0.5f else 140f
            if (!curPage.infinite) {
                sx = sx.coerceIn(24f, (PAGE_W - snipW - 24f).coerceAtLeast(24f))
                sy = sy.coerceIn(24f, (curPage.height - snipH - PageSnippet.BADGE_H - 32f).coerceAtLeast(24f))
            }
            val snippet = PageSnippet(
                id = snippetId,
                x = sx,
                y = sy,
                width = snipW,
                height = snipH,
                fileName = fileName,
                bookId = bookId,
                bookTitle = bookTitle.trim(),
                bookPage = pageIndex.coerceAtLeast(0),
            )
            ink.insertSnippet(snippet, readyBmp)
            editTool = EditTool.LASSO
            showHint("Вырезка на листе · потяни за угол для размера")
        }
    }

    data class MentorChatMessage(
        val id: Long = System.currentTimeMillis(),
        val isUser: Boolean,
        val text: String,
        val kind: AskKind = AskKind.USER,
        val answer: AnswerUi? = null,
        val timestamp: Long = System.currentTimeMillis(),
    )

    /** История сообщений чата наставника в рамках текущей сессии тетради. */
    val chatMessages = mutableStateListOf<MentorChatMessage>()

    /** Статус предложенных наставником действий на листе: "PENDING", "APPROVED", "DISMISSED". */
    val actionStates = mutableStateMapOf<Long, String>()

    private var closed = false
    private var lastChatId = 0L

    @Synchronized
    private fun nextChatId(): Long {
        val next = maxOf(System.currentTimeMillis() * 10L, lastChatId + 1L)
        lastChatId = next
        return next
    }

    fun clearChat() {
        chatMessages.clear()
        actionStates.clear()
        mentor.newTask()
        ink.marks = emptyList()
        rejectedMarks.clear()
        app.getSharedPreferences("notebook_chats", 0).edit().remove(notebookId.toString()).apply()
        app.appScope.launch(nbs.disk) {
            nbs.store.deleteChat(notebookId)
        }
    }

    fun saveChatToDisk() {
        val msgs = chatMessages.toList()
        val states = actionStates.toMap()
        app.appScope.launch(nbs.disk) {
            if (msgs.isEmpty()) {
                nbs.store.deleteChat(notebookId)
            } else {
                val jsonStr = SavedChatCodec.encode(msgs, states)
                nbs.store.saveChat(notebookId, jsonStr)
            }
        }
    }

    init {
        ink.audioTimestampProvider = { audio.currentRecordingStamp() }
        mentor.subjectContextProvider = { question ->
            if (BuildConfig.MASS || !subjectMemory) {
                emptyList()
            } else {
                val m = meta
                val p = page
                val pageText = if (m != null && p != null) {
                    NotebookIndexLogic.extractLocalText(m, p.snapshot(), index)
                } else ""
                app.notebookIndex.subjectContextFor(
                    notebookId = notebookId,
                    subject = m?.subject.orEmpty(),
                    query = question,
                    currentPageText = pageText,
                )
            }
        }
        scope.launch {
            mentor.state.collect { ui ->
                val ans = ui.answer ?: return@collect
                if (ans.kind == AskKind.WATCH) return@collect
                val idx = chatMessages.indexOfLast { !it.isUser && it.answer?.question == ans.question && (it.answer.seq == ans.seq || it.answer.streaming) }
                if (idx >= 0) {
                    chatMessages[idx] = chatMessages[idx].copy(answer = ans)
                } else if (ans.marks.isNotEmpty() || ans.actions.isNotEmpty() || ans.errorText != null) {
                    chatMessages.add(MentorChatMessage(id = nextChatId(), isUser = false, text = "", kind = ans.kind, answer = ans))
                }
                refreshMarks(ans)
                if (!ans.streaming) {
                    if (ans.actions.isNotEmpty() && actionStates[ans.seq] == null) {
                        if (!app.settings.mentorRequirePermission()) {
                            approveActions(ans)
                        } else {
                            actionStates[ans.seq] = "PENDING"
                        }
                    }
                    saveChatToDisk()
                }
            }
        }
    }

    /** К какой странице относится ответ наставника и во сколько раз снимок меньше страницы. */
    private var answerPageId = 0L
    private var answerScale = 1f

    val page: InkPage? get() = pages.getOrNull(index)

    suspend fun load() {
        loadError = null
        try {
            readNotebook()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadError = "Не удалось открыть тетрадь. Проверьте свободное место и повторите попытку."
        } catch (_: OutOfMemoryError) {
            loadError = "Для этой тетради не хватает памяти. Закройте другие приложения и попробуйте ещё раз."
        }
    }

    private suspend fun readNotebook() {
        val m = withContext(nbs.disk) { nbs.store.meta(notebookId) }
        if (m == null) {
            loadError = "Тетрадь удалена или недоступна на этом устройстве."
            return
        }
        val ps = withContext(nbs.disk) { nbs.store.loadPages(m) }
        if (ps.size != m.pages.size || ps.isEmpty()) {
            // Не подменяем повреждённые страницы пустыми и не удаляем их при выходе.
            loadError = "Часть страниц не удалось прочитать. Исходные файлы сохранены."
            return
        }
        meta = m
        pages = ps
        refreshAudioTapState()
        val convId = app.getSharedPreferences("notebook_chats", 0).getLong(notebookId.toString(), m.conversationId)
        if (convId > 0) mentor.useConversation(convId)
        answerPageId = 0L
        ink.marks = emptyList()
        rejectedMarks.clear()
        val savedRaw = withContext(nbs.disk) { nbs.store.loadChat(notebookId) }
        chatMessages.clear()
        actionStates.clear()
        if (!savedRaw.isNullOrBlank()) {
            val (restored, restoredStates) = SavedChatCodec.decodeWithStates(savedRaw)
            val seenIds = HashSet<Long>(restored.size)
            for (rawMsg in restored) {
                val msg = if (rawMsg.answer?.streaming == true) {
                    rawMsg.copy(answer = rawMsg.answer.copy(streaming = false, status = null))
                } else {
                    rawMsg
                }
                val uid = if (seenIds.add(msg.id)) msg.id else nextChatId()
                lastChatId = maxOf(lastChatId, uid)
                chatMessages.add(if (uid == msg.id) msg else msg.copy(id = uid))
            }
            actionStates.putAll(restoredStates)
            val lastBot = chatMessages.lastOrNull { !it.isUser && it.answer != null }
            lastBot?.answer?.let { ans -> refreshMarks(ans) }
        } else if (convId > 0) {
            var lastQuestion = ""
            val dbMsgs = withContext(Dispatchers.IO) {
                app.db.messages().forConversation(mentor.state.value.conversationId)
            }
            dbMsgs.forEach { message ->
                val user = message.role == "user"
                if (user) lastQuestion = message.text
                lastChatId = maxOf(lastChatId, message.id)
                chatMessages.add(
                    MentorChatMessage(
                        id = message.id,
                        isUser = user,
                        text = message.text,
                        timestamp = message.createdAt,
                        answer = if (user) null else AnswerUi(
                            seq = message.id,
                            kind = AskKind.USER,
                            question = lastQuestion,
                            streaming = false,
                            marks = listOf(Mark(MarkKind.NOTE, null, message.text)),
                        ),
                    )
                )
            }
        }
        val maxRestoredSeq = maxOf(
            chatMessages.maxOfOrNull { maxOf(it.id, it.answer?.seq ?: 0L) } ?: 0L,
            actionStates.keys.maxOrNull() ?: 0L,
        )
        mentor.ensureMinSeq(maxRestoredSeq)
        mentor.extraSystem = PracticePrompts.variantForMentor(m.tasks)
        applyTool()
        // Открываем целевую страницу ДЗ, иначе — последнюю страницу, на которой вносились изменения.
        val start = NotebookStart.take(notebookId)?.let { id -> ps.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
            ?: m.lastEditedPageId.takeIf { it != 0L }?.let { id -> ps.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
            ?: 0
        showPage(start)
        loaded = true
        if (BuildConfig.DEBUG) {
            NotebookVisionDemoStart.take(notebookId)?.let { mode ->
                scope.launch { applyDebugVisionDemoWhenReady(mode) }
            }
        }
    }

    fun showPage(i: Int) {
        val p = pages.getOrNull(i) ?: return
        flushSave()
        val direction = if (!loaded || i == index) 0 else if (i > index) 1 else -1
        index = i
        autoJob?.cancel()
        autoCheckProgress = 0f
        backgroundJob?.cancel()
        val bg = nbs.cachedBackground(notebookId, p)
        val cachedSnips = nbs.cachedSnippets(notebookId, p)
        // Индекс и редактируемый лист меняются за один кадр, даже если фото ещё загружается.
        ink.setPage(p, bg, undos.getOrPut(p.id) { UndoStack() }, direction, cachedSnips)
        detectedPageLines = emptyList()
        refreshMarks()
        val needsBg = p.background != null && bg == null
        val needsSnips = p.snippets.isNotEmpty() && cachedSnips.size < p.snippets.map { it.fileName }.toSet().size
        if (needsBg || needsSnips) {
            backgroundJob = scope.launch {
                if (needsBg) {
                    val bitmap = nbs.background(notebookId, p)
                    if (page !== p) return@launch
                    if (bitmap == null) showHint("Подложка страницы недоступна")
                    else ink.setBackgroundForPage(p, bitmap)
                }
                if (needsSnips) {
                    val snips = nbs.snippetBitmaps(notebookId, p)
                    if (page !== p) return@launch
                    if (snips.isNotEmpty()) ink.setSnippetBitmapsForPage(p, snips)
                }
            }
        }
    }

    // ---------------- страницы ----------------

    private fun insertPages(at: Int, added: List<InkPage>) {
        val m = meta ?: return
        if (added.isEmpty() || closed) return
        flushSave()
        val insertAt = at.coerceIn(0, pages.size)
        pages = pages.toMutableList().apply { addAll(insertAt, added) }
        meta = m.copy(pages = pages.map { it.id }, lastEditedPageId = added.first().id)
        added.mapTo(unsaved) { it.id }
        showPage(insertAt)
        enqueueSave()
    }

    fun addPage(paper: Paper) {
        val inf = page?.infinite ?: app.settings.defaultInfiniteCanvas()
        insertPages(index + 1, listOf(InkPage(nbs.store.newId(), paper, infinite = inf)))
    }

    fun addImages(uris: List<Uri>) = append { nbs.prepareImages(notebookId, uris) }

    fun addPdf(uri: Uri) = append { nbs.preparePdf(notebookId, uri) }

    private fun append(block: suspend () -> List<InkPage>) {
        if (!loaded || importing) return
        importing = true
        scope.launch {
            try {
                val added = block()
                if (added.isEmpty()) showHint("Не удалось добавить страницы. Проверьте файл и свободное место.")
                else insertPages(pages.size, added)
            } finally {
                importing = false
            }
        }
    }

    /** Копия текущей страницы сразу после неё (вместе с подложкой). */
    fun duplicatePage() {
        scope.launch { duplicatePageSuspend() }
    }

    private suspend fun duplicatePageSuspend() {
        val snap = page?.snapshot() ?: return
        val id = nbs.store.newId()
        val bg = snap.background?.let { name ->
            val newName = NotebookStore.backgroundName(id)
            try {
                withContext(nbs.disk) {
                    nbs.store.background(notebookId, name).copyTo(nbs.store.background(notebookId, newName), overwrite = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showHint("Не удалось скопировать подложку страницы")
                return
            }
            newName
        }
        val at = pages.indexOfFirst { it.id == snap.id }
        if (at < 0) return
        val clonedSnippets = ArrayList<PageSnippet>(snap.snippets.size)
        for (sn in snap.snippets) {
            val newSid = nbs.store.newId()
            val newName = NotebookStore.snippetFileName(newSid)
            val copied = withContext(nbs.disk) {
                runCatching {
                    val src = nbs.store.snippetFile(notebookId, sn.fileName)
                    if (src.exists()) {
                        src.copyTo(nbs.store.snippetFile(notebookId, newName), overwrite = true)
                        true
                    } else false
                }.getOrDefault(false)
            }
            clonedSnippets += if (copied) sn.copy(id = newSid, fileName = newName) else sn.copy(id = newSid)
        }
        val copy = InkPage(id, snap.paper, bg, snap.height, snap.strokes, snap.texts, snap.infinite, ArrayList(snap.bookmarks), clonedSnippets)
        insertPages(at + 1, listOf(copy))
        showHint("Страница скопирована")
    }

    /** Переставить страницу [from] на место [to]. */
    fun movePage(from: Int, to: Int) {
        val m = meta ?: return
        if (from !in pages.indices || to !in pages.indices || from == to) return
        val current = page?.id
        val list = pages.toMutableList().apply { add(to, removeAt(from)) }
        pages = list
        index = list.indexOfFirst { it.id == current }.coerceAtLeast(0)
        val nm = m.copy(pages = list.map { it.id }, updatedAt = System.currentTimeMillis())
        meta = nm
        enqueueSave()
    }

    /** Миниатюра страницы для обзора тетради. */
    suspend fun thumbnail(p: InkPage, widthPx: Int): Bitmap {
        val snap = p.snapshot()
        val bg = nbs.background(notebookId, snap)
        val snips = nbs.snippetBitmaps(notebookId, snap)
        return withContext(Dispatchers.Default) {
            val isWeak = DeviceProfile.isWeakDevice(app)
            val cfg = if (isWeak) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            PageRenderer.render(snap, bg, widthPx, cfg, snippetBitmaps = snips)
        }
    }

    fun deletePage() {
        val m = meta ?: return
        val p = page ?: return
        if (pages.size <= 1) return
        saveJob?.cancel()
        unsaved.remove(p.id)
        undos.remove(p.id)
        val remaining = pages.filterNot { it.id == p.id }
        if (remaining.isEmpty()) return
        pages = remaining
        val next = index.coerceIn(0, pages.lastIndex)
        meta = m.copy(pages = pages.map { it.id }, lastEditedPageId = pages[next].id)
        showPage(next)
        enqueueSave(removedId = p.id)
    }

    fun setPaper(paper: Paper) {
        val p = page ?: return
        p.paper = paper
        p.touch()
        ink.pageChanged()
        onPageEdited()
    }

    /** Одна бумага на всю тетрадь: все страницы без подложки (фото и PDF не трогаем). */
    fun setPaperAll(paper: Paper) {
        val m = meta ?: return
        pages.filter { it.background == null }.forEach { it.paper = paper; it.touch() }
        ink.pageChanged()
        pages.filter { it.background == null }.mapTo(unsaved) { it.id }
        meta = m.copy(paper = paper.name)
        enqueueSave()
    }

    /** Масштаб листа: 1 — по ширине экрана. */
    var zoom by mutableFloatStateOf(1f)
        private set

    /** Текущее окно камеры в координатах страницы (для мини-карты и ориентировки бесконечного полотна). */
    var viewport by mutableStateOf<RectF?>(null)
        private set

    /** Счётчик изменений закладок/формата полотна для мгновенного обновления HUD. */
    var canvasRevision by mutableIntStateOf(0)
        private set

    val isInfinite: Boolean get() = page?.infinite == true
    val bookmarks: List<app.nastavnik.ink.CanvasBookmark> get() = page?.bookmarks?.toList().orEmpty()

    override fun onZoomChanged(zoom: Float) {
        this.zoom = zoom
    }

    override fun onViewportChanged(viewport: RectF, zoom: Float) {
        this.viewport = viewport
        this.zoom = zoom
    }

    fun fitWidth() = ink.animateFitWidth()
    fun fitAllCanvas() = ink.fitAllContent()
    fun panCanvasTo(x: Float, y: Float, targetZoom: Float? = null) = ink.panTo(x, y, targetZoom)

    /** Переключить формат текущей страницы (или всей тетради без подложек) между A4 и бесконечным полотном. */
    fun setInfiniteCanvas(on: Boolean, allPages: Boolean = false) {
        val p = page ?: return
        if (p.background != null && on) {
            showHint("На странице с фото или PDF доступно только A4")
            return
        }
        if (allPages) {
            pages.filter { it.background == null }.forEach {
                it.infinite = on
                it.touch()
                unsaved.add(it.id)
            }
        } else {
            p.infinite = on
            p.touch()
            unsaved.add(p.id)
        }
        app.settings.setDefaultInfiniteCanvas(on)
        canvasRevision++
        ink.fitWidth()
        ink.pageChanged()
        enqueueSave()
        showHint(if (on) "Бесконечное полотно включено" else "Формат листа A4")
    }

    /** Поставить закладку в центре текущего вида на бесконечном полотне. */
    fun addBookmark(rawTitle: String = "") {
        val p = page ?: return
        val vp = RectF()
        val hasVp = ink.viewportInPage(vp)
        val cx = if (hasVp) vp.centerX() else 500f
        val cy = if (hasVp) vp.centerY() else 400f
        val title = rawTitle.trim().ifEmpty { "Закладка ${p.bookmarks.size + 1}" }.take(40)
        p.bookmarks += CanvasBookmark(
            id = nbs.store.newId(),
            title = title,
            x = cx,
            y = cy,
            zoom = zoom.coerceIn(0.2f, 5f),
        )
        p.touch()
        canvasRevision++
        onPageEdited()
        showHint("Закладка «$title» сохранена")
    }

    fun removeBookmark(id: Long) {
        val p = page ?: return
        if (p.bookmarks.removeAll { it.id == id }) {
            p.touch()
            canvasRevision++
            onPageEdited()
        }
    }

    fun goToBookmark(bm: app.nastavnik.ink.CanvasBookmark) {
        ink.panTo(bm.x, bm.y, bm.zoom)
    }

    fun rename(title: String) {
        val m = meta ?: return
        meta = m.copy(title = title.trim().ifEmpty { m.title })
        enqueueSave()
    }

    fun setSubject(subject: String) {
        val m = meta ?: return
        meta = m.copy(subject = subject.trim())
        enqueueSave()
    }

    fun clearPage() = ink.clearPage()
    fun undo() = ink.undo()
    fun redo() = ink.redo()

    // ---------------- инструменты ----------------

    fun pickTool(t: EditTool) {
        val safe = if (t == EditTool.TEXT) EditTool.PEN else t
        if (editTool == safe) return
        editTool = safe
        applyTool()
    }

    fun pickPen(color: Int) {
        penColor = color
        app.settings.setPenColor(color)
        if (editTool != EditTool.SHAPE) editTool = EditTool.PEN
        applyTool()
    }

    fun pickMarker(color: Int) {
        markerColor = color
        editTool = EditTool.HIGHLIGHTER
        applyTool()
    }

    fun changePenWidth(w: Float) {
        penWidth = w
        applyTool()
    }

    fun changeMarkerWidth(w: Float) {
        markerWidth = w
        applyTool()
    }

    fun choosePartialEraser(on: Boolean) {
        partialEraser = on
        applyTool()
    }

    fun pickShape(k: ShapeKind) {
        shapeKind = if (k == ShapeKind.AXES) ShapeKind.LINE else k
        editTool = EditTool.SHAPE
        applyTool()
    }

    fun pickTextSize(size: Float) {
        textSize = size
    }

    fun toggleFinger() {
        fingerDraws = !fingerDraws
        app.settings.setFingerDraws(fingerDraws)
        applyTool()
        showHint(if (fingerDraws) "Пальцем пишешь, двумя — двигаешь лист" else "Пальцем двигаешь лист, пишешь пером")
    }

    fun showHint(text: String) {
        hint = text
        hintSeq++
    }

    // Выделение.
    fun deleteSelection() = ink.deleteSelection()
    fun duplicateSelection() = ink.duplicateSelection()
    fun recolorSelection(c: Int) = ink.recolorSelection(c)
    fun scaleSelection(factor: Float) = ink.scaleSelection(factor)
    fun clearSelection() = ink.clearSelection()
    fun openSelectedSnippetSource() {
        val sn = selectedLinkedSnippet ?: return
        onOpenReferencePage?.invoke(sn.bookId, sn.bookPage)
    }

    /** Задать вопрос наставнику конкретно по выделенной лассо области (штрихам, формулам, задачам). */
    fun askSelection(customQuestion: String? = null) {
        if (app.settings.notReadyReason() != null) return
        if (mentor.isBusy && !mentor.isWatchBusy) {
            showHint("Дождитесь ответа наставника")
            return
        }
        val p = page ?: return
        val bmp = ink.selectionSnapshot() ?: return
        val w = bmp.width
        val h = bmp.height
        val question = customQuestion ?: "На первом изображении — выделенный лассо фрагмент, на остальных — страницы всего конспекта. Объясни выделенный фрагмент относительно всего конспекта: как он связан с общим решением, всё ли верно и что делать дальше?"
        autoJob?.cancel()
        val now = System.currentTimeMillis()
        val userMsgId = nextChatId()
        val botMsgId = nextChatId()
        chatMessages.add(MentorChatMessage(id = userMsgId, isUser = true, text = customQuestion ?: "Объясни выделенное в контексте конспекта", kind = AskKind.USER, timestamp = now))
        chatMessages.add(
            MentorChatMessage(
                id = botMsgId,
                isUser = false,
                text = "",
                kind = AskKind.USER,
                answer = AnswerUi(seq = botMsgId, kind = AskKind.USER, question = question, streaming = true, status = "Изучаю выделенное в контексте конспекта…"),
                timestamp = now,
            )
        )
        saveChatToDisk()
        answerPageId = p.id
        answerScale = 1f
        showHint("Вопрос по выделенному отправлен")
        val allPages = pages.map { it.snapshot() }
        val sel = selectedContextPages
        mentor.ask(question, AskKind.USER) {
            val jpeg = withContext(Dispatchers.Default) {
                try {
                    val stream = java.io.ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, stream)
                    stream.toByteArray()
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            val geom = ShotGeometry(IRect(0, 0, w, h), w, h, 0, null, null)
            ShotGeometry.last = geom
            // Отправляем полную текущую страницу и остальные выбранные страницы конспекта для полного контекста
            val ctxPages = allPages
                .filter { it.id == p.id || sel == null || it.id in sel }
                .take(5)
                .map { contextImage(it) }
            ShotResult.Ok(jpeg, geom, null, ctxPages)
        }
    }

    /** Объяснить выделенный лассо фрагмент из открытого учебника — в контекст уходит ТОЛЬКО этот фрагмент. */
    fun askReferenceSnippet(bitmap: Bitmap, bookTitle: String, pageNumber: Int, customQuestion: String? = null) {
        if (app.settings.notReadyReason() != null) {
            if (!bitmap.isRecycled) bitmap.recycle()
            showHint("Подключите нейросеть в настройках")
            return
        }
        if (mentor.isBusy && !mentor.isWatchBusy) {
            if (!bitmap.isRecycled) bitmap.recycle()
            showHint("Дождитесь ответа наставника")
            return
        }
        val w = bitmap.width
        val h = bitmap.height
        val label = if (bookTitle.isNotBlank()) "«$bookTitle», стр. $pageNumber" else "учебника"
        val question = customQuestion ?: "На изображении — выделенный фрагмент из $label. Объясни понятно и по сути только то, что показано на этом фрагменте (без контекста остального конспекта)."
        autoJob?.cancel()
        val now = System.currentTimeMillis()
        val userMsgId = nextChatId()
        val botMsgId = nextChatId()
        chatMessages.add(MentorChatMessage(id = userMsgId, isUser = true, text = customQuestion ?: "Объясни фрагмент ($label)", kind = AskKind.USER, timestamp = now))
        chatMessages.add(
            MentorChatMessage(
                id = botMsgId,
                isUser = false,
                text = "",
                kind = AskKind.USER,
                answer = AnswerUi(seq = botMsgId, kind = AskKind.USER, question = question, streaming = true, status = "Разбираю выделенный фрагмент…"),
                timestamp = now,
            )
        )
        saveChatToDisk()
        showHint("Фрагмент учебника отправлен наставнику")
        mentor.ask(question, AskKind.USER) {
            val jpeg = withContext(Dispatchers.Default) {
                try {
                    val stream = java.io.ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)
                    stream.toByteArray()
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
            val geom = ShotGeometry(IRect(0, 0, w, h), w, h, 0, null, null)
            ShotGeometry.last = geom
            ShotResult.Ok(jpeg, geom, null, emptyList())
        }
    }

    fun copySelection() {
        val (s, t, sn) = ink.selectionCopy()
        if (s.isEmpty() && t.isEmpty() && sn.isEmpty()) return
        clipboard = Triple(s, t, sn)
        canPaste = true
        showHint("Скопировано — можно вставить на любую страницу")
    }

    fun paste() {
        val c = clipboard ?: return
        ink.paste(c.first, c.second, c.third)
        editTool = EditTool.LASSO
    }

    // Текст.
    fun submitText(text: String) {
        val r = textRequest ?: return
        textRequest = null
        ink.putText(r.first, r.second, text, r.third?.size ?: textSize, r.third?.color ?: penColor, r.third)
    }

    fun cancelText() {
        textRequest = null
    }

    fun toggleAutoCheck() {
        autoCheck = !autoCheck
        app.settings.setNotebookAutoCheck(autoCheck)
        if (!autoCheck) {
            autoJob?.cancel()
            autoCheckProgress = 0f
        }
    }

    private fun applyTool() {
        ink.editTool = editTool
        ink.color = if (editTool == EditTool.HIGHLIGHTER) markerColor else penColor
        ink.penWidth = penWidth
        ink.markerWidth = markerWidth
        ink.partialEraser = partialEraser
        ink.shapeKind = shapeKind
        ink.fingerDraws = fingerDraws
    }

    override fun onSelectionChanged(screen: RectF?, count: Int) {
        selection = screen
        selectionCount = count
        hasColorableSelection = if (screen != null) ink.hasColorableSelection else false
        selectedLinkedSnippet = if (screen != null) ink.selectedLinkedSnippet else null
    }

    override fun onTextRequest(x: Float, y: Float, existing: TextBox?) {
        textRequest = Triple(x, y, existing)
    }

    override fun onHint(text: String) = showHint(text)

    override fun onTemporaryEraser(active: Boolean) {
        tempEraser = active
    }

    // ---------------- сохранение ----------------

    override fun onUndoStateChanged(canUndo: Boolean, canRedo: Boolean) {
        this.canUndo = canUndo
        this.canRedo = canRedo
    }

    /** Во время письма приглушаем палитру и приостанавливаем отсчёт автопроверки. */
    var writing by mutableStateOf(false)
        private set
    var autoCheckProgress by mutableFloatStateOf(0f)
        private set
    var detectedPageLines by mutableStateOf<List<RectF>>(emptyList())
        private set
    var debugVisionAnswer by mutableStateOf<AnswerUi?>(null)
        private set
    var debugSilentOkAt by mutableLongStateOf(0L)
        private set
    var debugVisionFocusIdx by mutableStateOf<Int?>(null)
        private set
    var debugForcePanel by mutableStateOf<Boolean?>(null)
        private set
    private var writingJob: Job? = null

    suspend fun applyDebugVisionDemoWhenReady(mode: String) {
        if (!BuildConfig.DEBUG) return
        for (i in 0 until 80) {
            if (ink.width > 0 && ink.height > 0 && ink.page != null) break
            delay(50L)
        }
        delay(120L)
        applyDebugVisionDemo(mode)
    }

    fun applyDebugVisionDemo(mode: String) {
        if (!BuildConfig.DEBUG) return
        val p = page ?: return
        detectedPageLines = extractPageLineRects(p)
        writingJob?.cancel()
        autoJob?.cancel()
        writing = false
        autoCheckProgress = 0f
        debugVisionAnswer = null
        debugSilentOkAt = 0L
        debugVisionFocusIdx = null

        val lines = detectedPageLines
        when (mode.lowercase()) {
            "writing" -> {
                debugForcePanel = false
                writing = true
            }
            "autocheck" -> {
                debugForcePanel = false
                autoCheck = true
                autoCheckProgress = 0.62f
            }
            "reading" -> {
                debugForcePanel = false
                debugVisionAnswer = AnswerUi(
                    seq = 9001L,
                    kind = AskKind.QUICK,
                    question = "Проверь ход решения",
                    streaming = true,
                    status = "Смотрю на экран…",
                )
            }
            "analyzing", "line_focus" -> {
                val showPanel = mode.lowercase() == "analyzing"
                debugForcePanel = showPanel
                debugVisionFocusIdx = 1.coerceAtMost((lines.size - 1).coerceAtLeast(0))
                val ans = AnswerUi(
                    seq = 9002L,
                    kind = AskKind.QUICK,
                    question = "Проверь решение предела",
                    streaming = true,
                    status = "Думаю…",
                )
                debugVisionAnswer = ans
                if (showPanel) {
                    chatMessages.clear()
                    chatMessages.add(MentorChatMessage(id = 9001L, isUser = true, text = "Проверь решение предела"))
                    chatMessages.add(MentorChatMessage(id = 9002L, isUser = false, text = "", answer = ans))
                }
            }
        }
    }

    override fun onWritingStarted() {
        autoJob?.cancel()
        autoCheckProgress = 0f
        refreshWritingDecay()
    }

    private fun refreshWritingDecay() {
        writing = true
        writingJob?.cancel()
        writingJob = scope.launch {
            delay(1400)
            writing = false
        }
    }

    override fun onPageEdited() {
        val p = page ?: return
        unsaved.add(p.id)
        meta = meta?.copy(lastEditedPageId = p.id)
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            enqueueSave()
        }
        scheduleAutoCheck()
    }

    /** Снимаем копии на UI-потоке до смены индекса, запуская запись вне жизненного цикла экрана. */
    private fun enqueueSave(removedId: Long? = null) {
        val m = meta?.copy(updatedAt = System.currentTimeMillis()) ?: return
        meta = m
        val snapshots = pages.filter { it.id in unsaved }.map { it.snapshot() }
        val seq = ++generation
        lastSave = app.appScope.launch(nbs.disk) {
            val ok = try {
                snapshots.forEach { nbs.store.savePage(m.id, it) }
                nbs.store.saveMeta(m)
                if (removedId != null) nbs.store.deletePageFiles(m.id, removedId)
                true
            } catch (_: Exception) {
                false
            }
            if (ok && !BuildConfig.MASS) {
                runCatching { app.notebookIndex.syncLocalIndex(m.id) }
            }
            withContext(Dispatchers.Main.immediate) {
                if (ok) {
                    snapshots.forEach { saved ->
                        if (pages.any { it.id == saved.id && it.version == saved.version }) unsaved.remove(saved.id)
                    }
                }
                if (generation == seq) saveFailed = !ok
            }
        }
    }

    fun flushSave() {
        val pending = saveJob?.isActive == true
        saveJob?.cancel()
        saveJob = null
        if (pending || saveFailed) enqueueSave()
    }

    private suspend fun flushSaveNow() {
        flushSave()
        lastSave?.join()
    }

    /** Сбросить активное выделение и несохранённые штрихи, затем вернуть снимок страниц для экспорта в PDF. */
    suspend fun preparePdfExport(): Pair<NotebookMeta, List<InkPage>>? {
        clearSelection()
        flushSaveNow()
        val m = meta ?: return null
        if (pages.isEmpty()) return null
        return m to NotebookPdfExporter.snapshotPages(pages)
    }

    /** Уходим из тетради: сохранить страницу и обновить превью. Если конспект пустой — удаляем его. */
    fun close(discardUnused: Boolean = false) {
        if (closed) return
        closed = true
        if (audio.isRecording) stopLectureRecording()
        audio.release()
        saveJob?.cancel()
        backgroundJob?.cancel()
        autoJob?.cancel()
        autoCheckProgress = 0f
        examJob?.cancel()
        mentor.cancel()
        mentor.dismiss()
        answerPageId = 0L
        ink.marks = emptyList()
        rejectedMarks.clear()
        cachedMainShot = null
        contextCache.clear()
        cleanPageCache.clear()
        if (!loaded) return
        val m = meta ?: return
        // Пользовательское требование: если в тетради ничего не было сделано — удаляем её, не захламляя список
        val isEmpty = pages.all { it.strokes.isEmpty() && it.texts.isEmpty() && it.snippets.isEmpty() && it.background == null }
        if (discardUnused && isEmpty && pages.size == 1 && !importing &&
            app.references.pinned(notebookId) == null && m.tasks.isEmpty() && m.audioTracks.isEmpty() &&
            chatMessages.isEmpty() && mentor.state.value.conversationId == 0L) {
            app.appScope.launch(nbs.disk) {
                runCatching { nbs.store.delete(notebookId) }
                runCatching { app.notebookIndex.deleteNotebook(notebookId) }
                runCatching { AppWidgets.refreshAll(app) }
            }
            return
        }
        indexJob?.cancel()
        val firstSnap = pages.firstOrNull()?.snapshot() ?: return
        val activeSnippetFiles = pages.flatMapTo(HashSet()) { pg -> pg.snippets.map { it.fileName } }
        if (unsaved.isNotEmpty() || saveFailed) enqueueSave()
        saveChatToDisk()
        app.appScope.launch {
            lastSave?.join()
            withContext(nbs.disk) {
                runCatching { nbs.store.pruneUnusedSnippets(notebookId, activeSnippetFiles) }
            }
            if (!BuildConfig.MASS) {
                runCatching { app.notebookIndex.syncLocalIndex(notebookId) }
            }
            runCatching { nbs.saveThumb(m, firstSnap) }
            runCatching { AppWidgets.refreshAll(app) }
        }
    }

    private fun rememberConversation(conv: Long) {
        app.getSharedPreferences("notebook_chats", 0).edit().putLong(notebookId.toString(), conv).apply()
        val current = meta ?: return
        val updated = current.copy(conversationId = conv)
        meta = updated
        enqueueSave()
    }

    /** null означает все страницы, включая добавленные позже. */
    var selectedContextPages by mutableStateOf<Set<Long>?>(null)
        private set

    fun selectAllContextPages() { selectedContextPages = null }
    fun selectNoContextPages() { selectedContextPages = emptySet() }
    fun selectContextPage(id: Long, selected: Boolean) {
        val ids = selectedContextPages ?: pages.map { it.id }.toSet()
        selectedContextPages = if (selected) ids + id else ids - id
    }

    // ---------------- наставник ----------------

    fun ask(question: String, kind: AskKind) {
        val st = app.settings.load()
        if (app.settings.notReadyReason(st) != null) return
        if (mentor.isBusy) {
            if (kind == AskKind.WATCH || !mentor.isWatchBusy) {
                if (kind != AskKind.WATCH) showHint("Дождитесь ответа наставника")
                return
            }
        }
        autoJob?.cancel()
        autoCheckProgress = 0f
        page?.let { detectedPageLines = extractPageLineRects(it) }
        val useTextOnly = textOnlyChat && kind != AskKind.WATCH
        if (kind != AskKind.WATCH) {
            val now = System.currentTimeMillis()
            val userMsgId = nextChatId()
            val botMsgId = nextChatId()
            chatMessages.add(MentorChatMessage(id = userMsgId, isUser = true, text = question, kind = kind, timestamp = now))
            chatMessages.add(
                MentorChatMessage(
                    id = botMsgId,
                    isUser = false,
                    text = "",
                    kind = kind,
                    answer = AnswerUi(
                        seq = botMsgId,
                        kind = kind,
                        question = question,
                        streaming = true,
                        status = if (useTextOnly) "Думаю…" else "Смотрю на экран…",
                    ),
                    timestamp = now,
                )
            )
            saveChatToDisk()
        }
        val contextLimit = when {
            BuildConfig.MASS -> 1
            !st.seeNotebook -> 0
            else -> this.pages.size
        }
        mentor.ask(question, kind) {
            if (useTextOnly) ShotResult.TextOnly else shot(contextLimit)
        }
    }

    // ---------------- действия наставника на листе (строго с разрешения) ----------------

    fun approveActions(answer: AnswerUi) {
        if (answer.actions.isEmpty()) return
        actionStates[answer.seq] = "APPROVED"
        saveChatToDisk()
        scope.launch {
            for (action in answer.actions) {
                executeMentorAction(action, answer.geometry)
            }
            showHint("Готово: наставник обновил конспект (можно отменить)")
        }
    }

    fun dismissActions(answer: AnswerUi) {
        if (answer.actions.isEmpty()) return
        actionStates[answer.seq] = "DISMISSED"
        saveChatToDisk()
    }

    private fun actionAnchorPageRect(action: MentorPageAction, geometry: ShotGeometry?, p: InkPage): RectF? {
        val g = geometry
        if (g != null && action.box != null) {
            val s = g.toScreen(action.box)
            return RectF(s.left * answerScale, s.top * answerScale, s.right * answerScale, s.bottom * answerScale)
        }
        val lines = detectedPageLines.ifEmpty { extractPageLineRects(p) }
        action.lines?.firstOrNull()?.let { num ->
            return lines.getOrNull(num - 1)
        }
        action.after?.let { num ->
            return lines.getOrNull(num - 1)
        }
        return null
    }

    private suspend fun executeMentorAction(action: MentorPageAction, geometry: ShotGeometry?) {
        val pageTargeted = when (action.kind) {
            MentorActionKind.ERASE,
            MentorActionKind.CLEAR_PAGE,
            MentorActionKind.DUPLICATE_PAGE,
            MentorActionKind.DELETE_PAGE,
            -> true
            MentorActionKind.SET_PAPER -> !action.applyAllPages
            else -> false
        }
        if (pageTargeted && answerPageId != 0L && page?.id != answerPageId) {
            val ansIdx = pages.indexOfFirst { it.id == answerPageId }
            if (ansIdx >= 0) {
                showPage(ansIdx)
                delay(80L)
            } else if (action.kind == MentorActionKind.ERASE || action.kind == MentorActionKind.CLEAR_PAGE || action.kind == MentorActionKind.DELETE_PAGE) {
                return
            }
        }
        val p = page ?: return
        val anchor = actionAnchorPageRect(action, geometry, p)
        when (action.kind) {
            MentorActionKind.ERASE -> {
                val region = anchor ?: return
                ink.eraseInPageRect(region)
                page?.let { detectedPageLines = extractPageLineRects(it) }
            }
            MentorActionKind.CLEAR_PAGE -> ink.clearPage()
            MentorActionKind.ADD_PAGE -> {
                val paper = action.paper?.let { runCatching { Paper.valueOf(it) }.getOrNull() } ?: (p.paper)
                addPage(paper)
            }
            MentorActionKind.GOTO_PAGE -> {
                val targetIdx = ((action.targetPage ?: 1) - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                showPage(targetIdx)
                delay(180L)
            }
            MentorActionKind.DUPLICATE_PAGE -> {
                duplicatePageSuspend()
                delay(120L)
            }
            MentorActionKind.DELETE_PAGE -> {
                deletePage()
                delay(180L)
            }
            MentorActionKind.SET_PAPER -> {
                val paper = action.paper?.let { runCatching { Paper.valueOf(it) }.getOrNull() } ?: return
                if (action.applyAllPages) setPaperAll(paper) else setPaper(paper)
            }
            MentorActionKind.RENAME_NOTEBOOK -> if (action.text.isNotBlank()) rename(action.text)
            MentorActionKind.SET_SUBJECT -> if (action.text.isNotBlank()) setSubject(action.text)
        }
    }

    // ---------------- контрольная ----------------

    /** Начать контрольную на [minutes] минут: подсказок нет, по времени работа сдаётся сама. */
    fun startExam(minutes: Int) {
        autoJob?.cancel()
        mentor.dismiss()
        examEndsAt = System.currentTimeMillis() + minutes * 60_000L
        examJob?.cancel()
        examJob = scope.launch {
            delay(minutes * 60_000L)
            submitExam()
        }
    }

    /** Сдать работу: наставник проверяет всё и ставит оценку. */
    fun submitExam() {
        examJob?.cancel()
        examEndsAt = 0L
        ask(Prompts.EXAM_PROMPT, AskKind.USER)
    }

    fun cancelExam() {
        examJob?.cancel()
        examEndsAt = 0L
    }

    /** Студент перестал писать — через паузу тихо проверяем страницу (только если включено и не идёт контрольная). */
    private fun scheduleAutoCheck() {
        autoJob?.cancel()
        autoCheckProgress = 0f
        val st = app.settings.load()
        if (!autoCheck || examActive || app.settings.notReadyReason(st) != null) return
        val pauseMs = st.watchPauseSec.takeIf { it > 0 }?.let { it * 1000L } ?: AUTO_PAUSE_MS
        autoJob = scope.launch {
            val started = System.currentTimeMillis()
            while (true) {
                val elapsed = System.currentTimeMillis() - started
                if (elapsed >= pauseMs) break
                autoCheckProgress = (elapsed.toFloat() / pauseMs).coerceIn(0.02f, 1f)
                delay(80L)
            }
            autoCheckProgress = 0f
            val autoGap = if (BuildConfig.MASS) MASS_AUTO_GAP_MS else AUTO_GAP_MS
            if (System.currentTimeMillis() - lastAutoAt < autoGap || mentor.isBusy) return@launch
            val pageKey = pages.getOrNull(index)?.let { it.id to it.version }
            if (BuildConfig.MASS && pageKey != null && pageKey == lastAutoCheckedPageKey) return@launch
            // Ответ на вопрос студента не перебиваем.
            val a = mentor.state.value.answer
            if (a != null && a.kind != AskKind.WATCH) return@launch
            lastAutoAt = System.currentTimeMillis()
            if (BuildConfig.MASS && pageKey != null) lastAutoCheckedPageKey = pageKey
            ask(Prompts.WATCH_PROMPT, AskKind.WATCH)
        }
    }

    /** Извлекает упорядоченные строки записей/текста в координатах страницы для подсветки чтения и анализа. */
    private fun extractPageLineRects(p: InkPage): List<RectF> {
        val items = ArrayList<RectF>(p.strokes.size + p.texts.size)
        for (s in p.strokes) {
            val b = s.bounds()
            items += RectF(b[0], b[1], b[2], b[3])
        }
        for (t in p.texts) {
            val b = t.bounds()
            items += RectF(b[0], b[1], b[2], b[3])
        }
        if (items.isEmpty()) return emptyList()
        items.sortBy { it.top }
        val lines = ArrayList<RectF>()
        for (r in items) {
            val prev = lines.lastOrNull()
            if (prev != null && r.top <= prev.bottom + 14f && r.bottom >= prev.top - 14f) {
                prev.left = minOf(prev.left, r.left)
                prev.top = minOf(prev.top, r.top)
                prev.right = maxOf(prev.right, r.right)
                prev.bottom = maxOf(prev.bottom, r.bottom)
            } else {
                lines += RectF(r)
            }
        }
        if (p.infinite) {
            for (line in lines) {
                if (!line.left.isFinite() || !line.top.isFinite() || !line.right.isFinite() || !line.bottom.isFinite()) {
                    line.set(0f, 0f, 8f, 8f)
                    continue
                }
                line.left -= 8f
                line.top -= 6f
                line.right = maxOf(line.left + 8f, line.right + 8f)
                line.bottom = maxOf(line.top + 8f, line.bottom + 6f)
            }
            return lines
        }
        val safeH = p.height.takeIf { it.isFinite() && it > 16f } ?: A4_H
        val maxLeft = (PAGE_W - 8f).coerceAtLeast(0f)
        val maxTop = (safeH - 8f).coerceAtLeast(0f)
        for (line in lines) {
            if (!line.left.isFinite() || !line.top.isFinite() || !line.right.isFinite() || !line.bottom.isFinite()) {
                line.set(0f, 0f, 8f, 8f)
                continue
            }
            line.left = (line.left - 8f).coerceIn(0f, maxLeft)
            line.top = (line.top - 6f).coerceIn(0f, maxTop)
            val minRight = minOf(line.left + 8f, PAGE_W)
            val minBottom = minOf(line.top + 8f, safeH)
            line.right = (line.right + 8f).coerceIn(minRight, maxOf(minRight, PAGE_W))
            line.bottom = (line.bottom + 6f).coerceIn(minBottom, maxOf(minBottom, safeH))
        }
        return lines
    }

    private data class CachedContextPage(val pageId: Long, val version: Long, val jpeg: ByteArray)
    private val contextCache = LinkedHashMap<Long, CachedContextPage>(16, 0.75f, true)
    private var contextCacheBytes = 0

    private data class CachedMainShot(
        val pageId: Long,
        val version: Long,
        val jpeg: ByteArray,
        val geometry: ShotGeometry,
        val scale: Float,
    )
    private var cachedMainShot: CachedMainShot? = null

    private suspend fun contextImage(page: InkPage): ByteArray {
        val cached = contextCache[page.id]
        if (cached != null && cached.pageId == page.id && cached.version == page.version) return cached.jpeg
        val version = page.version
        val jpeg = nbs.renderJpeg(notebookId, page, ImageUtils.SMALL_PIXELS, 78)
        contextCache.remove(page.id)?.let { contextCacheBytes -= it.jpeg.size }
        if (version == page.version && jpeg.size <= CONTEXT_CACHE_BYTES) {
            while (contextCacheBytes + jpeg.size > CONTEXT_CACHE_BYTES && contextCache.isNotEmpty()) {
                val oldest = contextCache.entries.iterator()
                contextCacheBytes -= oldest.next().value.jpeg.size
                oldest.remove()
            }
            contextCache[page.id] = CachedContextPage(page.id, version, jpeg)
            contextCacheBytes += jpeg.size
        }
        return jpeg
    }

    /** Снимок текущей страницы и все остальные страницы тетради. Кэширует неизменённые листы. */
    private suspend fun shot(contextLimit: Int): ShotResult {
        val p = page ?: return ShotResult.Failed("Страница не открыта")
        flushSaveNow()
        answerPageId = p.id
        detectedPageLines = extractPageLineRects(p)
        rejectedMarks.clear()
        val main = cachedMainShot
        val (jpeg, geometry) = if (main != null && main.pageId == p.id && main.version == p.version) {
            answerScale = main.scale
            ShotGeometry.last = main.geometry
            main.jpeg to main.geometry
        } else {
            val bmp = nbs.render(notebookId, p, ImageUtils.MAX_PIXELS)
            val prepared = try {
                withContext(Dispatchers.Default) { ImageUtils.prepare(bmp, Rect(0, 0, bmp.width, bmp.height), numberLines = true) }
            } finally {
                bmp.recycle()
            }
            val r = prepared.screenRect
            val scale = PAGE_W / r.width().coerceAtLeast(1)
            answerScale = scale
            val geom = ShotGeometry(IRect(r.left, r.top, r.right, r.bottom), prepared.width, prepared.height, prepared.gutter, prepared.lines, prepared.luma)
            ShotGeometry.last = geom
            geom.lines?.lines?.takeIf { it.isNotEmpty() }?.let { tl ->
                detectedPageLines = tl.map { l ->
                    RectF(l.left * scale, l.top * scale, l.right * scale, l.bottom * scale)
                }
            }
            cachedMainShot = CachedMainShot(p.id, p.version, prepared.jpeg, geom, scale)
            prepared.jpeg to geom
        }
        // Остальные страницы — по близости к текущей, в порядке тетради (в массовой редакции — не более 1 предыдущей).
        val effectiveLimit = if (BuildConfig.MASS) contextLimit.coerceAtMost(1) else contextLimit
        val selectedIds = selectedContextPages
        val others = pages.withIndex()
            .filter {
                val allowedSide = if (BuildConfig.MASS) it.index < index else it.index != index
                allowedSide && (selectedIds == null || it.value.id in selectedIds)
            }
            .sortedBy { abs(it.index - index) }.take(effectiveLimit).sortedBy { it.index }
            .map { it.value.snapshot() }
        val context = others.map { contextImage(it) }
        return ShotResult.Ok(jpeg, geometry, null, context)
    }

    var marksVisible by mutableStateOf(true)
        private set

    private val rejectedMarks = mutableSetOf<Int>()

    fun toggleMarks() {
        marksVisible = !marksVisible
        refreshMarks()
    }

    /** Студент нажал «Не здесь»: фиксируем промах для разметки и переключаем подсветку на строку. */
    fun onMarkNotHere(number: Int) {
        rejectedMarks.add(number)
        val a = mentor.state.value.answer ?: return
        val m = a.marks.getOrNull(number - 1) ?: return
        app.coordStats.recordUserMiss(
            model = app.settings.load().model,
            line = m.lines?.first,
            box = m.box?.let { "[${it.left}, ${it.top}, ${it.right}, ${it.bottom}]" },
            question = meta?.title,
        )
        refreshMarks()
    }

    /** Отметки ответа — на странице, к которой он относится. */
    fun refreshMarks(a: AnswerUi? = mentor.state.value.answer) {
        val p = page
        ink.marks = if (!marksVisible || a == null || p == null || p.id != answerPageId) {
            emptyList()
        } else {
            val g = a.geometry
            a.marks.mapIndexedNotNull { i, m ->
                val num = i + 1
                val isRejected = num in rejectedMarks
                val lineBox = if (isRejected) {
                    m.lines?.firstOrNull()?.let { lineNum ->
                        g?.lines?.line(lineNum)?.let { l ->
                            NBox(
                                l.left.toFloat() / g.imageW,
                                l.top.toFloat() / g.imageH,
                                l.right.toFloat() / g.imageW,
                                l.bottom.toFloat() / g.imageH,
                            )
                        }
                    }
                } else null
                val b = (if (isRejected) lineBox else m.box) ?: return@mapIndexedNotNull null
                val s = g?.toScreen(b) ?: return@mapIndexedNotNull null
                PageMark(num, m.kind, RectF(s.left * answerScale, s.top * answerScale, s.right * answerScale, s.bottom * answerScale), m.drawing)
            }
        }
    }

    /** Показать место заметки [number] на странице. */
    fun focusMark(number: Int) {
        ink.selectedMark = number
        ink.marks.firstOrNull { it.number == number }?.let { ink.reveal(it.rect) }
    }

    private data class CachedCleanPage(val version: Long, val jpeg: ByteArray)
    private val cleanPageCache = LinkedHashMap<Long, CachedCleanPage>()

    /** Все страницы тетради — картинками для чистовика и анализа. Неизменённые страницы не перерисовываются. */
    suspend fun pageImages(): List<ByteArray> {
        flushSaveNow()
        val currentIds = pages.map { it.id }.toSet()
        cleanPageCache.keys.retainAll(currentIds)
        return pages.map { p ->
            val cached = cleanPageCache[p.id]
            if (cached != null && cached.version == p.version) {
                cached.jpeg
            } else {
                val jpeg = nbs.renderJpeg(notebookId, p, ImageUtils.MAX_PIXELS, 85)
                cleanPageCache[p.id] = CachedCleanPage(p.version, jpeg)
                jpeg
            }
        }
    }

    companion object {
        /** Синяя ручка — как у большинства студентов, чёрная, красная для пометок, зелёная. */
        val PENS = listOf(
            0xFF1F4FD1.toInt(), 0xFF16161A.toInt(), 0xFFD93A3A.toInt(), 0xFF1F9D60.toInt(),
            0xFFE07B1F.toInt(), 0xFF7A4BD1.toInt(),
        )
        val MARKERS = listOf(0xFFFFE15A.toInt(), 0xFFFF9BCB.toInt(), 0xFF9CD8FF.toInt(), 0xFFA6F0A0.toInt())
        val WIDTHS = floatArrayOf(2.2f, 3.2f, 5f)

        /** Размер печатного текста: мелкий, обычный, заголовок (в единицах страницы). */
        val TEXT_SIZES = floatArrayOf(16f, 22f, 32f)
        private const val SAVE_DELAY_MS = 800L
        private const val AUTO_PAUSE_MS = 7_000L
        private const val AUTO_GAP_MS = 40_000L
        private const val MASS_AUTO_GAP_MS = 120_000L
        private const val CONTEXT_CACHE_BYTES = 24 * 1024 * 1024
    }
}
