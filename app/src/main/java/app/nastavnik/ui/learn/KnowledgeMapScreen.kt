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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import app.nastavnik.ui.Segmented
import app.nastavnik.ui.SoftButton
import app.nastavnik.ui.glass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Персональная карта знаний:
 * - Верхняя сводка с кольцом 88dp, счётчиком проверенных тем и шкалой MasteryBar;
 * - Секции с сортировкой (сначала проверенные: Пробел → В процессе → Освоено, затем непроверенные);
 * - Компактные строки с кольцом 32dp и коротким текстом статуса (без шумных длинных полос и пилюль);
 * - Детальный bottom sheet с кольцом 64dp, блокерами (GapTracer) и частыми ошибками.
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
    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()
    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val now = remember(states) { System.currentTimeMillis() }

    var showAll by remember { mutableStateOf(grade == 0 || grade == 13) }
    var selectedTopic by remember { mutableStateOf<Topic?>(null) }

    val visibleTopics = remember(showAll, grade) {
        if (showAll) Curriculum.topics else Curriculum.forGrade(grade)
    }

    val testedStates = remember(visibleTopics, states) {
        visibleTopics.mapNotNull { t -> states[t.id]?.takeIf { it.attempts > 0 } }
    }
    val overallP = remember(testedStates, now) {
        if (testedStates.isEmpty()) 0f
        else testedStates.map { Mastery.decayed(it, now) }.average().toFloat()
    }
    val masteredCount = visibleTopics.count { Mastery.status(states[it.id], now) == TopicStatus.MASTERED }
    val learningCount = visibleTopics.count { Mastery.status(states[it.id], now) == TopicStatus.LEARNING }
    val gapCount = visibleTopics.count { Mastery.status(states[it.id], now) == TopicStatus.GAP }
    val unknownCount = (visibleTopics.size - masteredCount - learningCount - gapCount).coerceAtLeast(0)

    val bySection = remember(visibleTopics, states, now) {
        Section.entries.mapNotNull { sec ->
            val list = visibleTopics
                .filter { it.section == sec }
                .sortedWith(
                    compareBy<Topic> { statusSortKey(Mastery.status(states[it.id], now)) }
                        .thenBy { states[it.id]?.let { st -> Mastery.decayed(st, now) } ?: 1.0 },
                )
            if (list.isEmpty()) null else sec to list
        }
    }

    ScreenScaffold(title = "Карта знаний", onBack = onBack) {
        // Единая шапка с кольцом 88dp, шкалой MasteryBar и фильтром класса
        Column(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(26.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                val pct = (overallP * 100).roundToInt()
                ProgressRing(
                    progress = overallP,
                    size = 88.dp,
                    stroke = 9.dp,
                    color = if (overallP >= 0.75f) Brand.Ok else Brand.Accent,
                ) {
                    Text(
                        if (testedStates.isEmpty()) "—" else "$pct%",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Проверено ${testedStates.size} из ${visibleTopics.size} тем",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        when {
                            testedStates.isEmpty() -> "Начни с тренировки или мини-проверки — карта заполнится сама."
                            gapCount > 0 -> "Фокус на пробелах — они показаны первыми в каждом разделе."
                            else -> "Пробелов нет — отличный темп!"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            MasteryBar(mastered = masteredCount, learning = learningCount, gaps = gapCount, unknown = unknownCount)
        }

        if (grade in 5..12) {
            val gradeLabel = if (grade == 12) "Программа вуза" else "$grade класс"
            Segmented(
                options = listOf(false to gradeLabel, true to "Все темы"),
                selected = showAll,
                onSelect = { showAll = it },
            )
        }

        // Разделы программы
        bySection.forEach { (section, list) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(section.title)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glass(RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    list.forEachIndexed { idx, topic ->
                        if (idx > 0) HorizontalDivider(color = Brand.Line)
                        TopicMapRow(
                            topic = topic,
                            state = states[topic.id],
                            now = now,
                            onClick = { selectedTopic = topic },
                        )
                    }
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
            val tested = st != null && st.attempts > 0
            val pVal = if (tested) Mastery.decayed(st!!, now).toFloat() else 0f
            val pct = (pVal * 100).roundToInt()
            val blockers = remember(topic.id, states) { GapTracer.blockers(topic.id, states, now) }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Заголовок темы + кольцо 64dp
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ProgressRing(
                        progress = pVal,
                        size = 64.dp,
                        stroke = 6.5.dp,
                        color = if (tested) topicStatusColor(status) else Brand.Line,
                    ) {
                        Text(
                            if (tested) "$pct%" else "—",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (tested) topicStatusColor(status) else Brand.InkSoft,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(topic.title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold))
                        Text(
                            buildString {
                                append(topic.section.title)
                                append(" · ")
                                append(gradeRangeText(topic.grades))
                                if (tested) {
                                    val dateStr = SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date(st!!.lastAt))
                                    append(" · ${st.correct}/${st.attempts} · $dateStr")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Трассировка пробелов: «Чтобы понять X, сначала закрепи Y»
                if (blockers.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brand.ErrorSoft)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "Чтобы понять эту тему, сначала закрепи:",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Brand.Error,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            blockers.forEach { blocker ->
                                Row(
                                    Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brand.Glass)
                                        .clickable { selectedTopic = blocker }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(blocker.title, style = MaterialTheme.typography.labelLarge)
                                    Icon(painterResource(R.drawable.ic_arrow), contentDescription = null, tint = Brand.Error, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }

                // Предпосылки
                if (topic.prereqs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("На что опирается тема", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        topic.prereqs.mapNotNull { Curriculum.get(it) }.forEach { pre ->
                            val preStatus = Mastery.status(states[pre.id], now)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedTopic = pre }
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(pre.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    preStatus.shortLabel(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = topicStatusColor(preStatus),
                                )
                            }
                        }
                    }
                }

                // Частые ошибки в теме
                if (mcStats.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Частые ошибки в этой теме", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        mcStats.take(3).forEach { (mc, count) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(Brand.Error))
                                Text("${mc.title} (${count}×)", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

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
                    if (aiReady) {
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
                    } else if (topic.generators.isEmpty()) {
                        Text(
                            "Тренажёр по этой теме скоро появится. Пока можно закрепить темы, на которые она опирается.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicMapRow(
    topic: Topic,
    state: TopicState?,
    now: Long,
    onClick: () -> Unit,
) {
    val status = Mastery.status(state, now)
    val tested = state != null && state.attempts > 0
    val pVal = if (tested) Mastery.decayed(state!!, now).toFloat() else 0f
    val statusColor = topicStatusColor(status)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProgressRing(
            progress = pVal,
            size = 34.dp,
            stroke = 3.5.dp,
            color = if (tested) statusColor else Brand.Line,
        ) {
            Text(
                if (tested) "${(pVal * 100).roundToInt()}" else "—",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (tested) MaterialTheme.colorScheme.onSurface else Brand.InkSoft,
            )
        }
        Text(
            topic.title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            status.shortLabel(),
            style = MaterialTheme.typography.labelMedium,
            color = statusColor,
            maxLines = 1,
        )
    }
}

private fun statusSortKey(status: TopicStatus): Int = when (status) {
    TopicStatus.GAP -> 0
    TopicStatus.LEARNING -> 1
    TopicStatus.MASTERED -> 2
    TopicStatus.NO_DATA -> 3
}

private fun gradeRangeText(range: IntRange): String = when {
    range.first == 12 -> "Вуз"
    range.last == 12 -> "${range.first} кл – вуз"
    range.first == range.last -> "${range.first} класс"
    else -> "${range.first}–${range.last} классы"
}
