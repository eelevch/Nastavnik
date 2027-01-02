package app.nastavnik

import android.graphics.Bitmap
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.MotionEvent
import android.view.InputDevice
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.nastavnik.overlay.AnswerOverlay
import app.nastavnik.overlay.BubbleService
import app.nastavnik.session.ShotGeometry
import app.nastavnik.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Полный сценарий на эмуляторе с мок-сервером вместо api.anthropic.com:
 * вопрос → потоковый ответ с меткой места и [[ГОТОВО]] → рамка и заметка прямо на экране →
 * «Сделать чистовик» → предпросмотр → сохранение. Отдельно: рамка едет вместе с прокруткой.
 */
@RunWith(AndroidJUnit4::class)
class MentorFlowTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private val device = UiDevice.getInstance(instr)
    private val pkg = ctx.packageName
    private lateinit var server: MockWebServer
    private val bodies = CopyOnWriteArrayList<String>()

    /**
     * Ответ «нейросети» со строкой из текущей разметки снимка, как сделала бы настоящая модель.
     */
    private fun answer(): String {
        val spec = ShotGeometry.last?.lines?.lines?.firstOrNull()?.let { "стр ${it.number}" } ?: "стр 1"
        return "@@ тема Исследование функции\n@@ ok $spec\n" +
            "Верно! Экстремумы найдены правильно.\n@@ подробнее\n" +
            "Производная \$f'(x) = 3x^2 - 3\$ найдена правильно, и точки \$x = \\pm 1\$ тоже.\n\n" +
            "\$\$f(-1) = 2,\\quad f(1) = -2\$\$\n[[ГОТОВО]]"
    }

    private fun sse(text: String): String = buildString {
        append("event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"id\":\"m\"}}\n\n")
        append("event: content_block_start\ndata: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\n")
        // Отдаём ответ кусочками, как настоящий стрим.
        text.chunked(12).forEach { part ->
            val t = JsonPrimitive(part).toString() // уже в кавычках и экранирован
            append("event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":$t}}\n\n")
        }
        append("event: message_delta\ndata: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"}}\n\n")
        append("event: message_stop\ndata: {\"type\":\"message_stop\"}\n\n")
    }

    @Before
    fun setUp() {
        // Mascot animations keep sending accessibility events. Bound implicit waits per lookup.
        Configurator.getInstance().waitForIdleTimeout = 500L
        val note = ctx.assets.open("sample_note.json").bufferedReader().use { it.readText() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                bodies += body
                return if (body.contains("\"stream\":true")) {
                    MockResponse().setHeader("content-type", "text/event-stream").setBody(sse(answer()))
                } else {
                    // Модель «обернула» JSON в ```json — парсер должен справиться.
                    val text = when {
                        body.contains("тренировочный вариант из") -> VARIANT_JSON
                        body.contains("Составь мини-тест") -> QUIZ_JSON
                        body.contains("повторять материал по карточкам") -> "{\"q\":\"Чему равна производная \$x^3\$?\",\"a\":\"\$3x^2\$\"}"
                        else -> "Вот чистовик:\n```json\n$note\n```"
                    }
                    val resp = buildJsonObject {
                        put("content", buildJsonArray { add(buildJsonObject { put("type", "text"); put("text", text) }) })
                        put("stop_reason", "end_turn")
                    }
                    MockResponse().setHeader("content-type", "application/json").setBody(resp.toString())
                }
            }
        }
        server.start()
        device.executeShellCommand("settings put global hide_error_dialogs 1")
        dismissSystemAnr()
        device.executeShellCommand("appops set $pkg SYSTEM_ALERT_WINDOW allow")
        device.executeShellCommand("appops set $pkg PROJECT_MEDIA allow")
        val s = ctx.app.settings
        s.setProvider(app.nastavnik.ai.AiProvider.ANTHROPIC)
        s.setOnboardingDone(true)
        s.setProjectionExplained(true)
        s.setApiKey("sk-ant-test")
        s.setActiveConversation(0)
        s.setWatchPauseSec(0)
        s.setDebugBaseUrl(server.url("/").toString().trimEnd('/'))
        s.setEditorTipsShown()
    }

    @After
    fun tearDown() {
        ctx.app.settings.setDebugBaseUrl(null)
        BubbleService.stop(ctx)
        server.shutdown()
        SystemClock.sleep(500)
    }

    private fun screenshot(name: String) {
        val f = File(ctx.cacheDir, "$name.png")
        if (!device.takeScreenshot(f)) return
        val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return
        val w = 760
        val small = Bitmap.createScaledBitmap(bmp, w, (bmp.height * w.toFloat() / bmp.width).toInt(), true)
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 60, out)
        println("IMG-BEGIN $name")
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP).chunked(3000).forEach { println("IMG-DATA $it") }
        println("IMG-END $name")
    }

    /** Эмулятор иногда показывает «… isn't responding» про чужое приложение — закрываем, чтобы не мешало. */
    private fun dismissSystemAnr() {
        if (device.hasObject(By.textContains("isn't responding")) || device.hasObject(By.textContains("не отвечает"))) {
            (device.findObject(By.text("Wait")) ?: device.findObject(By.text("Подождать")))?.click()
            SystemClock.sleep(800)
        }
    }

    /** Прокрутить к тексту средствами UiScrollable (надёжно на длинных экранах) и проверить, что он есть. */
    private fun scrollToText(text: String): Boolean {
        runCatching {
            androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true)).apply { maxSearchSwipes = 40 }
                .scrollTextIntoView(text)
        }
        if (device.findObject(androidx.test.uiautomator.UiSelector().textContains(text)).exists()) return true
        return findScrolling(By.textContains(text), 8000) != null
    }

    /** Найти элемент, прокручивая экран вниз: длинные экраны не помещаются целиком. */
    /** Сначала подождать на экране (без прокрутки, которая сбивает подгрузку), потом искать прокруткой. */
    private fun findHere(selector: androidx.test.uiautomator.BySelector): androidx.test.uiautomator.UiObject2? =
        device.wait(Until.findObject(selector), 15000) ?: findScrolling(selector, 15000)

    private fun findScrolling(selector: androidx.test.uiautomator.BySelector, timeoutMs: Long = 20000): androidx.test.uiautomator.UiObject2? {
        val until = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < until) {
            device.wait(Until.findObject(selector), 800)?.let { return it }
            val w = device.displayWidth
            val h = device.displayHeight
            // Медленный жест у правого края карточек: без инерции и мимо полей ввода.
            device.swipe((w * 0.7).toInt(), (h * 0.8).toInt(), (w * 0.7).toInt(), (h * 0.3).toInt(), 60)
        }
        screenshot("not_found_" + selector.toString().filter { it.isLetterOrDigit() }.take(24))
        // Что видит UiAutomator (тексты в дереве окна) — понять, почему не нашёл видимое.
        runCatching {
            val out = java.io.ByteArrayOutputStream()
            device.dumpWindowHierarchy(out)
            Regex("""text="([^"]+)"""").findAll(out.toString()).map { it.groupValues[1] }.toList().let { println("TREEDIAG ${it.size}: ${it.take(60)}") }
        }
        return null
    }

    /** Надёжный клик по элементу Compose: пережидает StaleObjectException при анимации всплывающей панели. */
    private fun clickStable(selector: androidx.test.uiautomator.BySelector, timeoutMs: Long = 5000) {
        var lastErr: Throwable? = null
        repeat(3) {
            val obj = device.wait(Until.findObject(selector), timeoutMs)
            assertNotNull("не найден элемент $selector", obj)
            try {
                obj!!.click()
                return
            } catch (e: androidx.test.uiautomator.StaleObjectException) {
                lastErr = e
                SystemClock.sleep(250)
            }
        }
        throw lastErr ?: AssertionError("не удалось нажать $selector")
    }

    /** Штрих пером: вниз, несколько точек, вверх — как настоящий стилус. */
    private fun penStroke(points: List<Pair<Float, Float>>) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val src = InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN
        val down = SystemClock.uptimeMillis()
        points.forEachIndexed { i, (x, y) ->
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                points.lastIndex -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 0.6f; size = 1f })
            val ev = MotionEvent.obtain(down, down + i * 12L, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, src, 0)
            instr.uiAutomation.injectInputEvent(ev, true)
            ev.recycle()
        }
    }

    /** Тетрадь в приложении: пишем пером, спрашиваем наставника — отметка на листе; потом фото и PDF становятся тетрадями. */
    @Test
    fun notebookWriteAskAndImport() {
        val nbs = ctx.app.notebooks
        val (meta, _) = nbs.store.create("Тест тетради", app.nastavnik.ink.Paper.GRID)
        val scenario = ActivityScenario.launch<MainActivity>(
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
                .putExtra(MainActivity.EXTRA_NOTEBOOK, meta.id),
        )
        val sheet = device.wait(Until.findObject(By.desc("Лист тетради")), 10000)
        if (sheet == null) screenshot("notebook_missing")
        assertNotNull("лист тетради не открылся", sheet)
        SystemClock.sleep(1500)
        dismissSystemAnr()
        val b = sheet!!.visibleBounds
        // Пишем «пером» три строки: что-то вроде уравнения и решения.
        for (row in 0 until 3) {
            val y = b.top + b.height() * (0.18f + row * 0.09f)
            val x0 = b.left + b.width() * 0.12f
            penStroke((0..24).map { k -> (x0 + k * b.width() * 0.018f) to (y + (if (k % 2 == 0) -8f else 8f)) })
            penStroke(listOf(x0 + b.width() * 0.5f to y - 20f, x0 + b.width() * 0.5f to y + 20f))
        }
        SystemClock.sleep(2500)
        val saved = nbs.store.loadPages(nbs.store.meta(meta.id)!!).first()
        assertTrue("штрихи не сохранились (${saved.strokes.size})", saved.strokes.size >= 6)
        screenshot("notebook_written")

        // Наставник: открываем панель чата, просим подсказку — отметка на листе и ответ в чате.
        if (device.wait(Until.findObject(By.desc("Подсказка")), 2000) == null) {
            device.wait(Until.findObject(By.desc("Открыть чат")), 6000)!!.click()
        }
        device.wait(Until.findObject(By.desc("Подсказка")), 8000)!!.click()
        val until = SystemClock.uptimeMillis() + 40000
        while (app.nastavnik.ink.InkView.shownMarks.isEmpty() && SystemClock.uptimeMillis() < until) SystemClock.sleep(300)
        SystemClock.sleep(1500)
        screenshot("notebook_answer")
        assertEquals("нет отметки на листе", 1, app.nastavnik.ink.InkView.shownMarks.size)
        assertNotNull("нет кнопки «Очистить чат»", device.wait(Until.findObject(By.desc("Очистить чат")), 5000))
        assertNotNull("нет быстрой кнопки «Где ошибка?»", device.wait(Until.findObject(By.text("Где ошибка?")), 5000))
        val req = bodies.last { it.contains("\"stream\":true") }
        assertTrue("вопрос ушёл без снимка страницы", req.contains("\"type\":\"image\""))
        SystemClock.sleep(600)
        screenshot("notebook_ask")
        scenario.close()

        // Фото тетради с бумаги → новая тетрадь.
        val photo = File(ctx.cacheDir, "paper.jpg")
        val bmp = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).apply {
            val c = android.graphics.Canvas(this)
            c.drawColor(android.graphics.Color.rgb(246, 244, 238))
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(30, 50, 140); textSize = 64f }
            c.drawText("x² − 5x + 6 = 0", 120f, 300f, p)
            c.drawText("D = 25 − 24 = 1", 120f, 420f, p)
        }
        photo.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val fromPhoto = runBlocking { nbs.importImages(listOf(android.net.Uri.fromFile(photo))) }
        assertNotNull("фото не стало тетрадью", fromPhoto)
        assertEquals(1, fromPhoto!!.pages.size)

        // PDF из двух страниц → тетрадь из двух страниц.
        val pdfFile = File(ctx.cacheDir, "lecture.pdf")
        android.graphics.pdf.PdfDocument().apply {
            repeat(2) { i ->
                val pg = startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, i + 1).create())
                pg.canvas.drawText("Лекция, страница ${i + 1}", 60f, 80f, android.graphics.Paint().apply { textSize = 24f })
                finishPage(pg)
            }
            pdfFile.outputStream().use { writeTo(it) }
            close()
        }
        val fromPdf = runBlocking { nbs.importPdf(android.net.Uri.fromFile(pdfFile)) }
        assertNotNull("PDF не стал тетрадью", fromPdf)
        assertEquals(2, fromPdf!!.pages.size)

        val photoScenario = ActivityScenario.launch<MainActivity>(
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
                .putExtra(MainActivity.EXTRA_NOTEBOOK, fromPhoto.id),
        )
        SystemClock.sleep(3000)
        screenshot("notebook_photo")
        photoScenario.close()

        val list = ActivityScenario.launch<MainActivity>(
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOKS),
        )
        SystemClock.sleep(2500)
        screenshot("screen_notebooks")
        list.close()
    }

    /** Тренировка (парсинг варианта и теста через Trainer) и экран «Экзамены» с обратным отсчётом на главной. */
    @Test
    fun trainingVariantQuizAndExams() {
        val study = ctx.app.study
        study.saveExams(emptyList())
        val launch = { screen: String ->
            ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, screen))
        }
        // Вариант и мини-тест через Trainer (MockWebServer): JSON из ```json разбирается без сбоев.
        val variantRes = runBlocking { ctx.app.trainer.variant(app.nastavnik.study.Material("Пределы"), count = 3) }
        assertTrue("вариант не составился: $variantRes", variantRes is app.nastavnik.study.TrainResult.Ok)
        assertEquals(3, (variantRes as app.nastavnik.study.TrainResult.Ok).value.size)
        assertTrue(bodies.last().contains("Тема: Пределы"))

        val quizRes = runBlocking { ctx.app.trainer.quiz(app.nastavnik.study.Material("Пределы"), count = 2) }
        assertTrue("мини-тест не составился: $quizRes", quizRes is app.nastavnik.study.TrainResult.Ok)
        val questions = (quizRes as app.nastavnik.study.TrainResult.Ok).value
        assertEquals(2, questions.size)
        val before = runBlocking { ctx.app.db.cards().observeCount().first() }
        runBlocking { ctx.app.trainer.cardsFromMistakes(listOf(questions.first()), "Пределы") }
        assertEquals(before + 1, runBlocking { ctx.app.db.cards().observeCount().first() })

        // Экзамены: список с обратным отсчётом и плашка на главном (на телефоне плитка экзамена в раскладке по умолчанию).
        val day = 24 * 3600 * 1000L
        study.saveExams(listOf(app.nastavnik.study.Exam("Математический анализ", System.currentTimeMillis() + 12 * day)))
        try {
            var sc = launch(MainActivity.SCREEN_EXAMS)
            assertNotNull("экзамен не отобразился", findScrolling(By.text("Математический анализ"), 10000))
            assertNotNull("нет кнопки удаления экзамена", device.wait(Until.findObject(By.desc("Удалить экзамен")), 5000))
            SystemClock.sleep(1000)
            screenshot("training_exams")
            sc.close()
            ctx.app.settings.setHomeLayout(true, "exam:L")
            sc = launch(MainActivity.SCREEN_HOME)
            // Плитка экзамена на главной: крупно — сколько дней, подпись — предмет.
            assertNotNull("нет обратного отсчёта на главном", device.wait(Until.findObject(By.text("Математический анализ")), 15000))
            assertNotNull("нет числа дней до экзамена", device.findObject(By.textEndsWith("дней")) ?: device.findObject(By.textEndsWith("дня")))
            SystemClock.sleep(800)
            screenshot("home_exam")
            sc.close()
        } finally {
            ctx.app.settings.setHomeLayout(true, "")
            ctx.app.settings.setDeviceRole("auto")
            study.saveExams(emptyList())
        }
    }

    /** Конспекты: экспорт в три формата и полнотекстовый поиск находят чистовик. */
    @Test
    fun searchExportAndCheatSheet() {
        val raw = ctx.assets.open("sample_note.json").bufferedReader().use { it.readText() }
        val note = app.nastavnik.notes.CleanNoteParser.parse(raw)
        val json = app.nastavnik.notes.CleanNoteParser.toJson(note)
        val id = runBlocking {
            ctx.app.db.cleanNotes().insert(
                app.nastavnik.data.CleanNoteEntity(
                    conversationId = null, subject = note.subject, title = "Исследование функции", json = json,
                    pdfPath = null, pngPaths = null, publicPath = null, createdAt = System.currentTimeMillis(),
                ),
            )
        }
        try {
            // Экспорт: Markdown с формулами, LaTeX с окружениями, Word — zip.
            val entity = runBlocking { ctx.app.db.cleanNotes().get(id)!! }
            val md = runBlocking { app.nastavnik.ui.exportNote(ctx, entity, app.nastavnik.ui.ExportFormat.MARKDOWN) }
            assertTrue(md.readText().contains("# Исследование функции"))
            val tex = runBlocking { app.nastavnik.ui.exportNote(ctx, entity, app.nastavnik.ui.ExportFormat.LATEX) }
            assertTrue(tex.readText().contains("\\begin{document}"))
            val docx = runBlocking { app.nastavnik.ui.exportNote(ctx, entity, app.nastavnik.ui.ExportFormat.WORD) }
            assertEquals('P'.code.toByte(), docx.readBytes()[0])

            // Поиск по слову из конспекта.
            val sc = ActivityScenario.launch<MainActivity>(
                Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_SEARCH),
            )
            device.wait(Until.findObject(By.clazz("android.widget.EditText")), 8000)!!.text = "экстремум"
            assertNotNull("поиск не нашёл чистовик", device.wait(Until.findObject(By.textStartsWith("ЧИСТОВИКИ")), 8000))
            SystemClock.sleep(800)
            screenshot("search_results")
            sc.close()
        } finally {
            runBlocking { ctx.app.db.cleanNotes().delete(id) }
        }
    }

    /** Удобство: расходы считаются, лимит останавливает запросы, копия сохраняется, тёмная тема, виджет. */
    @Test
    fun usageBackupDarkThemeAndWidget() {
        val na = ctx.app
        // Расходы: каждый запрос к нейросети попадает в журнал; дневной лимит останавливает следующие.
        na.settings.setUsageJson("[]")
        val req = app.nastavnik.ai.ChatRequest("claude-sonnet-5-5", "s", listOf(app.nastavnik.ai.ChatTurn(app.nastavnik.ai.Role.USER, "Составь мини-тест")), maxTokens = 100)
        runBlocking { na.ai().complete("sk-ant-test", req) }
        assertEquals(1, na.usage.today().requests)
        na.settings.setDailyLimitUsd(0.000001f)
        val blocked = runCatching { runBlocking { na.ai().complete("sk-ant-test", req) } }.exceptionOrNull()
        assertEquals(app.nastavnik.ai.AiException.Kind.BUDGET, (blocked as? app.nastavnik.ai.AiException)?.kind)
        na.settings.setDailyLimitUsd(0f)

        // Резервная копия: архив с базой и тетрадями, без ключей.
        val zip = File(ctx.cacheDir, "backup.zip")
        val count = runBlocking { zip.outputStream().use { app.nastavnik.data.Backup.write(na, it) } }
        assertTrue("в копии мало файлов: $count", count >= 1)
        assertTrue(zip.inputStream().use { app.nastavnik.data.Backup.looksValid(it) })
        val names = java.util.zip.ZipFile(zip).use { z -> z.entries().toList().map { it.name } }
        assertTrue(names.any { it.startsWith("db/") })
        assertTrue(names.none { it.contains("secure") })

        // Тёмная тема: главный экран и настройки.
        na.settings.setThemeMode("DARK")
        try {
            var sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_HOME))
            SystemClock.sleep(2000)
            screenshot("home_dark")
            sc.close()
            sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_SETTINGS))
            assertNotNull("нет экрана настроек", device.wait(Until.findObject(By.text("Нейросеть и ключ API")), 8000))
            screenshot("settings_usage_dark")
            val dataRow = findScrolling(By.text("Синхронизация и резервная копия"), 15000)
            assertNotNull("нет пункта «Синхронизация и резервная копия»", dataRow)
            if (dataRow!!.visibleBounds.bottom > device.displayHeight * 82 / 100) {
                val w = device.displayWidth; val h = device.displayHeight
                device.swipe((w * 0.5).toInt(), (h * 0.7).toInt(), (w * 0.5).toInt(), (h * 0.35).toInt(), 40)
                SystemClock.sleep(400)
            }
            device.wait(Until.findObject(By.text("Синхронизация и резервная копия")), 5000)!!.click()
            SystemClock.sleep(600)
            assertNotNull("нет раздела резервной копии", findScrolling(By.text("Все записи в одном файле"), 25000))
            // Закрываем и заново открываем Settings, чтобы точно вернуться в начало SettingsRootHub (без зависимости от прокрутки).
            sc.close()
            sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_SETTINGS))
            assertNotNull("нет экрана настроек", device.wait(Until.findObject(By.text("Нейросеть и ключ API")), 8000))
            val aboutRow = findScrolling(By.text("Система и обновления"), 15000)
            assertNotNull("нет пункта «Система и обновления»", aboutRow)
            if (aboutRow!!.visibleBounds.bottom > device.displayHeight * 82 / 100) {
                val w = device.displayWidth; val h = device.displayHeight
                device.swipe((w * 0.5).toInt(), (h * 0.7).toInt(), (w * 0.5).toInt(), (h * 0.35).toInt(), 40)
                SystemClock.sleep(400)
            }
            clickStable(By.text("Система и обновления"), 5000)
            SystemClock.sleep(600)
            assertNotNull("нет раздела обновлений", findScrolling(By.textContains("Новые сборки выходят на GitHub"), 15000))
            SystemClock.sleep(800)
            screenshot("settings_backup_dark")
            sc.close()

            // Тетрадь в тёмной теме: тёмный стол и бумага, светлые чернила; пишем букву с разворотом пера.
            val (nb, _) = ctx.app.notebooks.store.create("Тёмная тетрадь", app.nastavnik.ink.Paper.LINED)
            sc = ActivityScenario.launch<MainActivity>(
                Intent(ctx, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
                    .putExtra(MainActivity.EXTRA_NOTEBOOK, nb.id),
            )
            val sheet = device.wait(Until.findObject(By.desc("Лист тетради")), 10000)!!.visibleBounds
            for (row in 0 until 3) {
                val x0 = sheet.left + sheet.width() * 0.12f
                val y0 = sheet.top + sheet.height() * (0.2f + row * 0.1f)
                // «и»: вниз, вверх по той же линии, вниз по диагонали, вверх и вниз.
                penStroke((0..10).map { k -> x0 to y0 + k * 6f } + (10 downTo 0).map { k -> (x0 + 1f) to y0 + k * 6f } +
                    (0..10).map { k -> (x0 + k * 4f) to y0 + k * 6f } + (10 downTo 0).map { k -> (x0 + 40f) to y0 + k * 6f } +
                    (0..10).map { k -> (x0 + 40f) to y0 + k * 6f })
            }
            SystemClock.sleep(1500)
            screenshot("notebook_dark")
            sc.close()
        } finally {
            na.settings.setThemeMode("LIGHT")
        }

        // Виджет: разметка собирается и заполняется без ошибок.
        val views = android.widget.RemoteViews(ctx.packageName, R.layout.widget_study)
        val host = android.widget.FrameLayout(ctx)
        val v = views.apply(ctx, host)
        assertNotNull(v.findViewById<android.widget.TextView>(R.id.widget_due))
    }

    /** Одно событие пера (или пальца) с заданными временами. */
    private fun touch(action: Int, x: Float, y: Float, down: Long, at: Long, finger: Boolean = false) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = if (finger) MotionEvent.TOOL_TYPE_FINGER else MotionEvent.TOOL_TYPE_STYLUS })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 0.6f; size = 1f })
        val src = if (finger) InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_STYLUS or InputDevice.SOURCE_TOUCHSCREEN
        val ev = MotionEvent.obtain(down, at, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, src, 0)
        instr.uiAutomation.injectInputEvent(ev, true)
        ev.recycle()
    }

    /** Касание двумя пальцами (без движения) — «Отменить». */
    private fun twoFingerTap(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        fun ev(action: Int, n: Int): MotionEvent {
            val props = Array(n) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(n) { i -> MotionEvent.PointerCoords().apply { this.x = x + i * 120f; this.y = y; pressure = 1f; size = 1f } }
            return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, n, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        }
        listOf(
            ev(MotionEvent.ACTION_DOWN, 1),
            ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2),
            ev(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2),
            ev(MotionEvent.ACTION_UP, 1),
        ).forEach { instr.uiAutomation.injectInputEvent(it, true); it.recycle(); SystemClock.sleep(20) }
    }

    /** Редактор: все инструменты и жесты пером, как у человека. */
    /** Кнопка «Наставник» всегда доступна и открывает панель по нажатию. */
    @Test
    fun notebookMentorButton() {
        val nbs = ctx.app.notebooks
        val (meta, _) = nbs.store.create("Кнопка", app.nastavnik.ink.Paper.GRID)
        ctx.app.settings.setEditorTipsShown()
        val sc = ActivityScenario.launch<MainActivity>(
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
                .putExtra(MainActivity.EXTRA_NOTEBOOK, meta.id),
        )
        try {
            val showBtn = device.wait(Until.findObject(By.desc("Открыть чат")), 6000)
            if (showBtn != null) {
                showBtn.click()
                assertNotNull("панель не открылась", device.wait(Until.findObject(By.desc("Скрыть чат")), 5000))
                device.findObject(By.desc("Скрыть чат"))?.click()
                assertNotNull("кнопка пропала", device.wait(Until.findObject(By.desc("Открыть чат")), 5000))
            } else {
                val hideBtn = device.wait(Until.findObject(By.desc("Скрыть чат")), 6000)
                assertNotNull("нет кнопки чата наставника", hideBtn)
                hideBtn!!.click()
                assertNotNull("панель не закрылась", device.wait(Until.findObject(By.desc("Открыть чат")), 5000))
                device.findObject(By.desc("Открыть чат"))?.click()
                assertNotNull("панель не открылась", device.wait(Until.findObject(By.desc("Скрыть чат")), 5000))
            }
        } finally {
            sc.close()
            nbs.store.delete(meta.id)
        }
    }

    @Test
    fun editorToolsAndGestures() {
        val nbs = ctx.app.notebooks
        val (meta, _) = nbs.store.create("Редактор", app.nastavnik.ink.Paper.GRID)
        // Подсказки по жестам показываются при первом открытии.
        ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit().remove("editor_tips_shown").commit()
        val sc = ActivityScenario.launch<MainActivity>(
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
                .putExtra(MainActivity.EXTRA_NOTEBOOK, meta.id),
        )
        assertNotNull("нет подсказок по жестам", device.wait(Until.findObject(By.text("Как устроен лист")), 10000))
        SystemClock.sleep(600)
        screenshot("editor_tips")
        device.findObject(By.text("Понятно"))!!.click()
        val sheet = device.wait(Until.findObject(By.desc("Лист тетради")), 10000)!!.visibleBounds
        SystemClock.sleep(800)
        fun page() = run { SystemClock.sleep(1600); nbs.store.loadPages(nbs.store.meta(meta.id)!!).first() }
        val x0 = sheet.left + sheet.width() * 0.15f
        val y0 = sheet.top + sheet.height() * 0.2f

        // 1. Ручка.
        penStroke((0..30).map { k -> (x0 + k * 10f) to (y0 + (k % 5) * 3f) })
        assertEquals(1, page().strokes.size)

        // 2. Задержал перо на месте — ластик, пока держишь; стёр линию; отпустил — снова ручка.
        var down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, x0 + 150f, y0 + 6f, down, down)
        SystemClock.sleep(1300)
        assertTrue("временный ластик не включился", app.nastavnik.ink.InkView.debugTempEraser)
        screenshot("editor_hold_eraser")
        for (k in 0..10) touch(MotionEvent.ACTION_MOVE, x0 + 100f + k * 10f, y0 + 6f, down, SystemClock.uptimeMillis())
        touch(MotionEvent.ACTION_UP, x0 + 200f, y0 + 6f, down, SystemClock.uptimeMillis())
        assertEquals("перо-ластик не стёр линию", 0, page().strokes.size)

        // 3. Нарисовал прямоугольник и задержал перо — он стал ровным.
        down = SystemClock.uptimeMillis()
        val rect = listOf(0f to 0f, 300f to 4f, 302f to 200f, 2f to 198f, 3f to 3f)
        var t = down
        touch(MotionEvent.ACTION_DOWN, x0, y0 + 80f, down, t)
        for (i in 0 until rect.size - 1) {
            val (ax, ay) = rect[i]; val (bx, by) = rect[i + 1]
            for (k in 1..20) {
                t += 8
                touch(MotionEvent.ACTION_MOVE, x0 + ax + (bx - ax) * k / 20f, y0 + 80f + ay + (by - ay) * k / 20f, down, t)
            }
        }
        SystemClock.sleep(900)
        SystemClock.sleep(400)
        screenshot("editor_snap")
        touch(MotionEvent.ACTION_UP, x0 + 3f, y0 + 83f, down, SystemClock.uptimeMillis())
        val snapped = page().strokes
        assertEquals(1, snapped.size)
        assertEquals("фигура не выровнялась", app.nastavnik.ink.Tool.SHAPE, snapped.single().tool)

        // 4. Лассо: обвёл прямоугольник — выделен; перетащил; удалил из меню.
        device.findObject(By.desc("Лассо"))!!.click()
        SystemClock.sleep(400)
        penStroke(listOf(x0 - 30f to y0 + 50f, x0 + 340f to y0 + 50f, x0 + 340f to y0 + 310f, x0 - 30f to y0 + 310f, x0 - 30f to y0 + 50f).let { pts ->
            pts.zipWithNext().flatMap { (a, b) -> (0..12).map { k -> (a.first + (b.first - a.first) * k / 12f) to (a.second + (b.second - a.second) * k / 12f) } }
        })
        SystemClock.sleep(500)
        assertEquals("лассо ничего не выделило", 1, app.nastavnik.ink.InkView.debugSelectionCount)
        assertNotNull("нет меню выделения", device.wait(Until.findObject(By.desc("Удалить")), 3000))
        screenshot("editor_lasso")
        val before = page().strokes.single().x(0)
        penStroke((0..15).map { k -> (x0 + 150f + k * 8f) to (y0 + 180f) })
        val after = page().strokes.single().x(0)
        assertTrue("выделение не сдвинулось: $before -> $after", after > before + 30f)
        device.findObject(By.desc("Удалить"))!!.click()
        assertEquals("не удалилось", 0, page().strokes.size)

        // 5. Фигуры: овал.
        device.findObject(By.desc("Фигуры"))!!.click()
        SystemClock.sleep(300)
        // Ещё одно нажатие активного инструмента открывает его настройки.
        device.findObject(By.desc("Фигуры"))!!.click()
        val oval = device.wait(Until.findObject(By.desc("Овал")), 6000)
        screenshot("editor_popover")
        oval!!.click()
        SystemClock.sleep(400)
        penStroke((0..20).map { k -> (x0 + k * 12f) to (y0 + 120f + k * 8f) })
        assertEquals(app.nastavnik.ink.Tool.SHAPE, page().strokes.single().tool)
        screenshot("editor_shapes")

        // 6. Инструмента ввода текста на листе нет. Объёмная фигура отменяется одним действием.
        assertFalse(device.hasObject(By.desc("Текст")))
        clickStable(By.desc("Фигуры"), 5000)
        SystemClock.sleep(250)
        clickStable(By.text("3D"), 5000)
        SystemClock.sleep(250)
        clickStable(By.desc("Куб"), 5000)
        SystemClock.sleep(400)
        penStroke((0..20).map { k -> (x0 + k * 11f) to (y0 + 300f + k * 10f) })
        assertTrue(page().strokes.size > 3)
        assertFalse(device.hasObject(By.text("Слежу за строкой")))
        clickStable(By.desc("Отменить"), 5000)
        assertEquals(1, page().strokes.size)
        assertTrue(page().texts.isEmpty())

        // 7. Частичный ластик режет линию на две.
        clickStable(By.desc("Ручка"), 5000)
        penStroke((0..40).map { k -> (x0 + k * 10f) to (y0 + 560f) })
        clickStable(By.desc("Ластик"), 5000)
        SystemClock.sleep(600)
        clickStable(By.desc("Ластик"), 5000)
        SystemClock.sleep(250)
        clickStable(By.text("Часть линии"), 5000)
        SystemClock.sleep(600)
        penStroke((0..10).map { k -> (x0 + 200f) to (y0 + 520f + k * 8f) })
        assertEquals("частичный ластик не разрезал линию", 3, page().strokes.size)

        // 8. Два пальца — «Отменить»: разрезанная линия снова целая.
        twoFingerTap(sheet.centerX() - 60f, sheet.centerY().toFloat())
        assertEquals("касание двумя пальцами не отменило", 2, page().strokes.size)

        // 9. Обзор страниц.
        device.findObject(By.desc("Все страницы"))!!.click()
        assertNotNull(device.wait(Until.findObject(By.text("Страницы")), 5000))
        SystemClock.sleep(1200)
        screenshot("pages_overview")
        device.findObject(By.text("Копия"))!!.click()
        SystemClock.sleep(1500)
        assertEquals("страница не скопировалась", 2, nbs.store.meta(meta.id)!!.pages.size)
        device.pressBack()
        SystemClock.sleep(500)
        screenshot("editor_toolbar")
        sc.close()
    }

    /** Оформление: темы применяются сразу, а лист тетради в любой теме белый. */
    @Test
    fun themesApplyAndSheetStaysWhite() {
        val st = ctx.app.settings
        try {
            var sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_APPEARANCE))
            assertNotNull("нет экрана оформления", findScrolling(By.desc("Тема Океан"), 30000))
            SystemClock.sleep(800)
            screenshot("appearance_light")
            device.findObject(By.desc("Тема Океан"))!!.click()
            SystemClock.sleep(900)
            assertEquals("ocean", st.load().lightTheme)
            screenshot("appearance_ocean")
            // Тёмная тема из галереи сразу включает тёмный режим.
            findScrolling(By.desc("Тема Полночь"), 20000)!!.click()
            SystemClock.sleep(900)
            assertEquals("DARK", st.load().themeMode)
            assertEquals("midnight", st.load().darkTheme)
            screenshot("appearance_midnight")
            sc.close()

            sc = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_HOME))
            SystemClock.sleep(1500)
            screenshot("home_midnight")
            sc.close()

            // Тетрадь в тёмной теме: стол тёмный, лист — белый.
            val (nb, _) = ctx.app.notebooks.store.create("Белый лист", app.nastavnik.ink.Paper.BLANK)
            sc = ActivityScenario.launch<MainActivity>(
                Intent(ctx, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_SCREEN, MainActivity.SCREEN_NOTEBOOK)
                    .putExtra(MainActivity.EXTRA_NOTEBOOK, nb.id),
            )
            val sheet = device.wait(Until.findObject(By.desc("Лист тетради")), 10000)!!.visibleBounds
            SystemClock.sleep(1500)
            screenshot("notebook_midnight")
            val f = File(ctx.cacheDir, "sheet.png")
            assertTrue(device.takeScreenshot(f))
            val bmp = BitmapFactory.decodeFile(f.absolutePath)
            val px = bmp.getPixel(sheet.left + sheet.width() / 3, sheet.top + sheet.height() / 3)
            val r = android.graphics.Color.red(px); val g = android.graphics.Color.green(px); val b = android.graphics.Color.blue(px)
            assertTrue("лист не белый в тёмной теме: $r,$g,$b", r > 235 && g > 235 && b > 235)
            val desk = bmp.getPixel(sheet.left + 4, sheet.top + 4)
            assertTrue("стол не тёмный", android.graphics.Color.red(desk) < 90)
            sc.close()
        } finally {
            st.setThemeMode("LIGHT"); st.setLightTheme("paper"); st.setDarkTheme("graphite"); st.setAccent(0)
        }
    }

    private companion object {
        const val VARIANT_JSON = "[{\"task\":\"Найдите \$\\\\lim_{x\\\\to 0} \\\\frac{\\\\sin 3x}{x}\$\",\"answer\":\"3\",\"level\":1}," +
            "{\"task\":\"Найдите предел последовательности (n+1)/n\",\"answer\":\"1\",\"level\":2}," +
            "{\"task\":\"Существует ли предел sin(1/x) при x→0? Обоснуйте.\",\"answer\":\"нет\",\"level\":3}]"
        const val QUIZ_JSON = "[{\"q\":\"Что такое предел функции?\",\"options\":[\"Ничего\",\"Число, к которому стремятся значения\",\"Максимум\",\"Производная\"],\"correct\":1,\"why\":\"По определению Коши.\"}," +
            "{\"q\":\"Что можно умножать на вектор слева?\",\"options\":[\"Матрица\",\"Ничто\",\"Только число\",\"Только вектор\"],\"correct\":0,\"why\":\"Матрица подходящего размера.\"}]"
    }
}
