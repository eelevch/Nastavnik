package app.nastavnik.ui

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import app.nastavnik.study.FishModel
import app.nastavnik.study.NeuralSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.BuildConfig
import app.nastavnik.R
import app.nastavnik.ai.ModelPresets
import app.nastavnik.ai.Prompts
import app.nastavnik.ai.Strictness
import app.nastavnik.app
import app.nastavnik.data.AppSettings
import app.nastavnik.data.BubbleSide
import app.nastavnik.data.LearnerGoal
import app.nastavnik.data.SettingsRepo
import app.nastavnik.notes.NoteApps
import app.nastavnik.ui.learn.SelectChip
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SettingsSubPage(val title: String) {
    ROOT("Настройки"),
    PROFILE("Профиль ученика"),
    MENTOR("Поведение наставника"),
    AI("Нейросеть и ключ"),
    STUDY("Учёба и расписание"),
    GRADES("Успеваемость"),
    DATA("Данные и облако"),
    ABOUT("Система и обновления"),
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun SettingsScreen(
    onBack: (() -> Unit)? = null,
    openAiPage: Boolean = false,
    onAppearance: () -> Unit = {},
    onOnboarding: () -> Unit = {},
    onLks: () -> Unit = {},
    go: (String) -> Unit = {},
    onRunDiagnostic: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = context.app.settings
    val s by remember { repo.flow() }.collectAsStateWithLifecycle(initialValue = repo.load())
    val tablet = remember(s.deviceRole) { context.app.isTablet() }
    var subPage by rememberSaveable(openAiPage) { mutableStateOf(if (openAiPage) SettingsSubPage.AI else SettingsSubPage.ROOT) }

    BackHandler(enabled = subPage != SettingsSubPage.ROOT) {
        subPage = SettingsSubPage.ROOT
    }

    ScreenScaffold(
        title = subPage.title,
        onBack = if (subPage == SettingsSubPage.ROOT) onBack else ({ subPage = SettingsSubPage.ROOT }),
    ) {
        AnimatedContent(
            targetState = subPage,
            transitionSpec = {
                val forward = targetState != SettingsSubPage.ROOT
                (fadeIn(tween(220, easing = Motion.TelegramOut)) +
                    slideInHorizontally(tween(260, easing = Motion.TelegramOut)) { if (forward) (it * 0.18f).toInt() else -(it * 0.12f).toInt() })
                    .togetherWith(
                        fadeOut(tween(150, easing = Motion.Accelerate)) +
                            slideOutHorizontally(tween(240, easing = Motion.TelegramOut)) { if (forward) -(it * 0.10f).toInt() else (it * 0.18f).toInt() },
                    )
            },
            label = "settingsSubPage",
        ) { page ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (page) {
                    SettingsSubPage.ROOT -> SettingsRootHub(
                        tablet = tablet,
                        s = s,
                        repo = repo,
                        onAppearance = onAppearance,
                        onNavigate = { subPage = it },
                    )
                    SettingsSubPage.PROFILE -> ProfileSettingsPage(s, repo, onRunDiagnostic)
                    SettingsSubPage.MENTOR -> MentorSettingsPage(tablet, s, repo)
                    SettingsSubPage.AI -> AiSettingsPage(s, repo)
                    SettingsSubPage.STUDY -> StudySettingsPage(tablet, s, repo)
                    SettingsSubPage.GRADES -> GradesSettingsSection(onLks)
                    SettingsSubPage.DATA -> {
                        if (!BuildConfig.MASS) SyncSection()
                        BackupSection()
                    }
                    SettingsSubPage.ABOUT -> {
                        UpdateSection()
                        if (!BuildConfig.MASS) DeviceRoleSection(tablet)
                        AboutSection(tablet, onOnboarding)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRootHub(
    tablet: Boolean,
    s: AppSettings,
    repo: SettingsRepo,
    onAppearance: () -> Unit,
    onNavigate: (SettingsSubPage) -> Unit,
) {
    InAppUpdateBanner()

    val aiProblem = repo.notReadyReason(s)
    if (aiProblem != null) {
        Banner(if (Brand.telegramIos) aiProblem else "$aiProblem — наставник ждёт подключения.", "Подключить") {
            onNavigate(SettingsSubPage.AI)
        }
    }

    if (BuildConfig.MASS) SectionCard("Учёба и профиль") {
        val gradeText = when (s.learnerGrade) {
            in 5..11 -> "${s.learnerGrade} класс"
            12 -> "Студент вуза"
            13 -> "Для себя"
            else -> "Не указан"
        }
        SettingsHubRow(
            icon = R.drawable.ic_target,
            title = "Профиль ученика",
            subtitle = "$gradeText · ${s.learnerGoal.label}",
            onClick = { onNavigate(SettingsSubPage.PROFILE) },
        )
    }

    SettingsGroup("Наставник и внешний вид") {
        SettingsHubRow(
            title = if (Brand.telegramIos) "Оформление" else "Оформление и сфера",
            subtitle = "${Brand.current.name} · цвет сферы, зрение и панель вкладок",
            leading = { MascotIcon(sizeDp = 28.dp) },
            onClick = onAppearance,
        )
        SettingsDivider()
        SettingsHubRow(
            icon = if (Brand.telegramIos) R.drawable.ic_mic else R.drawable.ic_sparkle,
            title = if (Brand.telegramIos) "Наставник и голос" else "Поведение и голос наставника",
            subtitle = "${s.strictness.label} · " +
                (if (s.mentorRequirePermission) "Действия по разрешению" else "Авто-действия") +
                if (repo.speakHints()) " · Озвучка вкл." else "",
            onClick = { onNavigate(SettingsSubPage.MENTOR) },
        )
        SettingsDivider()
        val modelShort = s.model.substringAfterLast('/')
        SettingsHubRow(
            icon = R.drawable.ic_bulb,
            detail = s.provider.shortTitle,
            title = if (Brand.telegramIos) "Нейросеть и API" else "Нейросеть и ключ API",
            subtitle = "${s.provider.shortTitle} · $modelShort · " +
                if (aiProblem == null) "подключено" else "требуется настройка",
            statusOk = aiProblem == null,
            onClick = { onNavigate(SettingsSubPage.AI) },
        )
    }

    var libraryOpen by rememberSaveable { mutableStateOf(false) }
    if (libraryOpen) ReferencePicker { libraryOpen = false }
    if (!BuildConfig.MASS) SettingsGroup("Учёба") {
        SettingsHubRow(
            icon = R.drawable.ic_book,
            title = "Учебники и материалы",
            subtitle = "PDF, фотографии и тексты для чтения рядом с конспектом",
            onClick = { libraryOpen = true },
        )
        SettingsDivider()
        val lessonMin = repo.lessonAlertMin()
        val lessonText = if (lessonMin > 0) "Напоминания за $lessonMin мин" else "Без напоминаний о парах"
        SettingsHubRow(
            icon = R.drawable.ic_calendar,
            detail = if (lessonMin > 0) "$lessonMin мин" else "Выкл.",
            title = if (Brand.telegramIos) "Расписание" else "Пары, расписание и тишина",
            subtitle = lessonText + (if (repo.quietLessons()) " · Тихо на парах" else ""),
            onClick = { onNavigate(SettingsSubPage.STUDY) },
        )
        SettingsDivider()
        SettingsHubRow(
            icon = R.drawable.ic_chart,
            detail = if (repo.lksConfigured) "ЛКС" else "Войти",
            title = if (Brand.telegramIos) "Успеваемость" else "Успеваемость (ЛКС Сириус)",
            subtitle = if (repo.lksConfigured) "ЛКС подключён · автообновление" else "Войдите в ЛКС для оценок и среднего балла",
            statusOk = repo.lksConfigured,
            onClick = { onNavigate(SettingsSubPage.GRADES) },
        )
    }

    SettingsGroup("Данные и система") {
        SettingsHubRow(
            icon = R.drawable.ic_cloud,
            detail = if (repo.syncConfigured) "Облако" else null,
            title = if (BuildConfig.MASS) "Резервная копия" else if (Brand.telegramIos) "Синхронизация и копии" else "Синхронизация и резервная копия",
            subtitle = if (BuildConfig.MASS) "ZIP-архив записей и настроек" else if (repo.syncConfigured) "Облако подключено · ZIP-экспорт" else "Только на устройстве · ZIP-архив",
            statusOk = if (repo.syncConfigured) true else null,
            onClick = { onNavigate(SettingsSubPage.DATA) },
        )
        SettingsDivider()
        val deviceLabel = if (tablet) "Планшет" else "Телефон"
        SettingsHubRow(
            icon = R.drawable.ic_tune,
            detail = BuildConfig.VERSION_NAME,
            title = "Система и обновления",
            subtitle = "Версия ${BuildConfig.VERSION_NAME} · $deviceLabel",
            onClick = { onNavigate(SettingsSubPage.ABOUT) },
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    if (!Brand.telegramIos) return SectionCard(title, content)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(title)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Brand.iosStyle.radius.dp)).background(Brand.Glass), content = content)
    }
}

@Composable
private fun SettingsDivider() {
    if (Brand.telegramIos) {
        if (!Brand.iosStyle.dividers) return
        HorizontalDivider(Modifier.padding(start = (30 + Brand.iosStyle.iconSize).dp), thickness = androidx.compose.ui.unit.Dp.Hairline, color = Brand.Line)
    } else HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SettingsHubRow(
    title: String,
    subtitle: String,
    icon: Int? = null,
    statusOk: Boolean? = null,
    detail: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    if (Brand.telegramIos) {
        val style = Brand.iosStyle
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = (48 + style.spacing.coerceAtLeast(0) * 6).dp)
                .padding(horizontal = 16.dp, vertical = (8 + style.spacing * 2).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(style.iconSize.dp), contentAlignment = Alignment.Center) {
                if (leading != null) leading()
                else if (icon != null) {
                    Box(
                        Modifier.size(style.iconSize.dp).clip(RoundedCornerShape((style.iconSize / 4).dp))
                            .then(when (style.iconStyle) {
                                1 -> Modifier.background(Brand.AccentSoft)
                                2 -> Modifier.background(Brand.Ink.copy(alpha = 0.08f))
                                else -> Modifier.background(Brush.verticalGradient(telegramIconGradient(icon)))
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(icon), null, Modifier.size((style.iconSize * 0.66f).dp), tint = when (style.iconStyle) {
                            1 -> Brand.Accent
                            2 -> Brand.Ink
                            else -> Color.White
                        })
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 6.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (style.details) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
            }
            if (!style.details && detail != null) {
                Text(
                    detail, Modifier.padding(end = 4.dp), style = MaterialTheme.typography.bodyMedium,
                    color = Brand.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(16.dp), tint = Brand.Ink.copy(alpha = 0.28f))
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (leading != null) {
            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) { leading() }
        } else if (icon != null) {
            if (Brand.telegram) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Brush.verticalGradient(telegramIconGradient(icon))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                }
            } else {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.Ink.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(icon), contentDescription = null, tint = Brand.Ink, modifier = Modifier.size(19.dp))
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (statusOk != null) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (statusOk) Brand.Ok else Brand.Error),
                    )
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(painterResource(R.drawable.ic_chevron), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(17.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileSettingsPage(s: AppSettings, repo: SettingsRepo, onRunDiagnostic: () -> Unit) {
    val gradeChoices = listOf(
        5 to "5 кл", 6 to "6 кл", 7 to "7 кл", 8 to "8 кл",
        9 to "9 кл", 10 to "10 кл", 11 to "11 кл", 12 to "Студент", 13 to "Для себя",
    )
    SectionCard("Класс или уровень") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            gradeChoices.forEach { (g, label) ->
                SelectChip(label, selected = s.learnerGrade == g) {
                    repo.setLearnerGrade(g)
                }
            }
        }
    }
    SectionCard("Цель занятий") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LearnerGoal.entries.forEach { goal ->
                SelectChip(goal.label, selected = s.learnerGoal == goal) {
                    repo.setLearnerGoal(goal)
                }
            }
        }
    }
    SectionCard("Мини-проверка знаний") {
        Text(
            "Обновит карту знаний за 3 минуты на основе твоих текущих ответов.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SoftButton("Пройти мини-проверку заново", Modifier.fillMaxWidth(), icon = R.drawable.ic_refresh, onClick = onRunDiagnostic)
    }
}

@Composable
private fun MentorSettingsPage(tablet: Boolean, s: AppSettings, repo: SettingsRepo) {
    val context = LocalContext.current
    SectionCard("Обучение и конспект") {
        FieldLabel("Строгость", s.strictness.label)
        Segmented(
            listOf(Strictness.QUESTIONS_ONLY to "Вопросы", Strictness.HINTS to "Подсказки", Strictness.DETAILED to "Подробно"),
            s.strictness,
        ) { repo.setStrictness(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        FieldLabel(
            "Скорость ответа",
            if (s.fastAnswers) "Быстро — модель меньше размышляет перед ответом."
            else "Вдумчиво — больше времени на сложные задачи.",
        )
        Segmented(listOf(true to "Быстро", false to "Вдумчиво"), s.fastAnswers) { repo.setFastAnswers(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel(
                    "Спрашивать разрешение на действия с тетрадью",
                    "Наставник сначала покажет список действий (страницы, бумага, очистка, название) и выполнит после подтверждения.",
                )
            }
            AppSwitch(s.mentorRequirePermission) { repo.setMentorRequirePermission(it) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel(
                    "Наставник на листе",
                    "Живой помощник в углу страницы: вопрос, голос, ответы и разрешения без открытия чата.",
                )
            }
            AppSwitch(s.showAmbientMentor) { repo.setShowAmbientMentor(it) }
        }
        if (tablet) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FieldLabel("Проверять, когда остановился писать", "Фоновая проверка после паузы.")
            Segmented(listOf(0 to "Выкл.", 5 to "5 с", 10 to "10 с", 20 to "20 с"), s.watchPauseSec) {
                repo.setWatchPauseSec(it)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            FieldLabel("Контекст тетради", "«Весь конспект» отправляет с вопросом и другие страницы.")
            Segmented(listOf(true to "Весь конспект", false to "Только лист"), s.seeNotebook) { repo.setSeeNotebook(it) }
        }
    }

    SectionCard("Голос и озвучка") {
        var speak by remember(s) { mutableStateOf(repo.speakHints()) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel("Читать подсказки вслух", "Автоматически озвучивать ответ сразу после появления.")
            }
            AppSwitch(speak) { speak = it; repo.setSpeakHints(it) }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        FieldLabel("Тембр системного голоса")
        Segmented(
            listOf("female" to "Женский", "male" to "Мужской", "system" to "Авто"),
            s.ttsVoice,
        ) {
            repo.setTtsVoice(it)
            context.app.speaker.refreshVoice()
        }
        VoiceSettings(repo)
    }
}

@Composable
internal fun VoiceSettings(repo: SettingsRepo) {
    val context = LocalContext.current
    CollapsibleBlock("Расширенные настройки голоса") {
        val speaker = context.app.speaker
        LaunchedEffect(Unit) { speaker.prepare() }
        val voices by speaker.voices.collectAsStateWithLifecycle()
        var selectedVoice by remember { mutableStateOf(speaker.selectedVoice()) }
        var neural by remember { mutableStateOf(speaker.neuralEnabled()) }
        var neuralVoice by remember { mutableStateOf(speaker.neuralVoice()) }
        val speechProblem by speaker.problem.collectAsStateWithLifecycle()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel("Fish Audio", "Текст для озвучки отправляется в Fish Audio. Без ключа используется системный голос.")
            }
            AppSwitch(neural) { neural = it; speaker.setNeural(it) }
        }
        if (neural) {
            var key by remember { mutableStateOf(repo.fishKey()) }
            AppTextField(
                value = key,
                onValueChange = {
                    speaker.stop()
                    key = it.trim()
                    repo.setFishKey(key)
                },
                label = "Ваш API-ключ с сайта Fish Audio",
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                ),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            )
            var model by remember { mutableStateOf(speaker.fishModel()) }
            var showModels by remember { mutableStateOf(false) }
            FieldLabel("Модель озвучки", "Без средств на балансе выбери S3 Pro Free. При HTTP 402 платную модель заменит S3 Pro Free для текущего ответа.")
            Box {
                SoftButton("${model.label}  ▾", modifier = Modifier.fillMaxWidth()) { showModels = true }
                DropdownMenu(expanded = showModels, onDismissRequest = { showModels = false }) {
                    FishModel.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            trailingIcon = { if (option == model) Text("✓", color = Brand.Accent) },
                            onClick = {
                                speaker.setFishModel(option)
                                model = option
                                showModels = false
                            },
                        )
                    }
                }
            }
            FieldLabel("Голос")
            speaker.neuralVoices.forEach { (id, label) ->
                RadioRow(neuralVoice == id, label) {
                    neuralVoice = id
                    speaker.setNeuralVoice(id)
                }
            }
            var customId by remember(neuralVoice) {
                mutableStateOf(neuralVoice.takeUnless { id -> speaker.neuralVoices.any { it.first == id } }.orEmpty())
            }
            AppTextField(
                value = customId,
                onValueChange = { customId = it.trim().lowercase() },
                label = "Свой ID голоса Fish Audio",
            )
            if (customId.isNotEmpty() && customId != neuralVoice) {
                if (NeuralSpeech.validVoiceId(customId)) {
                    SoftButton("Выбрать голос") {
                        speaker.setNeuralVoice(customId)
                        neuralVoice = customId
                    }
                } else {
                    Text("Вставь 32 символа ID из библиотеки Fish Audio", color = MaterialTheme.colorScheme.error)
                }
            }
            if (key.isNotBlank() && (customId.isEmpty() || customId == neuralVoice)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SoftButton("Послушать") { speaker.previewFish() }
                    SoftButton("Остановить") { speaker.stop() }
                }
            }
            speechProblem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } else {
            RadioRow(selectedVoice.isEmpty(), "Системный автоматически") {
                selectedVoice = ""
                speaker.selectVoice("")
            }
            voices.forEach { voice ->
                RadioRow(selectedVoice == voice.name, voice.name + if (voice.isNetworkConnectionRequired) " · онлайн" else " · офлайн") {
                    selectedVoice = voice.name
                    speaker.selectVoice(voice.name)
                    speaker.speak("Привет! Давай разберёмся вместе.")
                }
            }
        }
    }
}

@Composable
private fun AiSettingsPage(s: AppSettings, repo: SettingsRepo) {
    val aiProblem = repo.notReadyReason(s)
    var editingProvider by rememberSaveable { mutableStateOf(aiProblem != null) }

    SectionCard("Подключение нейросети") {
        if (aiProblem == null && !editingProvider) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusPill("${s.provider.shortTitle} · подключено", ok = true)
                LinkText("Изменить") { editingProvider = true }
            }
        } else {
            ProviderEditor(onChanged = {})
            if (aiProblem == null) {
                LinkText("Свернуть настройки ключа") { editingProvider = false }
            }
        }
    }

    SectionCard("Модель") {
        FieldLabel("Модель наставника")
        ModelPicker(s.provider, ModelPresets.mentor(s.provider), s.model) {
            repo.setModel(it, s.provider)
            if (s.cleanModel == s.model) repo.setCleanModel(it, s.provider)
        }
    }

    UsageSection(s.model)

    CollapsibleBlock("Для продвинутых (системный промт и координаты)") {
        SystemPromptSection(s.customSystemPrompt) { repo.setCustomSystemPrompt(it) }
        CoordAccuracySection()
    }
}

@Composable
private fun StudySettingsPage(tablet: Boolean, s: AppSettings, repo: SettingsRepo) {
    DeviceSection(tablet, showRole = false)
    LanguageSection()
    TeacherPhotosSection()
}

@Composable
private fun CollapsibleBlock(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, spring(dampingRatio = 0.75f, stiffness = 500f), label = "colArrow")
    Row(
        Modifier
            .fillMaxWidth()
            .glass()
            .clickable { open = !open }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = Brand.InkSoft,
            modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = turn },
        )
    }
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(tween(180)),
        exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 450f)) + fadeOut(tween(140)),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun SystemPromptSection(current: String, onSave: (String) -> Unit) {
    val context = LocalContext.current
    val settingsRepo = context.app.settings
    val scope = rememberCoroutineScope()
    val isCustom = current.isNotBlank()
    var editing by remember { mutableStateOf(false) }
    var clearOnChange by remember { mutableStateOf(settingsRepo.clearChatOnPromptChange()) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearedHint by remember { mutableStateOf(false) }

    fun savePrompt(next: String) {
        val normalized = next.trim()
        val changed = normalized != current.trim()
        onSave(normalized)
        if (changed && clearOnChange) {
            scope.launch {
                context.app.clearChatHistory()
                clearedHint = true
            }
        }
    }

    SectionCard("Системный промт") {
        FieldLabel(
            "Промт наставника",
            if (isCustom) "Используется свой промт (${current.length} симв.)."
            else "По умолчанию — задаёт стиль, строгость и правила ответов наставника.",
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SoftButton(if (isCustom) "Изменить промт" else "Настроить промт") {
                clearedHint = false
                editing = true
            }
            if (isCustom) {
                LinkText("Сбросить") { savePrompt("") }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                FieldLabel(
                    "Очищать историю чатов при смене промта",
                    "Удаляет прошлые диалоги, чтобы наставник сразу отвечал по новым правилам.",
                )
            }
            AppSwitch(clearOnChange) {
                clearOnChange = it
                settingsRepo.setClearChatOnPromptChange(it)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SoftButton("Очистить историю чатов", icon = R.drawable.ic_trash) { confirmClear = true }
            if (clearedHint) {
                Text("История очищена", style = MaterialTheme.typography.labelMedium, color = Brand.Ok)
            }
        }
    }
    if (editing) {
        var draft by remember(current) { mutableStateOf(current.ifBlank { Prompts.DEFAULT_MENTOR_TEMPLATE }) }
        AlertDialog(
            onDismissRequest = { editing = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 680.dp),
            title = { Text("Системный промт") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Можно использовать подстановки {STRICTNESS}, {COORDS}, {COORDS_RULE}. Пустой текст вернёт стандартный промт.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        minLines = 8,
                        maxLines = 16,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp),
                    )
                    LinkText("Вернуть стандартный") { draft = Prompts.DEFAULT_MENTOR_TEMPLATE }
                }
            },
            confirmButton = {
                InkButton("Сохранить") {
                    val trimmed = draft.trim()
                    if (trimmed.isEmpty() || trimmed == Prompts.DEFAULT_MENTOR_TEMPLATE.trim()) {
                        savePrompt("")
                    } else {
                        savePrompt(trimmed)
                    }
                    editing = false
                }
            },
            dismissButton = { SoftButton("Отмена") { editing = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить историю чатов?") },
            text = {
                Text(
                    "Все прошлые диалоги с наставником будут удалены. Конспекты и тетради останутся.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                InkButton("Очистить", danger = true) {
                    confirmClear = false
                    scope.launch {
                        context.app.clearChatHistory()
                        clearedHint = true
                    }
                }
            },
            dismissButton = { SoftButton("Отмена") { confirmClear = false } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
        )
    }
}

@Composable
private fun DeviceRoleSection(tablet: Boolean) {
    val repo = LocalContext.current.app.settings
    var role by remember { mutableStateOf(repo.deviceRole()) }
    SectionCard("Режим устройства") {
        FieldLabel(
            "Вид приложения",
            if (tablet) "Планшет: тетради со стилусом и наставник." else "Телефон: расписание, оценки и конспекты.",
        )
        Segmented(listOf("auto" to "Авто", "phone" to "Телефон", "tablet" to "Планшет"), role) {
            role = it
            repo.setDeviceRole(it)
        }
    }
}

@Composable
private fun AboutSection(tablet: Boolean, onOnboarding: () -> Unit) {
    SectionCard("О приложении") {
        if (tablet || BuildConfig.MASS) LinkText("Пройти первую настройку заново", onClick = onOnboarding)
        if (!BuildConfig.MASS) Text(
            "Приложение неофициальное и не связано с Университетом «Сириус».",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
