package app.nastavnik.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.GapTracer
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.Section
import app.nastavnik.learn.Topic
import app.nastavnik.learn.TopicState
import app.nastavnik.learn.TopicStatus
import app.nastavnik.math.Misconception
import app.nastavnik.ui.Brand
import app.nastavnik.ui.InkButton
import app.nastavnik.ui.ScreenScaffold
import app.nastavnik.ui.SectionCard
import app.nastavnik.ui.Segmented
import app.nastavnik.ui.SoftButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Персональная карта знаний: разделы программы, статус и прогресс каждой темы,
 * трассировка пробелов «Чтобы понять X, сначала закрепи Y» и статистика ошибок мышления.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun KnowledgeMapScreen(
    onBack: () -> Unit,
    onPracticeTopic: (String) -> Unit,
    onAskMentor: (Topic) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val grade = remember { host.settings.learnerGrade() }
    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val now = remember(states) { System.currentTimeMillis() }

    var showAll by remember { mutableStateOf(grade == 0 || grade == 13) }
    var selectedTopic by remember { mutableStateOf<Topic?>(null) }

    val visibleTopics = remember(showAll, grade) {
        if (showAll) Curriculum.topics else Curriculum.forGrade(grade)
    }
    val bySection = remember(visibleTopics) {
        Section.entries.mapNotNull { sec ->
            val list = visibleTopics.filter { it.section == sec }
            if (list.isEmpty()) null else sec to list
        }
    }

    val masteredCount = visibleTopics.count { Mastery.status(states[it.id], now) == TopicStatus.MASTERED }
    val learningCount = visibleTopics.count { Mastery.status(states[it.id], now) == TopicStatus.LEARNING }
    val gapCount = visibleTopics.count { Mastery.status(states[it.id], now) == TopicStatus.GAP }

    ScreenScaffold(title = "Карта знаний", onBack = onBack) {
        if (grade in 5..12) {
            val gradeLabel = if (grade == 12) "Программа вуза" else "$grade класс"
            Segmented(
                options = listOf(false to gradeLabel, true to "Все темы"),
                selected = showAll,
                onSelect = { showAll = it },
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ResultStatChip("Освоено", masteredCount, Brand.Ok, Brand.OkSoft, Modifier.weight(1f))
            ResultStatChip("В процессе", learningCount, Brand.Theory, Brand.TheorySoft, Modifier.weight(1f))
            ResultStatChip("Пробелы", gapCount, Brand.Error, Brand.ErrorSoft, Modifier.weight(1f))
        }

        bySection.forEach { (section, list) ->
            SectionCard(section.title) {
                list.forEachIndexed { idx, topic ->
                    if (idx > 0) HorizontalDivider(color = Brand.Line)
                    TopicRow(
                        topic = topic,
                        state = states[topic.id],
                        now = now,
                        onClick = { selectedTopic = topic },
                    )
                }
            }
        }
    }

    selectedTopic?.let { topic ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var mcStats by remember(topic.id) { mutableStateOf<List<Pair<Misconception, Int>>>(emptyList()) }
        LaunchedEffect(topic.id) {
            mcStats = host.learning.misconceptionStats(topic.id)
        }

        ModalBottomSheet(
            onDismissRequest = { selectedTopic = null },
            sheetState = sheetState,
            containerColor = Brand.Paper,
        ) {
            val st = states[topic.id]
            val status = Mastery.status(st, now)
            val pVal = if (st != null && st.attempts > 0) Mastery.decayed(st, now) else 0.0
            val blockers = remember(topic.id, states) { GapTracer.blockers(topic.id, states, now) }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(topic.title, style = MaterialTheme.typography.headlineSmall)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatusBadge(status)
                    Text(
                        "${topic.section.title} · ${gradeRangeText(topic.grades)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Метрики освоения
                if (st != null && st.attempts > 0) {
                    val pct = (pVal * 100).roundToInt()
                    val dateStr = remember(st.lastAt) {
                        SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date(st.lastAt))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Уверенность: $pct% · Верно ${st.correct} из ${st.attempts} · Последняя практика: $dateStr",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        LinearProgressIndicator(
                            progress = { pVal.toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                            color = statusColor(status),
                            trackColor = Brand.Line,
                        )
                    }
                } else {
                    Text(
                        "Эта тема ещё не проверялась. Решите несколько задач, чтобы оценить уровень.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Трассировка пробелов: «Чтобы понять X, сначала закрепи Y»
                if (blockers.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brand.ErrorSoft)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "Чтобы понять эту тему, сначала закрепи:",
                            style = MaterialTheme.typography.titleSmall,
                            color = Brand.Error,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            blockers.forEach { blocker ->
                                Box(
                                    Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Brand.Glass)
                                        .clickable { selectedTopic = blocker }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(blocker.title, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                // Предпосылки темы
                if (topic.prereqs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("На что опирается тема:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        topic.prereqs.mapNotNull { Curriculum.get(it) }.forEach { pre ->
                            val preStatus = Mastery.status(states[pre.id], now)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedTopic = pre }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(pre.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                StatusBadge(preStatus)
                            }
                        }
                    }
                }

                // Частые ошибки мышления по этой теме
                if (mcStats.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Твои частые ошибки в теме:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        mcStats.take(3).forEach { (mc, count) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(painterResource(R.drawable.ic_bulb), contentDescription = null, tint = Brand.Error, modifier = Modifier.size(16.dp))
                                Text("${mc.title} (${count}×)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                // Действия
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (topic.generators.isNotEmpty()) {
                        InkButton(
                            text = "Тренировать тему",
                            modifier = Modifier.fillMaxWidth(),
                            icon = R.drawable.ic_target,
                            onClick = {
                                val id = topic.id
                                selectedTopic = null
                                onPracticeTopic(id)
                            },
                        )
                    }
                    SoftButton(
                        text = "Спросить наставника",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_notebook,
                        onClick = {
                            val t = topic
                            selectedTopic = null
                            onAskMentor(t)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicRow(
    topic: Topic,
    state: TopicState?,
    now: Long,
    onClick: () -> Unit,
) {
    val status = Mastery.status(state, now)
    val pVal = if (state != null && state.attempts > 0) Mastery.decayed(state, now).toFloat() else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                topic.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            StatusBadge(status)
        }
        if (state != null && state.attempts > 0) {
            LinearProgressIndicator(
                progress = { pVal.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = statusColor(status),
                trackColor = Brand.Line,
            )
        }
    }
}

@Composable
internal fun StatusBadge(status: TopicStatus) {
    val fg = statusColor(status)
    val bg = when (status) {
        TopicStatus.MASTERED -> Brand.OkSoft
        TopicStatus.LEARNING -> Brand.TheorySoft
        TopicStatus.GAP -> Brand.ErrorSoft
        TopicStatus.NO_DATA -> Brand.Ink.copy(alpha = 0.06f)
    }
    val icon = when (status) {
        TopicStatus.MASTERED -> R.drawable.ic_check
        TopicStatus.LEARNING -> R.drawable.ic_target
        TopicStatus.GAP -> R.drawable.ic_bulb
        TopicStatus.NO_DATA -> R.drawable.ic_book
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        Text(status.label, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
    }
}

private fun statusColor(status: TopicStatus): Color = when (status) {
    TopicStatus.MASTERED -> Brand.Ok
    TopicStatus.LEARNING -> Brand.Theory
    TopicStatus.GAP -> Brand.Error
    TopicStatus.NO_DATA -> Brand.InkSoft
}

private fun gradeRangeText(range: IntRange): String = when {
    range.first == 12 -> "Вуз"
    range.last == 12 -> "${range.first} кл – вуз"
    range.first == range.last -> "${range.first} класс"
    else -> "${range.first}–${range.last} классы"
}
