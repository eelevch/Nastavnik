package app.nastavnik.ui.mass

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.learn.ProgramMode
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.rememberImporters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Главный экран «Книжная полка»:
 * 1) Заголовок «Учёба» + огонёк серии (если > 0 дней);
 * 2) Одна строка «Спроси или сфоткай ДЗ» (плюс компактный линк подключения Сбер ID, если ИИ не настроен);
 * 3) Сетка учебников с обложками (3 колонки на телефоне, 5 на планшете) и кнопкой «+ Добавить»;
 * 4) Карточка «Повторить карточки · N» только когда есть карточки к повторению.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyHomeScreen(
    resumeTick: Int,
    onOpenSubject: (SchoolSubject) -> Unit,
    onOpenCoach: (SchoolSubject?, String?, Uri?) -> Unit,
    onOpenReview: () -> Unit,
    onConnectAi: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = settings.learnerGrade.let { if (it <= 0) 9 else it }
    val aiReady = host.settings.notReadyReason(settings) == null

    var activeDays by remember { mutableIntStateOf(0) }
    var dueCards by remember { mutableIntStateOf(0) }
    var showShelfEditor by remember { mutableStateOf(false) }

    LaunchedEffect(grade) {
        withContext(Dispatchers.IO) {
            host.programs.ensureDefaultsForGrade(grade)
        }
    }

    LaunchedEffect(resumeTick) {
        withContext(Dispatchers.IO) {
            val days = runCatching { host.learning.activeWeekdays().size }.getOrDefault(0)
            val due = runCatching { host.db.cards().dueCount(System.currentTimeMillis()) }.getOrDefault(0)
            activeDays = days
            dueCards = due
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
            onOpenCoach(host.programs.primaryMathSubject(grade), null, first)
        },
        onPdf = { _ -> },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 920.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Заголовок «Учёба» + огонёк серии
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Учёба",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                )
                if (activeDays > 0) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(mc.orangeSoft)
                            .border(2.dp, mc.orange.copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_flame),
                            contentDescription = "Активных дней на неделе",
                            tint = mc.orange,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = activeDays.toString(),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = mc.orangeEdge,
                        )
                    }
                }
            }

            // 2. Одна строка «Спроси или сфоткай ДЗ»
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChunkyCard(
                    onClick = { onOpenCoach(host.programs.primaryMathSubject(grade), null, null) },
                    backgroundColor = mc.surface,
                    borderColor = mc.blue.copy(alpha = 0.5f),
                    edgeColor = mc.blueEdge.copy(alpha = 0.45f),
                    cornerRadius = 20.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(mc.blue)
                                .clickable { quickCamera.camera() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_camera),
                                contentDescription = "Сфоткать ДЗ",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "Спроси или сфоткай ДЗ",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = mc.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Пошаговый разбор без списывания",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.inkSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron),
                            contentDescription = null,
                            tint = mc.blue,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (!aiReady) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(mc.greenSoft)
                            .clickable(onClick = onConnectAi)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sparkle),
                                contentDescription = null,
                                tint = mc.greenText,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Подключить бесплатный ИИ по Сбер ID",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = mc.greenText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron),
                            contentDescription = null,
                            tint = mc.greenText,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // 3. Сетка «Мои учебники»
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Мои учебники",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = mc.ink,
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(mc.surfaceAlt)
                            .border(1.5.dp, mc.border, CircleShape)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = ProgramRepo.gradeShortLabel(grade),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = mc.inkSoft,
                        )
                    }
                }
                Text(
                    text = "Изменить",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.blue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showShelfEditor = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cols = if (maxWidth >= 600.dp) 5 else 3
                val items: List<SchoolSubject?> = shelfSubjects + listOf(null)
                val rows = items.chunked(cols)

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
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onOpenSubject(subj) },
                                        horizontalAlignment = Alignment.Start,
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        TextbookCover(
                                            subject = subj,
                                            book = book,
                                            grade = grade,
                                            experimental = experimental,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Text(
                                            text = subj.shortTitle,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                            color = mc.ink,
                                            maxLines = 1,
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
                                    // Плитка «+ Добавить»
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { showShelfEditor = true },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(0.72f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(mc.surfaceAlt)
                                                .border(2.dp, mc.border, RoundedCornerShape(12.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(mc.blueSoft),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_plus),
                                                        contentDescription = "Добавить предмет",
                                                        tint = mc.blue,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                                Text(
                                                    text = "Добавить",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = mc.blue,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Предмет",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = mc.inkSoft,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = "27 всего",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.inkSoft,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            repeat(cols - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 4. Повторение карточек (только если есть карточки к повторению)
            if (dueCards > 0) {
                ChunkyCard(
                    onClick = onOpenReview,
                    backgroundColor = mc.orangeSoft,
                    borderColor = mc.orange.copy(alpha = 0.55f),
                    edgeColor = mc.orangeEdge.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(mc.orange),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_cards),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            text = "Повторить карточки · $dueCards",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = mc.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron),
                            contentDescription = null,
                            tint = mc.orangeEdge,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (showShelfEditor) {
        ShelfEditorSheet(
            grade = grade,
            selected = shelfSubjects.map { it.id }.toSet(),
            onSave = { nextIds ->
                host.programs.setShelf(nextIds, grade)
                showShelfEditor = false
            },
            onDismiss = { showShelfEditor = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfEditorSheet(
    grade: Int,
    selected: Set<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val mc = MassColors.current
    var picked by remember(selected) { mutableStateOf(selected) }
    val gradeSubjects = remember(grade) { SchoolSubject.forGrade(grade) }
    val otherSubjects = remember(gradeSubjects) {
        SchoolSubject.entries.filterNot { it in gradeSubjects }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = mc.bg,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Предметы на полке",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                )
                Text(
                    text = "${picked.size} выбр.",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = mc.blue,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Для ${ProgramRepo.gradeFullLabel(grade)}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = mc.inkSoft,
                )
                gradeSubjects.forEach { subj ->
                    ShelfSubjectToggleRow(
                        subject = subj,
                        checked = subj.id in picked,
                        onToggle = {
                            picked = if (subj.id in picked) {
                                if (picked.size > 1) picked - subj.id else picked
                            } else {
                                picked + subj.id
                            }
                        },
                    )
                }

                if (otherSubjects.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Другие предметы",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = mc.inkSoft,
                    )
                    otherSubjects.forEach { subj ->
                        ShelfSubjectToggleRow(
                            subject = subj,
                            checked = subj.id in picked,
                            onToggle = {
                                picked = if (subj.id in picked) {
                                    if (picked.size > 1) picked - subj.id else picked
                                } else {
                                    picked + subj.id
                                }
                            },
                        )
                    }
                }
            }

            ChunkyButton(
                text = "Сохранить полку",
                onClick = {
                    val ordered = SchoolSubject.entries.map { it.id }.filter { it in picked }
                    onSave(ordered)
                },
                modifier = Modifier.fillMaxWidth(),
                color = mc.green,
                edgeColor = mc.greenEdge,
                icon = R.drawable.ic_check,
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ShelfSubjectToggleRow(
    subject: SchoolSubject,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (checked) mc.blueSoft else mc.surface)
            .border(2.dp, if (checked) mc.blue else mc.border, shape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SubjectStyle.color(subject)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = SubjectStyle.glyph(subject),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                color = Color.White,
                maxLines = 1,
            )
        }
        Text(
            text = subject.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = mc.ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (checked) mc.blue else mc.surfaceAlt)
                .border(2.dp, if (checked) mc.blue else mc.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
