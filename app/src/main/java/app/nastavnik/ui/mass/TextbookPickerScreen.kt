package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.withContext

/**
 * Экран выбора учебника по предмету из полного каталога ФПУ (1 140+ учебников) с поиском,
 * фильтром по классу, обложками и разделом «Адаптированные (ОВЗ)».
 */
@Composable
fun TextbookPickerScreen(
    subject: SchoolSubject,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val prog = remember(progState, subject, grade) { host.programs.programFor(subject, grade) }
    val currentBookId = if (prog.mode == ProgramMode.TEXTBOOK) prog.catalogBookId else ""

    var query by rememberSaveable { mutableStateOf("") }
    var filterByGrade by rememberSaveable(grade) { mutableStateOf(grade in 1..11) }
    var showAdaptive by rememberSaveable { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    var results by remember(subject, grade, filterByGrade) {
        val gradeArg = if (filterByGrade && grade in 1..11) grade else null
        mutableStateOf(ProgramCatalog.search(query = "", subject = subject, grade = gradeArg))
    }
    LaunchedEffect(subject, grade, query, filterByGrade) {
        if (query.isNotBlank()) delay(150L)
        val gradeArg = if (filterByGrade && grade in 1..11) grade else null
        results = withContext(Dispatchers.Default) {
            ProgramCatalog.search(query = query, subject = subject, grade = gradeArg)
        }
    }

    val currentFpu = remember(results) { results.filter { it.inCurrentFpu && !it.adaptive } }
    val legacyFpu = remember(results) { results.filter { !it.inCurrentFpu && !it.adaptive } }
    val adaptiveBooks = remember(results) { results.filter { it.adaptive } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MassTopBar(
                title = "Учебник · ${subject.shortTitle}",
                onBack = onBack,
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Автор, название или номер ФПУ…") },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = mc.inkSoft,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Очистить",
                            tint = mc.inkSoft,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { query = "" },
                        )
                    }
                },
            )

            if (grade in 1..11) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChipPill(
                        label = "$grade класс",
                        selected = filterByGrade,
                        onClick = { filterByGrade = true },
                    )
                    FilterChipPill(
                        label = "Все классы",
                        selected = !filterByGrade,
                        onClick = { filterByGrade = false },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 840.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (currentFpu.isEmpty() && legacyFpu.isEmpty() && adaptiveBooks.isEmpty()) {
                item {
                    ChunkyCard(contentPadding = PaddingValues(18.dp)) {
                        Text(
                            text = "Ничего не нашлось",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = mc.ink,
                        )
                        Text(
                            text = "Попробуй переключить на «Все классы», упростить запрос или выбрать «Учусь по своей программе» ниже.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                        )
                    }
                }
            }

            if (currentFpu.isNotEmpty()) {
                item {
                    SectionLabel("Сейчас в ФПУ · ${currentFpu.size}")
                }
                items(currentFpu, key = { it.id }) { book ->
                    TextbookRow(
                        book = book,
                        selected = book.id == currentBookId,
                        onClick = {
                            host.programs.selectTextbook(subject, book.id)
                            onBack()
                        },
                    )
                }
            }

            if (legacyFpu.isNotEmpty()) {
                item {
                    SectionLabel("Ранее в ФПУ (ещё используются) · ${legacyFpu.size}")
                }
                items(legacyFpu, key = { it.id }) { book ->
                    TextbookRow(
                        book = book,
                        selected = book.id == currentBookId,
                        onClick = {
                            host.programs.selectTextbook(subject, book.id)
                            onBack()
                        },
                    )
                }
            }

            if (adaptiveBooks.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(mc.surfaceAlt)
                            .clickable { showAdaptive = !showAdaptive }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Адаптированные (ОВЗ) · ${adaptiveBooks.size}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = mc.inkSoft,
                        )
                        Text(
                            text = if (showAdaptive) "Скрыть" else "Показать",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = mc.blue,
                        )
                    }
                }
                if (showAdaptive) {
                    items(adaptiveBooks, key = { it.id }) { book ->
                        TextbookRow(
                            book = book,
                            selected = book.id == currentBookId,
                            onClick = {
                                host.programs.selectTextbook(subject, book.id)
                                onBack()
                            },
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 2.dp, color = mc.border)
        Box(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxWidth()
                .background(mc.surface)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            ChunkyButton(
                text = "Учусь по своей программе",
                onClick = { showCustomDialog = true },
                modifier = Modifier.fillMaxWidth(),
                style = ChunkyStyle.Outline,
                color = mc.border,
                textColor = mc.ink,
                minHeight = 48.dp,
            )
        }
    }

    if (showCustomDialog) {
        var customInput by remember(prog.customTitle) { mutableStateOf(prog.customTitle) }
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            title = { Text("Своя программа по «${subject.shortTitle}»") },
            text = {
                OutlinedTextField(
                    value = customInput,
                    onValueChange = { customInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Название курса или учителя (необязательно)") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        host.programs.setExperimental(subject, customInput)
                        showCustomDialog = false
                        onBack()
                    },
                ) { Text("Выбрать") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val mc = MassColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) mc.blue else mc.surfaceAlt)
            .border(2.dp, if (selected) mc.blue else mc.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = if (selected) Color.White else mc.ink,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    val mc = MassColors.current
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
        color = mc.inkSoft,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
    )
}

@Composable
private fun TextbookRow(
    book: CatalogTextbook,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val mc = MassColors.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) mc.greenSoft else mc.surface)
            .border(2.dp, if (selected) mc.green else mc.border, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextbookCover(
            subject = book.subject,
            book = book,
            grade = book.gradeFrom,
            compact = true,
            useUserCover = false,
            modifier = Modifier.width(48.dp),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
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
            val meta = buildList {
                add(book.gradeLabel)
                if (book.publisher.isNotBlank()) add(book.publisher)
                if (book.level.isNotBlank()) add(book.level)
                if (book.language.isNotBlank()) add(book.language)
            }.joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = mc.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(mc.green),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = "Выбран",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
