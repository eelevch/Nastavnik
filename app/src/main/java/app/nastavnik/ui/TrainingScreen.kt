package app.nastavnik.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.study.Exam
import app.nastavnik.study.ExamPlan
import app.nastavnik.study.ruPlural
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Самостоятельный экран «Экзамены» с обратным отсчётом до ближайших экзаменов. */
@Composable
fun ExamsScreen(onBack: () -> Unit) {
    ScreenScaffold(title = "Экзамены", onBack = onBack) {
        ExamsTab()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamsTab() {
    val context = LocalContext.current
    val study = context.app.study
    var exams by remember { mutableStateOf(study.exams()) }
    var subject by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val fmt = remember { SimpleDateFormat("d MMMM, EEEE", Locale.forLanguageTag("ru")) }

    if (picking) {
        val todayUtc = remember { utcMidnight(now) }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.let { utcMidnight(it) } ?: (todayUtc + 14 * DAY),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = localMorning(it) }
                    picking = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Отмена") } },
        ) { DatePicker(state) }
    }

    SectionCard("Новый экзамен") {
        AppTextField(subject, { subject = it }, "Предмет", placeholder = "Например: Математический анализ")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton(date?.let { fmt.format(Date(it)) } ?: "Выбрать дату", Modifier.weight(1f), icon = R.drawable.ic_calendar) { picking = true }
            InkButton("Добавить", enabled = subject.isNotBlank() && date != null) {
                val list = exams + Exam(subject.trim(), date!!)
                study.saveExams(list)
                exams = study.exams()
                subject = ""
                date = null
            }
        }
        Text(
            "Карточки по этому предмету будут повторяться не позже, чем накануне экзамена, — к нему всё будет в голове.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val upcoming = exams.filter { it.at + DAY > now }
    if (upcoming.isEmpty()) {
        Column(
            Modifier
                .fillMaxWidth()
                .enter().glass()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Пока нет экзаменов", style = MaterialTheme.typography.titleMedium)
            Text(
                "Добавь предмет и дату — на главном экране появится обратный отсчёт, а повторение подстроится под дату.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    upcoming.forEach { e ->
        val days = ExamPlan.daysLeft(e.at, now)
        Row(
            Modifier
                .fillMaxWidth()
                .enter().glass()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                Modifier
                    .width(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (days <= 3) Brand.ErrorSoft else Brand.Ink.copy(alpha = 0.06f))
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(days.toString(), style = MaterialTheme.typography.titleLarge, color = if (days <= 3) Brand.Error else MaterialTheme.colorScheme.onSurface)
                Text(ruPlural(days, "день", "дня", "дней"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(e.subject, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                Text(if (days == 0) "Сегодня. Удачи!" else fmt.format(Date(e.at)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable {
                        study.saveExams(exams - e)
                        exams = study.exams()
                    }
                    .semantics { contentDescription = "Удалить экзамен" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_trash), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private const val DAY = 24 * 60 * 60 * 1000L

/** Полночь по UTC того же календарного дня — так DatePicker хранит даты. */
private fun utcMidnight(local: Long): Long {
    val l = Calendar.getInstance().apply { timeInMillis = local }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Выбранный день в местном времени, 9 утра — обычное время экзамена. */
private fun localMorning(utc: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
    return Calendar.getInstance().apply {
        clear()
        set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 9, 0)
    }.timeInMillis
}

/** Формулы — через KaTeX (WebView), обычный текст — обычным Text: так экран не тормозит от десятка WebView. */
@Composable
fun MathText(text: String, sizePx: Int = 16) {
    if (text.contains('$') || text.contains('\\')) {
        RichText(text, sizePx = sizePx)
    } else {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = sizePx.sp, lineHeight = (sizePx * 1.4f).sp),
        )
    }
}
