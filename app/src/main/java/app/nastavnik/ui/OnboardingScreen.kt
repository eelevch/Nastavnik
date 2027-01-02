package app.nastavnik.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import app.nastavnik.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.nastavnik.app

private data class Step(
    val title: String,
    val why: String,
    val done: Boolean,
    val actionLabel: String?,
    val action: (() -> Unit)?,
    val optional: Boolean = false,
)

/** Первый запуск: по шагам выдаём разрешения и объясняем зачем — одной строкой каждое. */
@Composable
fun OnboardingScreen(resumeTick: Int, onDone: () -> Unit, onSkip: () -> Unit) {
    val context = LocalContext.current
    val settings = context.app.settings
    var name by rememberSaveable { mutableStateOf(settings.learnerName()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var permTick by remember { mutableIntStateOf(0) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }

    val notif = remember(resumeTick, permTick) { Permissions.notifications(context) }
    val mic = remember(resumeTick, permTick) { Permissions.mic(context) }
    val hasKey = remember(resumeTick, permTick) { settings.notReadyReason() == null }

    val steps = listOf(
        Step(
            "Давай знакомиться",
            "Я помогу найти ошибку в решении и подскажу следующий шаг.",
            done = true, actionLabel = null, action = null,
        ),
        Step(
            "Уведомления",
            "Чтобы вовремя напоминать о парах и расписании.",
            done = notif, actionLabel = "Разрешить",
            action = { if (Build.VERSION.SDK_INT >= 33) runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } },
        ),
        Step(
            "Микрофон",
            "Чтобы задавать вопросы голосом. Можно пропустить.",
            done = mic, actionLabel = "Разрешить",
            action = { runCatching { micLauncher.launch(Manifest.permission.RECORD_AUDIO) } },
            optional = true,
        ),
        Step(
            "Нейросеть и API-ключ",
            "Выбери, кто будет думать: Claude, Gemini или любой OpenAI-совместимый сервис. Ключ хранится только на устройстве, в зашифрованном виде.",
            done = hasKey, actionLabel = null, action = null,
        ),
        Step(
            if (name.isBlank()) "Всё готово" else "Всё готово, ${name.trim()}!",
            "Открой тетрадь и запиши решение. Подключить ИИ можно в настройках.",
            done = true, actionLabel = null, action = null,
        ),
    )
    val step = steps[index.coerceIn(0, steps.lastIndex)]
    val icons = listOf(R.drawable.ic_sparkle, R.drawable.ic_bell, R.drawable.ic_mic, R.drawable.ic_tune, R.drawable.ic_power)

    // На планшете карточка — по центру экрана и не шире 620 dp.
    val topPad = (LocalConfiguration.current.screenHeightDp * 0.08f).dp
    ScreenScaffold(title = "", onBack = null) {
      Column(
        Modifier.widthIn(max = 620.dp).fillMaxWidth().align(Alignment.CenterHorizontally).padding(top = topPad),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Прогресс: полоски по числу шагов.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.indices.forEach { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(if (i <= index) Brand.Accent else Brand.Ink.copy(alpha = 0.12f)),
                )
            }
        }
        Text("Шаг ${index + 1} из ${steps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Column(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(28.dp))
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (index == 0) {
                WelcomeBanner()
            } else if (index == steps.lastIndex) {
                MascotIcon(
                    writing = index == steps.lastIndex,
                    thinking = index == 0,
                    sizeDp = 56.dp,
                )
            } else {
                Box(
                    Modifier
                        .size(56.dp)
                        .glass(RoundedCornerShape(18.dp), 4.dp, strong = true),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(icons[index.coerceIn(0, icons.lastIndex)]), contentDescription = null, tint = Brand.Ink, modifier = Modifier.size(26.dp))
                }
            }
            Text(step.title, style = MaterialTheme.typography.headlineMedium)
            Text(step.why, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (index == 0) {
                NameField(name) { name = it }
            }
            if (index in 1 until steps.lastIndex && step.done && step.actionLabel != "Понятно") {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Brand.OkSoft)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Готово", color = Brand.Ok, style = MaterialTheme.typography.labelLarge)
                }
            }
            if (step.title.startsWith("Нейросеть")) {
                ProviderEditor(onChanged = { permTick++ })
            }
            if (step.actionLabel != null && !step.done) {
                InkButton(step.actionLabel) { step.action?.invoke() }
            }
            if (index == steps.lastIndex) {
                InkButton("Начать", icon = R.drawable.ic_sparkle) {
                    settings.setOnboardingDone(true)
                    onDone()
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (index > 0) SoftButton("Назад") { index-- }
            Spacer(Modifier.weight(1f))
            if (index < steps.lastIndex) {
                val canSkip = step.done || step.optional || index == 0 || step.title.startsWith("Нейросеть") || step.title == "Уведомления"
                val action = when {
                    index == 0 && name.isNotBlank() -> "Создать профиль"
                    index == 0 -> "Продолжить без имени"
                    step.done -> "Далее"
                    else -> "Пропустить"
                }
                InkButton(action, enabled = canSkip) {
                    if (index == 0) settings.setLearnerName(name)
                    index++
                }
            }
        }
        Text(
            "Пропустить настройку",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(CircleShape)
                .clickable {
                    settings.setOnboardingDone(true)
                    settings.setLearnerName(name)
                    onSkip()
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
      }
    }
}

@Composable
internal fun WelcomeBanner() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(
                androidx.compose.ui.graphics.Color(0xFF0027CF),
                androidx.compose.ui.graphics.Color(0xFF344FEC),
            ))).padding(horizontal = 16.dp, vertical = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_launcher_foreground), null,
            tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(80.dp))
        Column(Modifier.weight(1f)) {
            Text("Наставник", style = MaterialTheme.typography.titleLarge, color = androidx.compose.ui.graphics.Color.White)
            Text("Учимся вместе", style = MaterialTheme.typography.bodyMedium,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
internal fun NameField(name: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AppTextField(name, { onChange(it.take(32)) }, "Имя или псевдоним")
        Text("Имя хранится на устройстве. Можно оставить поле пустым.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
