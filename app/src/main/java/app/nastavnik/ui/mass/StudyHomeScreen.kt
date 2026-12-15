package app.nastavnik.ui.mass

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.data.Conversation
import app.nastavnik.learn.ProgramMode
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val RECENT_COACH_WINDOW_MS = 48L * 60 * 60 * 1000

private val STUDY_GRADE_ROWS = listOf(
    listOf(1 to "1 кл.", 2 to "2 кл.", 3 to "3 кл.", 4 to "4 кл."),
    listOf(5 to "5 кл.", 6 to "6 кл.", 7 to "7 кл.", 8 to "8 кл."),
    listOf(9 to "9 кл.", 10 to "10 кл.", 11 to "11 кл."),
)

/**
 * Главный экран массовой редакции («Тихая полка»):
 * спокойный бумажный фон, один герой «Разобрать задание», до 2 контекстных строк и книжная полка учебников ФПУ.
 */
@Composable
fun StudyHomeScreen(
    resumeTick: Int,
    onOpenSubject: (SchoolSubject) -> Unit,
    onOpenCoach: (SchoolSubject?, String?, Uri?) -> Unit,
    onOpenCoachConversation: (Long) -> Unit,
    onOpenReview: () -> Unit,
    onConnectAi: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()

    var dueCards by remember { mutableIntStateOf(0) }
    var recentCoach by remember { mutableStateOf<Conversation?>(null) }
    var showShelfEditor by remember { mutableStateOf(false) }
    var showGradeSheet by remember { mutableStateOf(false) }

    LaunchedEffect(grade) {
        withContext(Dispatchers.IO) {
            host.programs.ensureDefaultsForGrade(grade)
        }
    }

    LaunchedEffect(resumeTick) {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val due = runCatching { host.db.cards().dueCount(now) }.getOrDefault(0)
            val cutoff = now - RECENT_COACH_WINDOW_MS
            val recent = runCatching {
                host.db.conversations().all()
                    .firstOrNull { it.subject.startsWith("coach:") && it.updatedAt >= cutoff }
            }.getOrNull()
            dueCards = due
            recentCoach = recent
        }
    }

    val shelfSubjects = remember(progState, grade) { host.programs.shelfSubjects(grade) }
    val shelfModels = remember(progState, grade, shelfSubjects) {
        shelfSubjects.associateWith { subj ->
            val prog = host.programs.programFor(subj, grade)
            val book = host.programs.resolvedTextbook(subj, grade)
            prog to book
        }
    }

    val quickCamera = rememberImporters(
        onImages = { uris ->
            val first = uris.firstOrNull() ?: return@rememberImporters
            onOpenCoach(null, null, first)
        },
        onPdf = { _ -> },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Верхний центрированный блок (maxWidth = 720.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Заголовок «Учёба» + чип класса
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Учёба",
                    style = MaterialTheme.typography.displaySmall,
                    color = mc.ink,
                )
                MassChip(
                    text = ProgramRepo.gradeFullLabel(grade),
                    selected = false,
                    onClick = { showGradeSheet = true },
                )
            }

            // 2. Главная карточка «Разобрать задание»
            MassCard(
                onClick = { onOpenCoach(null, null, null) },
                backgroundColor = mc.surface,
                borderColor = mc.lineStrong,
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(mc.accentSoft)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "Сфотографировать задание",
                            ) { quickCamera.camera() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_camera),
                            contentDescription = "Камера",
                            tint = mc.accentText,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "Разобрать задание",
                            style = MaterialTheme.typography.titleMedium,
                            color = mc.ink,
                        )
                        Text(
                            text = "Сфоткай или напиши — разберём по шагам, без готового ответа",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron),
                        contentDescription = null,
                        tint = mc.inkMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // 3. Не более 2 контекстных строк по приоритету
            val contextRows = buildList<@Composable () -> Unit> {
                if (!aiReady) {
                    add {
                        MassListRow(
                            title = "Подключить бесплатный ИИ · 1 минута",
                            subtitle = "Вход по Сбер ID без VPN — ключ подхватится сам",
                            icon = R.drawable.ic_sparkle,
                            iconTint = mc.accentText,
                            iconBg = mc.accentSoft,
                            onClick = onConnectAi,
                        )
                    }
                }
                val rc = recentCoach
                if (rc != null && size < 2) {
                    val subjTitle = SchoolSubject.byId(rc.subject.removePrefix("coach:"))?.title
                    add {
                        MassListRow(
                            title = "Продолжить: ${rc.title}",
                            subtitle = subjTitle ?: "Прошлый разбор задания",
                            icon = R.drawable.ic_bulb,
                            iconTint = mc.accentText,
                            iconBg = mc.surfaceAlt,
                            onClick = { onOpenCoachConversation(rc.id) },
                        )
                    }
                }
                if (dueCards > 0 && size < 2) {
                    add {
                        MassListRow(
                            title = "Повторить карточки · $dueCards",
                            subtitle = "Интервальное повторение по конспектам",
                            icon = R.drawable.ic_cards,
                            iconTint = mc.warning,
                            iconBg = mc.warningSoft,
                            onClick = onOpenReview,
                        )
                    }
                }
            }

            if (contextRows.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    contextRows.forEach { it() }
                }
            }
        }

        // 4. Книжная полка (центрируется до 720.dp на узком экране и раскрывается адаптивными колонками на планшете)
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 980.dp)
                .fillMaxWidth(),
        ) {
            val isWide = maxWidth >= 600.dp
            val minTile = if (isWide) 132.dp else 104.dp
            val cols = ((maxWidth + 12.dp) / (minTile + 12.dp)).toInt().coerceIn(3, if (isWide) 6 else 4)
            val items: List<SchoolSubject?> = shelfSubjects + listOf(null)
            val rows = items.chunked(cols)

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MassSectionHeader(
                    title = "Мои учебники",
                    actionText = "Изменить",
                    onAction = { showShelfEditor = true },
                )

                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowItems.forEach { subj ->
                                if (subj != null) {
                                    val (prog, book) = shelfModels[subj]
                                        ?: (host.programs.programFor(subj, grade) to host.programs.resolvedTextbook(subj, grade))
                                    val experimental = prog.mode == ProgramMode.EXPERIMENTAL
                                    val interaction = remember { MutableInteractionSource() }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = ripple(),
                                                role = Role.Button,
                                                onClick = { onOpenSubject(subj) },
                                            ),
                                        horizontalAlignment = Alignment.Start,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        TextbookCover(
                                            subject = subj,
                                            book = book,
                                            grade = grade,
                                            experimental = experimental,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Text(
                                            text = SubjectStyle.shelfTitle(subj),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = mc.ink,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (experimental) {
                                                prog.customTitle.ifBlank { "Своя программа" }
                                            } else {
                                                book?.firstAuthorSurname?.ifBlank { book.gradeLabel } ?: "Учебник ФПУ"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.inkSoft,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                } else {
                                    val interaction = remember { MutableInteractionSource() }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = ripple(),
                                                role = Role.Button,
                                                onClick = { showShelfEditor = true },
                                            ),
                                        horizontalAlignment = Alignment.Start,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.72f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(mc.surface)
                                                .border(1.dp, mc.lineStrong, RoundedCornerShape(10.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(CircleShape)
                                                    .background(mc.surfaceAlt),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_plus),
                                                    contentDescription = "Добавить предмет",
                                                    tint = mc.inkSoft,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Добавить предмет",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = mc.inkSoft,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            val missing = cols - rowItems.size
                            repeat(missing) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(96.dp))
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

    if (showShelfEditor) {
        ShelfEditorSheet(
            grade = grade,
            selectedSubjects = shelfSubjects,
            onToggle = { subj ->
                if (subj in shelfSubjects) {
                    host.programs.removeFromShelf(subj, grade)
                } else {
                    host.programs.addToShelf(subj, grade)
                }
            },
            onResetDefault = {
                host.programs.setShelf(SchoolSubject.defaultShelf(grade).map { it.id }, grade)
            },
            onDismiss = { showShelfEditor = false },
        )
    }
}

@Composable
internal fun GradePickerSheet(
    currentGrade: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    MassSheet(
        onDismiss = onDismiss,
        title = "Класс или уровень",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            STUDY_GRADE_ROWS.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { (g, label) ->
                        MassChip(
                            text = label,
                            selected = currentGrade == g,
                            onClick = { onSelect(g) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(12 to "Студент", 13 to "Для себя").forEach { (g, label) ->
                    MassChip(
                        text = label,
                        selected = currentGrade == g,
                        onClick = { onSelect(g) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfEditorSheet(
    grade: Int,
    selectedSubjects: List<SchoolSubject>,
    onToggle: (SchoolSubject) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mc = MassColors.current
    val gradeSubjects = remember(grade) { SchoolSubject.forGrade(grade) }
    val otherSubjects = remember(grade) { SchoolSubject.entries.filter { it !in gradeSubjects } }
    val totalCount = SchoolSubject.entries.size

    MassSheet(
        onDismiss = onDismiss,
        title = "Предметы на полке",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Выбрано: ${selectedSubjects.size} из $totalCount",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
            MassButton(
                text = "По умолчанию",
                onClick = onResetDefault,
                kind = MassButtonKind.Text,
                size = MassButtonSize.Medium,
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(gradeSubjects, key = { it.id }) { subj ->
                ShelfSubjectToggleRow(
                    subject = subj,
                    selected = subj in selectedSubjects,
                    canDeselect = selectedSubjects.size > 1,
                    onClick = { onToggle(subj) },
                )
            }
            if (otherSubjects.isNotEmpty()) {
                item("other_header") {
                    Column(Modifier.padding(top = 8.dp)) {
                        HorizontalDivider(color = mc.line)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Другие классы и предметы",
                            style = MaterialTheme.typography.labelMedium,
                            color = mc.inkSoft,
                        )
                    }
                }
                items(otherSubjects, key = { "other_${it.id}" }) { subj ->
                    ShelfSubjectToggleRow(
                        subject = subj,
                        selected = subj in selectedSubjects,
                        canDeselect = selectedSubjects.size > 1,
                        onClick = { onToggle(subj) },
                    )
                }
            }
        }

        MassButton(
            text = "Готово",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            kind = MassButtonKind.Primary,
        )
    }
}

@Composable
private fun ShelfSubjectToggleRow(
    subject: SchoolSubject,
    selected: Boolean,
    canDeselect: Boolean,
    onClick: () -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(14.dp)
    val enabled = !selected || canDeselect
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(if (selected) mc.accentSoft else mc.surface)
            .border(1.dp, if (selected) mc.accent else mc.line, shape)
            .toggleable(
                value = selected,
                enabled = enabled,
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Checkbox,
                onValueChange = { onClick() },
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(SubjectStyle.color(subject)),
        )
        Text(
            text = subject.title,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = mc.ink,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) mc.accent else Color.Transparent)
                .border(1.5.dp, if (selected) mc.accent else mc.lineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = mc.onAccent,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}
