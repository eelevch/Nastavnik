package app.nastavnik.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.learn.Curriculum
import app.nastavnik.learn.GapTracer
import app.nastavnik.learn.Mastery
import app.nastavnik.learn.Section
import app.nastavnik.learn.Topic
import app.nastavnik.learn.TopicState
import app.nastavnik.learn.TopicStatus
import app.nastavnik.math.Misconception
import app.nastavnik.ui.mass.MassButton
import app.nastavnik.ui.mass.MassButtonKind
import app.nastavnik.ui.mass.MassCard
import app.nastavnik.ui.mass.MassChip
import app.nastavnik.ui.mass.MassColors
import app.nastavnik.ui.mass.MassGroupCard
import app.nastavnik.ui.mass.MassScaffold
import app.nastavnik.ui.mass.MassSectionHeader
import app.nastavnik.ui.mass.MassSheet
import app.nastavnik.ui.mass.MassTopBar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Персональная карта знаний по математике в эстетике «Тихая полка»:
 * - Верхняя сводка с кольцом прогресса, счётчиком проверенных тем и шкалой MasteryBar;
 * - Секции с сортировкой (Пробел → В процессе → Освоено → Не проверено);
 * - Детальный шит темы с кольцом, трассировкой пробелов (GapTracer) и частыми ошибками.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KnowledgeMapScreen(
    onBack: () -> Unit,
    onPracticeTopic: (String) -> Unit,
    onAskMentor: (Topic) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val mc = MassColors.current
    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()
    val states by remember { host.learning.observeStates() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val now = remember(states) { System.currentTimeMillis() }

    var showAll by remember(grade) { mutableStateOf(grade == 13) }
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

    MassScaffold(
        topBar = {
            MassTopBar(
                title = "Карта знаний",
                subtitle = "Математика · проверенные темы и пробелы",
                onBack = onBack,
            )
        },
    ) {
        MassCard(contentPadding = PaddingValues(18.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val pct = (overallP * 100).roundToInt()
                ProgressRing(
                    progress = overallP,
                    size = 80.dp,
                    stroke = 7.dp,
                    color = if (overallP >= 0.75f) mc.success else mc.accent,
                ) {
                    Text(
                        if (testedStates.isEmpty()) "—" else "$pct%",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = mc.ink,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Проверено ${testedStates.size} из ${visibleTopics.size} тем",
                        style = MaterialTheme.typography.titleMedium,
                        color = mc.ink,
                    )
                    Text(
                        when {
                            testedStates.isEmpty() -> "Реши несколько задач или пройди мини-проверку — карта заполнится автоматически."
                            gapCount > 0 -> "Темы с пробелами подняты вверх каждого раздела."
                            else -> "Пробелов не найдено — хороший темп!"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.inkSoft,
                    )
                }
            }
            MasteryBar(
                mastered = masteredCount,
                learning = learningCount,
                gaps = gapCount,
                unknown = unknownCount,
            )
        }

        if (grade in 1..4) {
            Text(
                text = "Показаны базовые темы школьного курса математики (начиная с 5 класса).",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
        } else if (grade in 5..12) {
            val gradeLabel = if (grade == 12) "Программа вуза" else "$grade класс"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MassChip(
                    text = gradeLabel,
                    selected = !showAll,
                    onClick = { showAll = false },
                )
                MassChip(
                    text = "Все темы",
                    selected = showAll,
                    onClick = { showAll = true },
                )
            }
        }

        bySection.forEach { (section, list) ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MassSectionHeader(
                    title = section.title,
                    badge = "${list.size}",
                )
                MassGroupCard {
                    list.forEachIndexed { idx, topic ->
                        if (idx > 0) HorizontalDivider(thickness = 1.dp, color = mc.line)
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
        var mcStats by remember(topic.id) { mutableStateOf<List<Pair<Misconception, Int>>>(emptyList()) }
        LaunchedEffect(topic.id) {
            mcStats = host.learning.misconceptionStats(topic.id)
        }

        MassSheet(onDismiss = { selectedTopic = null }) {
            val st = states[topic.id]
            val status = Mastery.status(st, now)
            val tested = st != null && st.attempts > 0
            val pVal = if (tested) Mastery.decayed(st!!, now).toFloat() else 0f
            val pct = (pVal * 100).roundToInt()
            val blockers = remember(topic.id, states) { GapTracer.blockers(topic.id, states, now) }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ProgressRing(
                    progress = pVal,
                    size = 64.dp,
                    stroke = 6.dp,
                    color = if (tested) topicStatusColor(status) else mc.line,
                ) {
                    Text(
                        if (tested) "$pct%" else "—",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (tested) topicStatusColor(status) else mc.inkMuted,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        topic.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = mc.ink,
                    )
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
                        color = mc.inkSoft,
                    )
                }
            }

            if (blockers.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(mc.dangerSoft)
                        .border(1.dp, mc.danger.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Чтобы понять эту тему, сначала закрепи:",
                        style = MaterialTheme.typography.titleSmall,
                        color = mc.danger,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        blockers.forEach { blocker ->
                            Row(
                                Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(mc.surface)
                                    .border(1.dp, mc.line, RoundedCornerShape(12.dp))
                                    .clickable { selectedTopic = blocker }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(blocker.title, style = MaterialTheme.typography.labelLarge, color = mc.ink)
                                Icon(painterResource(R.drawable.ic_arrow), contentDescription = null, tint = mc.danger, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }

            if (topic.prereqs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("На что опирается тема", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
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
                            Text(pre.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = mc.ink)
                            Text(
                                preStatus.shortLabel(),
                                style = MaterialTheme.typography.labelMedium,
                                color = topicStatusColor(preStatus),
                            )
                        }
                    }
                }
            }

            if (mcStats.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Частые ошибки в этой теме", style = MaterialTheme.typography.labelLarge, color = mc.inkSoft)
                    mcStats.take(3).forEach { (mis, count) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(mc.danger))
                            Text("${mis.title} (${count}×)", style = MaterialTheme.typography.bodySmall, color = mc.ink)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (topic.generators.isNotEmpty()) {
                    MassButton(
                        text = "Тренировать тему",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_target,
                        kind = MassButtonKind.Primary,
                        onClick = {
                            val id = topic.id
                            selectedTopic = null
                            onPracticeTopic(id)
                        },
                    )
                }
                if (aiReady) {
                    MassButton(
                        text = "Спросить наставника",
                        modifier = Modifier.fillMaxWidth(),
                        icon = R.drawable.ic_bulb,
                        kind = if (topic.generators.isNotEmpty()) MassButtonKind.Outline else MassButtonKind.Primary,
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
                        color = mc.inkSoft,
                    )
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
    val mc = MassColors.current
    val status = Mastery.status(state, now)
    val tested = state != null && state.attempts > 0
    val pVal = if (tested) Mastery.decayed(state!!, now).toFloat() else 0f
    val statusColor = topicStatusColor(status)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProgressRing(
            progress = pVal,
            size = 34.dp,
            stroke = 3.5.dp,
            color = if (tested) statusColor else mc.line,
        ) {
            Text(
                if (tested) "${(pVal * 100).roundToInt()}" else "—",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (tested) mc.ink else mc.inkMuted,
            )
        }
        Text(
            topic.title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = mc.ink,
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
