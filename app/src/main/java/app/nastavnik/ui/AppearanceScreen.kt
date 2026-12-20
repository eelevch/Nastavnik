package app.nastavnik.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.data.AppSettings
import app.nastavnik.data.SettingsRepo
import app.nastavnik.theme.MascotColor
import app.nastavnik.theme.MentorVisionStyle
import app.nastavnik.theme.TabBarPosition
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Вход в «Оформление» из настроек: мини-палитра текущей темы и стрелка. */
@Composable
fun AppearanceEntry(onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass()
            .clickable(onClick = onOpen)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
            listOf(Brand.BlobCool, Brand.BlobWarm, Brand.Accent).forEach {
                Box(Modifier.size(30.dp).clip(CircleShape).background(it).border(2.dp, Brand.Glass, CircleShape))
            }
        }
        Column(Modifier.weight(1f)) {
            Text("Оформление", style = MaterialTheme.typography.titleMedium)
            Text("${Brand.current.name} · темы, акцент, фон, размер текста", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(18.dp))
    }
}

/**
 * Оформление: светлая и тёмная тема из галереи, режим, свой акцент, фон и размер текста.
 * Всё применяется сразу и плавно; лист тетради всегда белый.
 */
@Composable
fun AppearanceScreen(onBack: () -> Unit, initialMascotDemoMode: String? = null) {
    val repo = LocalContext.current.app.settings
    val s by remember { repo.flow() }.collectAsStateWithLifecycle(initialValue = repo.load())
    fun refresh() {}
    val context = LocalContext.current
    val tablet = remember(s.deviceRole) { context.app.isTablet() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Своя картинка фона: выбрал — сохраняем уменьшенную копию и включаем «Картинка».
    val pickBackdrop = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) scope.launch {
            if (CustomImages.save(context, uri, CustomImages.backdropFile(context), 2400)) { repo.setBackdrop(Backdrop.IMAGE.name); refresh() }
        }
    }
    fun chooseImage() = runCatching {
        pickBackdrop.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val mode = runCatching { ThemeMode.valueOf(s.themeMode) }.getOrDefault(ThemeMode.LIGHT)

    ScreenScaffold(title = "Оформление", onBack = onBack) {
        SheetPreview()

        MascotStyleCard(
            s = s,
            repo = repo,
            onChanged = { refresh() },
            initialDemoModeName = initialMascotDemoMode,
        )

        SectionCard("Иконка приложения") {
            var selectedIcon by remember { mutableStateOf(AppIconManager.current(context)) }
            var iconNotice by remember { mutableStateOf<String?>(null) }
            FieldLabel(
                "Значок на рабочем столе",
                "Выбери стиль логотипа (Перо, Перо и книга или Акцент) и цвет: фирменный синий или белый.",
            )
            AppIconPickerGrid(
                selected = selectedIcon,
                onSelect = { next ->
                    selectedIcon = next
                    val ok = AppIconManager.apply(context, next)
                    iconNotice = if (ok) {
                        "Установлена иконка «${next.fullTitle}». Лаунчер обновит её за пару секунд."
                    } else {
                        "Не удалось сменить иконку на этом устройстве."
                    }
                },
            )
            iconNotice?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Brand.Accent)
            }
        }

        SectionCard("Режим") {
            Segmented(ThemeMode.entries.map { it to it.label }, mode) { repo.setThemeMode(it.name); refresh() }
            Text(
                when (mode) {
                    ThemeMode.SYSTEM -> "Днём — светлая тема, ночью (когда в системе тёмная) — тёмная. Обе выбираются ниже."
                    ThemeMode.LIGHT -> "Всегда светлая тема."
                    ThemeMode.DARK -> "Всегда тёмная тема — бережнее к глазам вечером. Лист тетради при этом белый."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionLabel("Светлые темы")
        ThemeRow(Palettes.light, selected = s.lightTheme) { p ->
            repo.setLightTheme(p.id)
            if (mode == ThemeMode.DARK) repo.setThemeMode(ThemeMode.LIGHT.name)
            refresh()
        }
        SectionLabel("Тёмные темы")
        ThemeRow(Palettes.dark, selected = s.darkTheme) { p ->
            repo.setDarkTheme(p.id)
            if (mode == ThemeMode.LIGHT) repo.setThemeMode(ThemeMode.DARK.name)
            refresh()
        }

        SectionCard("Акцент") {
            FieldLabel("Цвет кнопок и выбранного", "Свой цвет поверх любой темы — или как задумано в теме.")
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChipButton("Как в теме", selected = s.accent == 0) { repo.setAccent(0); refresh() }
                Palettes.accents.forEach { c ->
                    AccentDot(Color(c), s.accent == c) { repo.setAccent(c); refresh() }
                }
            }
        }

        SectionCard("Фон") {
            Segmented(Backdrop.entries.map { it to it.label }, runCatching { Backdrop.valueOf(s.backdrop) }.getOrDefault(Backdrop.PLAIN)) {
                // «Картинка» без выбранной картинки — сразу выбор из галереи.
                if (it == Backdrop.IMAGE && !CustomImages.backdropFile(context).exists()) chooseImage()
                else { repo.setBackdrop(it.name); refresh() }
            }
            if (s.backdrop == Backdrop.IMAGE.name) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton("Сменить картинку", icon = R.drawable.ic_image) { chooseImage() }
                SoftButton("Убрать") {
                    CustomImages.remove(CustomImages.backdropFile(context))
                    repo.setBackdrop(Backdrop.PLAIN.name); refresh()
                }
            }
            Text(
                "«Картинка» — своё фото на фоне всех экранов (чуть приглушено, чтобы текст читался). «Ровный» — спокойный цвет темы.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionCard("Текст") {
            Segmented(listOf(0.92f to "Мельче", 1f to "Обычный", 1.12f to "Крупнее"), nearest(s.textScale)) {
                repo.setTextScale(it); refresh()
            }
        }

        TabBarSettingsCard(
            tablet = tablet,
            s = s,
            repo = repo,
            onChanged = { refresh() },
        )
    }
}

/** Настройка капсульной панели вкладок для планшета и телефона. */
@Composable
fun TabBarSettingsCard(
    tablet: Boolean,
    s: AppSettings,
    repo: SettingsRepo,
    onChanged: () -> Unit = {},
) {
    SectionCard("Панель вкладок (вылазка с края)") {
        val current = if (tablet) TabBarPosition.forTablet(s.tabletTabBar) else TabBarPosition.forPhone(s.phoneTabBar)
        if (tablet) {
            FieldLabel(
                "Стиль и сторона на планшете",
                "Капсула снизу или вылазка по краям на любой высоте: зажми и проведи или дважды нажми на край (убирается так же двумя нажатиями).",
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Segmented(
                    listOf(
                        TabBarPosition.BOTTOM_CAPSULE to "Капсула снизу",
                        TabBarPosition.BOTTOM to "Обычная",
                    ),
                    current,
                ) {
                    repo.setTabletTabBar(it)
                    onChanged()
                }
                Segmented(
                    listOf(
                        TabBarPosition.LEFT to "Слева",
                        TabBarPosition.RIGHT to "Справа",
                        TabBarPosition.BOTH to "С двух сторон",
                    ),
                    current,
                ) {
                    repo.setTabletTabBar(it)
                    onChanged()
                }
            }
        } else {
            FieldLabel(
                "Стиль и сторона на телефоне",
                "Зажми край на любой высоте (отпускание скроет) или дважды нажми на край, чтобы закрепить вылазку (убирается тоже двумя нажатиями).",
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Segmented(
                    listOf(
                        TabBarPosition.BOTTOM to "Обычная",
                        TabBarPosition.BOTTOM_CAPSULE to "Капсула снизу",
                    ),
                    current,
                ) {
                    repo.setPhoneTabBar(it)
                    onChanged()
                }
                Segmented(
                    listOf(
                        TabBarPosition.LEFT to "Слева",
                        TabBarPosition.RIGHT to "Справа",
                        TabBarPosition.BOTH to "С двух сторон",
                    ),
                    current,
                ) {
                    repo.setPhoneTabBar(it)
                    onChanged()
                }
            }
        }
        if (current.isSide()) {
            FieldLabel(
                "Подписи рядом со значками",
                "Можно оставить названия вкладок или включить компактную вылазку только со значками.",
            )
            Segmented(
                listOf(
                    true to "С текстом",
                    false to "Только значки",
                ),
                s.sideCapsuleShowLabels,
            ) {
                repo.setSideCapsuleShowLabels(it)
                onChanged()
            }
        }
    }
}

private fun nearest(k: Float) = listOf(0.92f, 1f, 1.12f).minBy { kotlin.math.abs(it - k) }

/** Превью: белый лист с записями на «столе» текущей темы и панель инструментов в акценте. */
@Composable
private fun SheetPreview() {
    Column(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(28.dp), 12.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val desk = Brand.Desk
        val accent = Brand.Accent
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(20.dp)),
        ) {
            drawRect(desk)
            val sheet = Size(size.width * 0.62f, size.height * 0.86f)
            val o = Offset((size.width - sheet.width) / 2, size.height * 0.07f)
            drawRoundRect(Color.Black.copy(alpha = 0.10f), o + Offset(0f, 4f), sheet, CornerRadius(10f))
            drawRoundRect(Color.White, o, sheet, CornerRadius(10f))
            // Клетка.
            val cell = sheet.width / 18
            var y = o.y + cell
            while (y < o.y + sheet.height) { drawLine(Color(0xFFD9E2EC), Offset(o.x, y), Offset(o.x + sheet.width, y), 1f); y += cell }
            var x = o.x + cell
            while (x < o.x + sheet.width) { drawLine(Color(0xFFD9E2EC), Offset(x, o.y), Offset(x, o.y + sheet.height), 1f); x += cell }
            // Рукописная строчка и подсветка маркером.
            drawRoundRect(Color(0x66FFE15A), o + Offset(cell * 1.5f, cell * 2.3f), Size(sheet.width * 0.55f, cell * 1.2f), CornerRadius(6f))
            squiggle(o + Offset(cell * 1.8f, cell * 3f), sheet.width * 0.5f, Color(0xFF1F4FD1))
            squiggle(o + Offset(cell * 1.8f, cell * 5f), sheet.width * 0.36f, Color(0xFF16161A))
            squiggle(o + Offset(cell * 1.8f, cell * 7f), sheet.width * 0.6f, Color(0xFF1F4FD1))
            // Панель инструментов в акценте.
            val bar = Size(sheet.width * 0.5f, 26f)
            val bo = Offset((size.width - bar.width) / 2, o.y + sheet.height - 40f)
            drawRoundRect(Color.White.copy(alpha = 0.92f), bo, bar, CornerRadius(13f))
            drawCircle(accent, 10f, bo + Offset(18f, 13f))
            for (i in 1..4) drawCircle(Color(0xFF9A99A3), 4f, bo + Offset(18f + i * 30f, 13f))
        }
        Text(
            "Лист тетради всегда белый, как бумага, — в любой теме. Меняется всё вокруг.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun DrawScope.squiggle(start: Offset, width: Float, color: Color) {
    val p = Path().apply {
        moveTo(start.x, start.y)
        var x = start.x
        var up = true
        while (x < start.x + width) {
            val nx = x + 14f
            quadraticBezierTo(x + 7f, start.y + if (up) -9f else 9f, nx, start.y)
            x = nx
            up = !up
        }
    }
    drawPath(p, color, style = Stroke(width = 3f, cap = StrokeCap.Round))
}

@Composable
private fun ThemeRow(list: List<Palette>, selected: String, onPick: (Palette) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        list.forEach { p -> ThemeCard(p, p.id == selected) { onPick(p) } }
    }
}

/** Карточка темы: мини-экран — фон с пятнами, стеклянная карточка, белый лист и акцентная кнопка. */
@Composable
private fun ThemeCard(p: Palette, selected: Boolean, onClick: () -> Unit) {
    val ring by animateFloatAsState(if (selected) 1f else 0f, tween(260), label = "themeRing")
    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 400f), label = "themeLift")
    Column(
        Modifier
            .width(148.dp)
            .graphicsLayer { translationY = -lift * 6f; scaleX = 1f + lift * 0.03f; scaleY = 1f + lift * 0.03f }
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Тема ${p.name}" }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(18.dp))
                .border((1 + ring * 2).dp, if (selected) p.accent else Brand.Line, RoundedCornerShape(18.dp)),
        ) {
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                drawRect(p.paper)
                fun blob(c: Color, x: Float, y: Float, r: Float) =
                    drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), Offset(x, y), r), r, Offset(x, y))
                blob(p.blobA, size.width * 0.9f, size.height * 0.1f, size.width * 0.6f)
                blob(p.blobB, size.width * 0.05f, size.height * 0.6f, size.width * 0.5f)
                blob(p.blobC, size.width * 0.85f, size.height, size.width * 0.5f)
                // Стеклянная карточка с «текстом».
                drawRoundRect(p.glass.copy(alpha = 0.78f), Offset(12f, 14f), Size(size.width * 0.5f, size.height * 0.62f), CornerRadius(14f))
                drawRoundRect(p.ink.copy(alpha = 0.85f), Offset(22f, 26f), Size(size.width * 0.28f, 7f), CornerRadius(4f))
                drawRoundRect(p.inkSoft.copy(alpha = 0.6f), Offset(22f, 40f), Size(size.width * 0.36f, 5f), CornerRadius(3f))
                drawRoundRect(p.accent, Offset(22f, size.height * 0.5f), Size(size.width * 0.3f, 16f), CornerRadius(8f))
                // Белый лист.
                drawRoundRect(Color.Black.copy(alpha = 0.08f), Offset(size.width * 0.6f, 18f), Size(size.width * 0.32f, size.height * 0.7f), CornerRadius(8f))
                drawRoundRect(Color.White, Offset(size.width * 0.6f, 15f), Size(size.width * 0.32f, size.height * 0.7f), CornerRadius(8f))
                for (i in 0..3) drawLine(Color(0xFF1F4FD1), Offset(size.width * 0.64f, 28f + i * 12f), Offset(size.width * (0.8f + (i % 2) * 0.06f), 28f + i * 12f), 2.2f, StrokeCap.Round)
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .graphicsLayer { scaleX = ring; scaleY = ring }
                        .clip(CircleShape)
                        .background(p.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = p.onAccent, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text(p.name, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun AccentDot(c: Color, selected: Boolean, onClick: () -> Unit) {
    val k by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "accentDot")
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Акцент" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size((26 + 6 * k).dp).clip(CircleShape).background(c))
        if (k > 0.01f) Box(Modifier.size(40.dp).graphicsLayer { alpha = k }.border(2.dp, c, CircleShape))
    }
}

private enum class MascotDemoMode(val label: String) {
    IDLE("Живой"),
    TRACKING("Следит за пером"),
    READING("Читает лист"),
    THINKING("Думает"),
    WRITING("Пишет"),
    LISTENING("Слушает"),
    SPEAKING("Говорит"),
    SUCCESS("Успех"),
    ALERT("Ошибка"),
}

/** Интерактивная витрина живой сферы наставника, её цвета и стиля зрения на странице. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MascotStyleCard(
    s: AppSettings,
    repo: SettingsRepo,
    onChanged: () -> Unit = {},
    initialDemoModeName: String? = null,
) {
    val current = MascotColor.fromId(s.mascotColor)
    val currentVision = MentorVisionStyle.fromId(s.mentorVisionStyle)
    var demoMode by remember(initialDemoModeName) {
        val initial = MascotDemoMode.entries.firstOrNull { it.name.equals(initialDemoModeName, ignoreCase = true) }
            ?: MascotDemoMode.IDLE
        mutableStateOf(initial)
    }
    var stageTimeSec by remember { mutableFloatStateOf(0f) }
    val needClock = demoMode == MascotDemoMode.LISTENING ||
        demoMode == MascotDemoMode.SPEAKING ||
        demoMode == MascotDemoMode.TRACKING ||
        demoMode == MascotDemoMode.READING
    LaunchedEffect(needClock) {
        if (!needClock) {
            stageTimeSec = 0f
        } else {
            val start = withFrameNanos { it }
            while (true) {
                withFrameNanos { now -> stageTimeSec = (now - start) / 1_000_000_000f }
            }
        }
    }
    val simulatedVoice = if (demoMode == MascotDemoMode.LISTENING || demoMode == MascotDemoMode.SPEAKING) {
        (0.45f + 0.42f * sin(stageTimeSec * 6.5f) * 0.5f + 0.25f * sin(stageTimeSec * 15f)).coerceIn(0.1f, 1f)
    } else {
        0f
    }

    val isSpatialDemo = demoMode == MascotDemoMode.TRACKING || demoMode == MascotDemoMode.READING
    val demoTrackRow = ((stageTimeSec / 1.4f) % 1f)
    val demoGazeTarget: Offset? = when (demoMode) {
        MascotDemoMode.TRACKING -> Offset(
            x = (0.72f + 0.22f * sin(stageTimeSec * 3.8f)).coerceIn(0.3f, 0.98f),
            y = ((demoTrackRow - 0.5f) * 1.4f).coerceIn(-0.85f, 0.85f),
        )
        MascotDemoMode.READING -> Offset(
            x = 0.84f,
            y = (((((stageTimeSec / 0.85f).toInt()) % 3) - 1) * 0.48f),
        )
        else -> null
    }

    val stops = current.resolveStops(Brand.Accent.toArgb())
    val stageGlow = Color(stops.haloArgb)
    val midColor = Color(stops.midArgb)
    val sparkColor = Color(stops.sparkArgb)

    SectionCard("Облик наставника") {
        // Контрастная тёмная сцена с живым свечением сферы и переключателем состояний.
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF101218))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            Canvas(Modifier.matchParentSize()) {
                val c = Offset(size.width * (if (isSpatialDemo) 0.28f else 0.5f), size.height * 0.38f)
                val rad = size.maxDimension * 0.62f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to stageGlow.copy(alpha = 0.24f),
                        0.55f to stageGlow.copy(alpha = 0.08f),
                        1.0f to Color.Transparent,
                        center = c,
                        radius = rad,
                    ),
                    radius = rad,
                    center = c,
                )
            }
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MascotIcon(
                        writing = demoMode == MascotDemoMode.WRITING || demoMode == MascotDemoMode.TRACKING,
                        thinking = demoMode == MascotDemoMode.THINKING || demoMode == MascotDemoMode.READING,
                        speaking = demoMode == MascotDemoMode.SPEAKING,
                        listening = demoMode == MascotDemoMode.LISTENING,
                        happy = demoMode == MascotDemoMode.SUCCESS,
                        alert = demoMode == MascotDemoMode.ALERT,
                        voiceLevel = simulatedVoice,
                        sizeDp = if (isSpatialDemo) 82.dp else 92.dp,
                        colorOverride = current,
                        gazeTarget = demoGazeTarget,
                    )
                    if (isSpatialDemo) {
                        // Мини-лист тетради для наглядного предпросмотра слежения за пером и чтения.
                        Canvas(
                            Modifier
                                .width(134.dp)
                                .height(112.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        ) {
                            drawRoundRect(Color.White, cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()))
                            val cell = 14.dp.toPx()
                            var gx = cell
                            while (gx < size.width) {
                                drawLine(Color(0xFFE6ECF5), Offset(gx, 0f), Offset(gx, size.height), 0.8f)
                                gx += cell
                            }
                            var gy = cell
                            while (gy < size.height) {
                                drawLine(Color(0xFFE6ECF5), Offset(0f, gy), Offset(size.width, gy), 0.8f)
                                gy += cell
                            }
                            val rows = listOf(0.26f, 0.50f, 0.74f)
                            rows.forEachIndexed { idx, yf ->
                                val y = size.height * yf
                                val endX = if (demoMode == MascotDemoMode.TRACKING && idx == 2) {
                                    size.width * (0.25f + 0.52f * ((sin(stageTimeSec * 3.8f) + 1f) * 0.5f))
                                } else {
                                    size.width * (0.76f - idx * 0.08f)
                                }
                                drawLine(
                                    color = Color(0xFF1F4FD1),
                                    start = Offset(14.dp.toPx(), y),
                                    end = Offset(endX, y),
                                    strokeWidth = 2.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }

                            if (demoMode == MascotDemoMode.TRACKING) {
                                val penY = size.height * (0.24f + 0.52f * demoTrackRow)
                                val penX = size.width * (0.25f + 0.52f * ((sin(stageTimeSec * 3.8f) + 1f) * 0.5f))
                                val barH = 34.dp.toPx()
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.5f to sparkColor,
                                        1f to Color.Transparent,
                                        startY = penY - barH * 0.5f,
                                        endY = penY + barH * 0.5f,
                                    ),
                                    topLeft = Offset(size.width - 5.dp.toPx(), penY - barH * 0.5f),
                                    size = Size(3.dp.toPx(), barH),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                )
                                drawCircle(midColor.copy(alpha = 0.25f), 8.dp.toPx(), Offset(penX, penY))
                                drawCircle(midColor, 3.dp.toPx(), Offset(penX, penY))
                            } else {
                                val sweep = (1f - cos(((stageTimeSec / 1.25f) % 1f) * PI.toFloat())) * 0.5f
                                val scanY = size.height * (0.08f + 0.84f * sweep)
                                if (currentVision != MentorVisionStyle.OFF) {
                                    if (currentVision == MentorVisionStyle.AURORA_SCAN) {
                                        val bh = 32.dp.toPx()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0f to Color.Transparent,
                                                1f to sparkColor.copy(alpha = 0.36f),
                                                startY = scanY - bh,
                                                endY = scanY,
                                            ),
                                            topLeft = Offset(0f, scanY - bh),
                                            size = Size(size.width, bh),
                                        )
                                        drawLine(midColor, Offset(4.dp.toPx(), scanY), Offset(size.width - 4.dp.toPx(), scanY), 2.dp.toPx())
                                    }
                                    if (currentVision != MentorVisionStyle.SUBTLE) {
                                        val activeIdx = ((stageTimeSec / 0.85f).toInt()) % rows.size
                                        rows.forEachIndexed { idx, yf ->
                                            val ry = size.height * yf
                                            val dist = (1f - abs(ry - scanY) / (size.height * 0.32f)).coerceIn(0.25f, 1f)
                                            val focus = idx == activeIdx
                                            drawRoundRect(
                                                color = midColor.copy(alpha = if (focus) 0.22f else 0.10f * dist),
                                                topLeft = Offset(10.dp.toPx(), ry - 7.dp.toPx()),
                                                size = Size(size.width - 20.dp.toPx(), 14.dp.toPx()),
                                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                                style = Stroke(width = (if (focus) 1.6.dp else 1.dp).toPx()),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MascotDemoMode.entries.forEach { mode ->
                        val active = mode == demoMode
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color(0x18FFFFFF))
                                .border(
                                    width = 1.dp,
                                    color = if (active) Color.White else Color(0x28FFFFFF),
                                    shape = CircleShape,
                                )
                                .clickable { demoMode = mode }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                        ) {
                            Text(
                                mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) Color(0xFF101218) else Color(0xFFDCE0EB),
                            )
                        }
                    }
                }
            }
        }

        FieldLabel(
            "Свой спрайт и эмоции наставника",
            "Можно оставить 3D-сферу или загрузить свои картинки для каждой эмоции (поддерживаются PNG с прозрачностью).",
        )
        CustomMascotEditorContent(
            repo = repo,
            onChanged = onChanged,
            showPreviewStage = false,
        )

        if (!s.customMascotEnabled) {
            FieldLabel(
                "Цвет сферы наставника",
                "Применяется в тетради и на главном экране.",
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MascotColor.entries.forEach { preset ->
                    MascotColorSwatch(
                        preset = preset,
                        selected = preset == current,
                        themeAccentArgb = Brand.Accent.toArgb(),
                        onClick = {
                            repo.setMascotColor(preset)
                            onChanged()
                        },
                    )
                }
            }
        }

        FieldLabel(
            "Зрение наставника на странице",
            currentVision.subtitle,
        )
        Segmented(
            MentorVisionStyle.entries.map { it to it.title },
            currentVision,
        ) {
            repo.setMentorVisionStyle(it)
            onChanged()
        }
    }
}

@Composable
private fun MascotColorSwatch(
    preset: MascotColor,
    selected: Boolean,
    themeAccentArgb: Int,
    onClick: () -> Unit,
) {
    val lift by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
        label = "swatchLift",
    )
    val stops = preset.resolveStops(themeAccentArgb)
    Column(
        Modifier
            .width(68.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Цвет маскота ${preset.title}" }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .graphicsLayer {
                    val sc = 1f + lift * 0.06f
                    scaleX = sc
                    scaleY = sc
                },
            contentAlignment = Alignment.Center,
        ) {
            if (lift > 0.01f) {
                Box(
                    Modifier
                        .size(48.dp)
                        .graphicsLayer { alpha = lift }
                        .border(2.2.dp, Color(stops.midArgb), CircleShape),
                )
            }
            Canvas(Modifier.size(38.dp)) {
                val r = size.minDimension * 0.5f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to Color(stops.coreArgb),
                        0.52f to Color(stops.midArgb),
                        0.88f to Color(stops.rimArgb),
                        1.0f to Color(stops.rimArgb),
                        center = Offset(c.x - r * 0.10f, c.y - r * 0.10f),
                        radius = r * 1.24f,
                    ),
                    radius = r,
                    center = c,
                )
                val eyeOffX = r * 0.26f
                val eyeW = r * 0.28f
                val eyeH = r * 0.44f
                for (sign in listOf(-1f, 1f)) {
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(c.x + sign * eyeOffX - eyeW * 0.5f, c.y - eyeH * 0.5f),
                        size = Size(eyeW, eyeH),
                        cornerRadius = CornerRadius(eyeW * 0.5f, eyeW * 0.5f),
                    )
                }
            }
        }
        Text(
            preset.title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Brand.Ink else Brand.InkSoft,
            maxLines = 1,
        )
    }
}
