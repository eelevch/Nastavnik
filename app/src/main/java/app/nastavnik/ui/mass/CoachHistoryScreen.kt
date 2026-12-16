package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.R
import app.nastavnik.app
import app.nastavnik.data.ConversationSummary
import app.nastavnik.program.SchoolSubject
import app.nastavnik.study.ruPlural
import app.nastavnik.ui.dayLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Экран «История разборов» массовой редакции:
 * список всех сохранённых диалогов `coach:<subjectId>` из Room (свежие сверху) с переходом к диалогу и удалением.
 */
@Composable
fun CoachHistoryScreen(
    onBack: () -> Unit,
    onOpenConversation: (Long, String?) -> Unit,
    onStartNewCoach: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val allSummaries by remember { host.db.conversations().observeSummaries() }
        .collectAsStateWithLifecycle(initialValue = null)
    var pendingDelete by remember { mutableStateOf<ConversationSummary?>(null) }

    val coachItems = remember(allSummaries) {
        allSummaries?.filter { it.subject.startsWith("coach:") }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            MassTopBar(
                title = "История разборов",
                onBack = onBack,
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                coachItems == null -> {
                    items(3) {
                        MassSkeleton(height = 72.dp, cornerRadius = 12.dp)
                    }
                }
                coachItems.isEmpty() -> {
                    item("empty") {
                        MassEmptyState(
                            icon = R.drawable.ic_bulb,
                            title = "Разборов пока нет",
                            body = "Когда вы с наставником разбираете домашнее задание или тему урока, диалог сохраняется здесь — к нему можно вернуться в любой момент.",
                            actionText = "Разобрать задание",
                            onAction = onStartNewCoach,
                        )
                    }
                }
                else -> {
                    items(coachItems, key = { it.id }) { item ->
                        val subjId = item.subject.removePrefix("coach:").takeIf { it.isNotBlank() }
                        val subj = subjId?.let(SchoolSubject::byId)
                        val dotColor = if (subj != null) SubjectStyle.color(subj) else mc.accent
                        val msgWord = ruPlural(item.messageCount, "сообщение", "сообщения", "сообщений")
                        val metaLine = buildList {
                            if (subj != null) add(subj.title)
                            add("${item.messageCount} $msgWord")
                            add(dayLabel(item.updatedAt))
                        }.joinToString(" · ")

                        MassCard(
                            onClick = { onOpenConversation(item.id, subj?.id) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.title.ifBlank { subj?.title ?: "Разбор задания" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = mc.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = metaLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.inkSoft,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                MassIconButton(
                                    icon = R.drawable.ic_trash,
                                    contentDescription = "Удалить разбор",
                                    tint = mc.inkMuted,
                                    bordered = false,
                                    onClick = { pendingDelete = item },
                                )
                            }
                        }
                    }
                }
            }
            item("bottom_pad") {
                Spacer(Modifier.navigationBarsPadding().height(16.dp))
            }
        }
    }

    pendingDelete?.let { target ->
        MassDialog(
            onDismiss = { pendingDelete = null },
            title = "Удалить разбор?",
            body = "Переписка «${target.title}» будет удалена из истории.",
            confirmText = "Удалить",
            destructive = true,
            onConfirm = {
                val id = target.id
                pendingDelete = null
                scope.launch(Dispatchers.IO) {
                    host.db.conversations().delete(id)
                }
            },
        )
    }
}
