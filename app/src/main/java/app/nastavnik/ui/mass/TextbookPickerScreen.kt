package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.learn.ProgramMode
import app.nastavnik.program.CatalogTextbook
import app.nastavnik.program.ProgramCatalog
import app.nastavnik.program.SchoolSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Выбор учебника ФПУ по предмету («Тихая полка»):
 * поиск с кнопкой очистки 48.dp, debounce 150 мс на `Dispatchers.Default`,
 * переключатель «Показать другие классы» (закрепляет выбранный учебник) и миниатюры обложек 48×64.dp.
 */
@Composable
fun TextbookPickerScreen(
    subject: SchoolSubject,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val prog = remember(progState, subject, grade) { host.programs.programFor(subject, grade) }
    val currentBookId = if (prog.mode == ProgramMode.TEXTBOOK) prog.catalogBookId else ""

    var query by rememberSaveable { mutableStateOf("") }
    var showOtherGrades by rememberSaveable(grade) { mutableStateOf(grade !in 1..11) }
    var showAdaptive by rememberSaveable { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    var results by remember(subject, grade, showOtherGrades) {
        val gradeArg = if (!showOtherGrades && grade in 1..11) grade else null
        mutableStateOf(ProgramCatalog.search(query = "", subject = subject, grade = gradeArg))
    }
    LaunchedEffect(subject, grade, query, showOtherGrades) {
        if (query.isNotBlank()) delay(150L)
        val gradeArg = if (!showOtherGrades && grade in 1..11) grade else null
        results = withContext(Dispatchers.Default) {
            ProgramCatalog.search(query = query, subject = subject, grade = gradeArg)
        }
    }

    val visibleBooks = remember(results, showAdaptive) {
        if (showAdaptive) results else results.filter { !it.adaptive }
    }
    val adaptiveCount = remember(results) { results.count { it.adaptive } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MassTopBar(
                title = "Учебник · ${SubjectStyle.shelfTitle(subject)}",
                onBack = onBack,
            )

            MassTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Автор, название или издательство…",
                leadingIcon = R.drawable.ic_search,
                onClear = { query = "" },
            )

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (grade in 1..11) {
                    MassChip(
                        text = "Показать другие классы",
                        selected = showOtherGrades,
                        onClick = { showOtherGrades = !showOtherGrades },
                    )
                }
                if (adaptiveCount > 0) {
                    MassChip(
                        text = "Адаптированные ($adaptiveCount)",
                        selected = showAdaptive,
                        onClick = { showAdaptive = !showAdaptive },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (visibleBooks.isEmpty()) {
                item("empty") {
                    MassEmptyState(
                        icon = R.drawable.ic_book,
                        title = "Учебник не найден",
                        body = if (!showOtherGrades && grade in 1..11) {
                            "Попробуй включить «Показать другие классы» или выбрать обучение по своим конспектам."
                        } else {
                            "Проверь фамилию автора или включи обучение по своим конспектам."
                        },
                        actionText = if (!showOtherGrades && grade in 1..11) "Показать другие классы" else "Своя программа",
                        onAction = {
                            if (!showOtherGrades && grade in 1..11) showOtherGrades = true else showCustomDialog = true
                        },
                    )
                }
            } else {
                items(visibleBooks, key = { it.id }) { book ->
                    TextbookPickerRow(
                        book = book,
                        grade = grade,
                        selected = book.id == currentBookId && prog.mode == ProgramMode.TEXTBOOK,
                        onSelect = {
                            host.appScope.launch(Dispatchers.IO) {
                                host.programs.selectTextbook(subject, book.id)
                            }
                            onBack()
                        },
                    )
                }
            }

            item("custom_program") {
                Spacer(Modifier.height(6.dp))
                MassListRow(
                    title = "Учусь без учебника из ФПУ (своя программа)",
                    subtitle = if (prog.mode == ProgramMode.EXPERIMENTAL) {
                        prog.customTitle.ifBlank { "Активна своя программа" }
                    } else {
                        "Лицейский курс, распечатки учителя и фото конспектов"
                    },
                    icon = R.drawable.ic_pen,
                    onClick = { showCustomDialog = true },
                )
                Spacer(Modifier.navigationBarsPadding().height(20.dp))
            }
        }
    }

    if (showCustomDialog) {
        var customDraft by remember(prog.customTitle) { mutableStateOf(prog.customTitle) }
        MassDialog(
            onDismiss = { showCustomDialog = false },
            title = "Своя программа · ${SubjectStyle.shelfTitle(subject)}",
            bodyContent = {
                MassTextField(
                    value = customDraft,
                    onValueChange = { customDraft = it },
                    placeholder = "Например: Авторский курс / конспекты",
                    onClear = { customDraft = "" },
                )
            },
            confirmText = "Сохранить",
            onConfirm = {
                host.appScope.launch(Dispatchers.IO) {
                    host.programs.setExperimental(subject, customDraft)
                }
                showCustomDialog = false
                onBack()
            },
        )
    }
}

@Composable
private fun TextbookPickerRow(
    book: CatalogTextbook,
    grade: Int,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(12.dp)
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) mc.accentSoft else mc.surface)
            .border(1.dp, if (selected) mc.accent else mc.line, shape)
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextbookCover(
            subject = book.subject,
            book = book,
            grade = grade,
            compact = true,
            useUserCover = false,
            modifier = Modifier
                .width(48.dp)
                .height(64.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall,
                color = mc.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.authors.isNotBlank()) {
                Text(
                    text = book.authors,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val metaParts = buildList {
                add(book.publisher)
                add(book.gradeLabel)
                if (book.inCurrentFpu) add("ФПУ") else add("прошлые издания")
                if (book.level == "углублённый") add("углубл.")
            }
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = mc.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = "Выбрано",
                tint = mc.accentText,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
