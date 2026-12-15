package app.nastavnik.ui.mass

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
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
import app.nastavnik.learn.ProgramRepo
import app.nastavnik.ui.MainActivity
import app.nastavnik.ui.MascotIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Вкладка «Я»: профиль ученика, карточки, карта знаний, домашка по PDF, чистовики, ИИ-наставник и настройки.
 */
@Composable
fun MeScreen(
    resumeTick: Int,
    go: (String) -> Unit,
    onConnectAi: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val progState by host.programs.flow.collectAsStateWithLifecycle()
    val grade = Prompts.effectiveMassGrade(settings.learnerGrade)
    val aiReady by host.settings.aiReady.collectAsStateWithLifecycle()
    val summary = remember(progState, grade) { host.programs.shortProgramSummary(grade) }

    var dueCards by remember { mutableIntStateOf(0) }
    LaunchedEffect(resumeTick) {
        dueCards = withContext(Dispatchers.IO) {
            runCatching { host.db.cards().dueCount(System.currentTimeMillis()) }.getOrDefault(0)
        }
    }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Я",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = mc.ink,
            )

            // Карточка профиля
            ChunkyCard(
                onClick = { go(MainActivity.SCREEN_SETTINGS) },
                backgroundColor = mc.blueSoft,
                borderColor = mc.blue.copy(alpha = 0.45f),
                edgeColor = mc.blueEdge.copy(alpha = 0.4f),
                contentPadding = PaddingValues(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MascotIcon(sizeDp = 54.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = ProgramRepo.gradeFullLabel(grade).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = mc.ink,
                        )
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.inkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(mc.surface)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "Сменить",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = mc.blue,
                        )
                    }
                }
            }

            // Пункты меню
            MeMenuRow(
                icon = R.drawable.ic_cards,
                badgeColor = mc.orange,
                title = "Карточки",
                subtitle = if (dueCards > 0) "К повторению: $dueCards" else "Интервальное повторение",
                pillText = if (dueCards > 0) dueCards.toString() else null,
                pillBg = mc.orangeSoft,
                pillFg = mc.orangeEdge,
                onClick = { go(MainActivity.SCREEN_REVIEW) },
            )

            MeMenuRow(
                icon = R.drawable.ic_chart,
                badgeColor = mc.blue,
                title = "Карта знаний",
                subtitle = "Освоенные темы и пробелы по математике",
                onClick = { go(MainActivity.SCREEN_MAP) },
            )

            MeMenuRow(
                icon = R.drawable.ic_pdf,
                badgeColor = mc.teal,
                title = "Домашка по PDF",
                subtitle = "Открыть задачу из прикреплённого учебника",
                onClick = { go(MainActivity.SCREEN_HOMEWORK) },
            )

            MeMenuRow(
                icon = R.drawable.ic_history,
                badgeColor = mc.purple,
                title = "Чистовики и история",
                subtitle = "Сохранённые конспекты и прошлые разборы",
                onClick = { go(MainActivity.SCREEN_HISTORY) },
            )

            MeMenuRow(
                icon = R.drawable.ic_sparkle,
                badgeColor = mc.green,
                title = "ИИ-наставник",
                subtitle = if (aiReady) "${settings.provider.shortTitle} · ${settings.model}" else "Подключить бесплатно по Сбер ID",
                pillText = if (aiReady) "Готов" else "Войти",
                pillBg = if (aiReady) mc.greenSoft else mc.orangeSoft,
                pillFg = if (aiReady) mc.greenEdge else mc.orangeEdge,
                onClick = { if (aiReady) go(MainActivity.SCREEN_SETTINGS) else onConnectAi() },
            )

            MeMenuRow(
                icon = R.drawable.ic_tune,
                badgeColor = mc.inkSoft,
                title = "Настройки",
                subtitle = "Класс, тема, размер текста и резервная копия",
                onClick = { go(MainActivity.SCREEN_SETTINGS) },
            )

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun MeMenuRow(
    icon: Int,
    badgeColor: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    pillText: String? = null,
    pillBg: Color = Color.Transparent,
    pillFg: Color = Color.Unspecified,
) {
    val mc = MassColors.current
    ChunkyCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        cornerRadius = 18.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = mc.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.inkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!pillText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = pillText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = pillFg,
                    )
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron),
                contentDescription = null,
                tint = mc.inkSoft,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
