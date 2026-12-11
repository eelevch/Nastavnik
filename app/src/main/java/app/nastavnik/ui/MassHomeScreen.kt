package app.nastavnik.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.app

/** Главная массовой версии: начать работу, продолжить записи и найти сохранённое. */
@Composable
fun MassHomeScreen(resumeTick: Int, go: (String) -> Unit, openNotebook: (Long) -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val notReady = context.app.settings.notReadyReason()
    ScreenScaffold(title = "Наставник", onBack = null) {
        Text("Записывайте, задавайте вопросы и разбирайтесь в сложном", style = MaterialTheme.typography.bodyLarge)
        if (notReady != null) Banner("$notReady — подключите нейросеть для ответов.", "Настроить") {
            go(MainActivity.SCREEN_SETTINGS)
        }
        NotebooksSection(resumeTick, go, openNotebook)
        MentorStrip(resumeTick, tick, Permissions.overlay(context)) { tick++ }
        SectionCard("С чего начать") {
            Text("1. Создайте тетрадь или откройте PDF.\n2. Напишите задачу и попросите подсказку.\n3. Сохраните готовый конспект или найдите его в истории.", style = MaterialTheme.typography.bodyMedium)
        }
        SectionCard("Быстрые действия") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkButton("Поиск", icon = R.drawable.ic_search) { go(MainActivity.SCREEN_SEARCH) }
                InkButton("История", icon = R.drawable.ic_history) { go(MainActivity.SCREEN_HISTORY) }
            }
            InkButton("Настройки", icon = R.drawable.ic_tune) { go(MainActivity.SCREEN_SETTINGS) }
        }
    }
}
