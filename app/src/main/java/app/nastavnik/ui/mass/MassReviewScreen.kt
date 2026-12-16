package app.nastavnik.ui.mass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.NastavnikApp
import app.nastavnik.R
import app.nastavnik.ai.Prompts
import app.nastavnik.app
import app.nastavnik.data.CardEntity
import app.nastavnik.study.Learning
import app.nastavnik.study.Leitner
import app.nastavnik.study.ruPlural
import app.nastavnik.ui.RichText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MASS_REVIEW_SESSION_SIZE = 20

private data class LoadedReviewBatch(
    val danger: Set<String>,
    val due: List<CardEntity>,
    val nextDue: Long?,
)

/**
 * Экран интервального повторения карточек Лейтнера в едином стиле массовой версии (Linear / Notion),
 * использующий то же ядро `Learning` и `CardDao`, без переключения на старый стеклянный UI Сириуса.
 */
@Composable
fun MassReviewScreen(
    onBack: () -> Unit,
    onOpenNotebooks: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val study = host.study
    val cards = host.db.cards()
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    var queue by remember { mutableStateOf<List<CardEntity>?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var rememberedFirstTry by remember { mutableIntStateOf(0) }
    var failedUids by remember { mutableStateOf(emptySet<String>()) }
    var revealed by remember { mutableStateOf(false) }
    var nextDue by remember { mutableStateOf<Long?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var confidence by remember { mutableStateOf<Learning.Confidence?>(null) }
    var danger by remember { mutableStateOf(emptySet<String>()) }
    val allCount by remember { cards.observeCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val learned by remember { cards.observeLearned(Leitner.LEARNED_BOX) }.collectAsStateWithLifecycle(initialValue = 0)

    LaunchedEffect(reload) {
        val batch = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val d = Learning.dangerous(study.events(), now).map { it.first }.toSet()
            val due = Learning.order(cards.due(now, MASS_REVIEW_SESSION_SIZE), { it.topic }, d)
            val nd = cards.nextDue(System.currentTimeMillis())
            LoadedReviewBatch(danger = d, due = due, nextDue = nd)
        }
        danger = batch.danger
        queue = batch.due
        total = batch.due.size
        rememberedFirstTry = 0
        failedUids = emptySet()
        revealed = false
        confidence = null
        nextDue = batch.nextDue
    }

    MassScaffold(
        topBar = {
            MassTopBar(
                title = "Повторение карточек",
                subtitle = if (allCount > 0) "Всего в базе: $allCount · выучено: $learned" else null,
                onBack = onBack,
            )
        },
    ) {
        val q = queue
        if (q == null) {
            MassSkeleton(height = 180.dp)
            return@MassScaffold
        }

        val card = q.firstOrNull()
        if (card == null) {
            if (allCount == 0) {
                val grade = Prompts.effectiveMassGrade(host.settings.learnerGrade())
                MassEmptyState(
                    icon = R.drawable.ic_cards,
                    title = "Карточек пока нет",
                    body = "Карточки автоматически создаются из чистовиков по твоим тетрадям, либо можно добавить стартовый школьный набор по твоему классу.",
                    actionText = "Добавить пробный набор",
                    onAction = {
                        scope.launch {
                            withContext(Dispatchers.IO) { addMassSampleCards(host, grade) }
                            reload++
                        }
                    },
                )
                MassButton(
                    text = "Открыть тетради",
                    onClick = onOpenNotebooks,
                    modifier = Modifier.fillMaxWidth(),
                    kind = MassButtonKind.Outline,
                    icon = R.drawable.ic_notebook,
                )
            } else {
                val nextText = nextDue?.let {
                    val fmt = SimpleDateFormat("d MMMM в HH:mm", Locale.forLanguageTag("ru"))
                    "Следующий повтор: ${fmt.format(Date(it))}."
                } ?: "Все карточки повторены вовремя."
                val summary = if (total > 0) {
                    val word = ruPlural(rememberedFirstTry, "карточку", "карточки", "карточек")
                    "С первой попытки вспомнил $rememberedFirstTry $word из $total. $nextText"
                } else {
                    "На сегодня карточек к повтору нет. $nextText"
                }
                MassEmptyState(
                    icon = R.drawable.ic_check,
                    title = "На сегодня всё повторено",
                    body = summary,
                    actionText = "Готово",
                    onAction = onBack,
                )
            }
            return@MassScaffold
        }

        val done = (total - q.size).coerceAtLeast(0)
        val progress by animateFloatAsState(
            targetValue = if (total == 0) 0f else done.toFloat() / total,
            animationSpec = tween(250),
            label = "massReviewProgress",
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(mc.line),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(mc.accent),
                )
            }
            Text(
                text = "${done + 1} / $total",
                style = MaterialTheme.typography.labelMedium,
                color = mc.inkSoft,
            )
        }

        key(card.uid) {
            MassCard(contentPadding = PaddingValues(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (card.topic.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (card.topic in danger) mc.warningSoft else mc.surfaceAlt)
                                .border(
                                    1.dp,
                                    if (card.topic in danger) mc.warning.copy(alpha = 0.3f) else mc.line,
                                    RoundedCornerShape(6.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = card.topic,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (card.topic in danger) mc.warning else mc.inkSoft,
                            )
                        }
                    }
                    Text(
                        text = "Ступень ${card.box}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.inkMuted,
                    )
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Вопрос",
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.inkMuted,
                )
                RichText(text = card.front)

                AnimatedVisibility(
                    visible = revealed,
                    enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                    exit = ExitTransition.None,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Spacer(Modifier.height(4.dp))
                        HorizontalDivider(thickness = 1.dp, color = mc.line)
                        Text(
                            text = "Ответ",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = mc.accentText,
                        )
                        RichText(text = card.back)
                    }
                }
            }
        }

        fun submitCardAnswer(ok: Boolean) {
            val updated = study.answered(card, ok)
            val chosenConfidence = confidence
            revealed = false
            confidence = null
            if (!ok) {
                failedUids = failedUids + card.uid
            } else if (card.uid !in failedUids) {
                rememberedFirstTry++
            }
            if (Learning.shouldUpgrade(card.front, card.box, updated.box)) {
                host.appScope.launch(Dispatchers.IO) {
                    runCatching { host.trainer.upgrade(updated) }
                }
            }
            val rest = q.drop(1)
            val nextQueue = if (ok) rest else rest + updated
            queue = nextQueue
            host.appScope.launch(Dispatchers.IO) {
                chosenConfidence?.let { c ->
                    val over = Learning.overconfident(c, ok)
                    study.record(Learning.KIND_CALIB, card.topic, if (over) 1 else 0)
                }
                study.save(updated, ok)
                if (nextQueue.isEmpty()) {
                    val nd = cards.nextDue(System.currentTimeMillis())
                    withContext(Dispatchers.Main) { nextDue = nd }
                }
            }
        }

        if (!revealed) {
            Text(
                text = "Оцени уверенность перед проверкой:",
                style = MaterialTheme.typography.bodySmall,
                color = mc.inkSoft,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MassButton(
                    text = "Не знаю",
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Outline,
                    size = MassButtonSize.Medium,
                    onClick = {
                        confidence = Learning.Confidence.NO
                        revealed = true
                    },
                )
                MassButton(
                    text = "Не уверен",
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Outline,
                    size = MassButtonSize.Medium,
                    onClick = {
                        confidence = Learning.Confidence.UNSURE
                        revealed = true
                    },
                )
                MassButton(
                    text = "Знаю",
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Primary,
                    size = MassButtonSize.Medium,
                    onClick = {
                        confidence = Learning.Confidence.SURE
                        revealed = true
                    },
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MassButton(
                    text = "Не помню",
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Outline,
                    icon = R.drawable.ic_refresh,
                    onClick = { submitCardAnswer(false) },
                )
                MassButton(
                    text = "Помню",
                    modifier = Modifier.weight(1f),
                    kind = MassButtonKind.Primary,
                    icon = R.drawable.ic_check,
                    onClick = { submitCardAnswer(true) },
                )
            }
        }
    }
}

private suspend fun addMassSampleCards(host: NastavnikApp, grade: Int) {
    val now = System.currentTimeMillis()
    val topic: String
    val subject: String
    val pairs: List<Pair<String, String>>
    when {
        grade in 1..6 -> {
            subject = "Математика"
            topic = "Пример: Обыкновенные дроби и уравнения"
            pairs = listOf(
                "Как сложить две дроби с разными знаменателями?" to "Привести дроби к общему знаменателю, сложить числители, а знаменатель оставить тем же.",
                "Чему равно произведение взаимно обратных чисел \$\\frac{a}{b} \\cdot \\frac{b}{a}\$?" to "Всегда равно \$1\$ (при \$a \\neq 0, b \\neq 0\$).",
                "Как найти неизвестное уменьшаемое в уравнении \$x - a = b\$?" to "Сложить вычитаемое и разность: \$x = b + a\$.",
                "Как найти площадь прямоугольника со сторонами \$a\$ и \$b\$?" to "Умножить длину на ширину: \$S = a \\cdot b\$.",
            )
        }
        grade in 7..9 -> {
            subject = "Алгебра и физика"
            topic = "Пример: Формулы 7–9 класса"
            pairs = listOf(
                "Чему равен дискриминант квадратного уравнения \$ax^2 + bx + c = 0\$?" to "\$D = b^2 - 4ac\$. При \$D > 0\$ — два корня, при \$D = 0\$ — один, при \$D < 0\$ — действительных корней нет.",
                "Сформулируй теорему Пифагора для прямоугольного треугольника." to "Квадрат гипотенузы равен сумме квадратов катетов: \$c^2 = a^2 + b^2\$.",
                "Чему равны сумма и произведение корней приведённого уравнения \$x^2 + px + q = 0\$ по теореме Виета?" to "Сумма корней \$x_1 + x_2 = -p\$, произведение \$x_1 \\cdot x_2 = q\$.",
                "Запиши закон Ома для участка цепи." to "Сила тока прямо пропорциональна напряжению и обратно пропорциональна сопротивлению: \$I = \\frac{U}{R}\$.",
            )
        }
        else -> {
            host.study.addSample()
            return
        }
    }
    val dao = host.db.cards()
    dao.deleteLoose(topic)
    dao.insertAll(
        pairs.map { (q, a) ->
            CardEntity(
                noteId = null,
                subject = subject,
                topic = topic,
                front = q,
                back = a,
                dueAt = now,
                createdAt = now,
            )
        },
    )
}
