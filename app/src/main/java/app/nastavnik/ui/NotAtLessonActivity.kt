package app.nastavnik.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.app
import app.nastavnik.study.LessonQuiet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Минималистичный и незаметный мини-выбор по кнопке «Не на паре» на живом уведомлении:
 * «Только на этой паре» или «Вообще сегодня нету».
 * Если передан [EXTRA_RESTORE], тихо возвращает обычный режим «Тихо на парах» без показа окна.
 */
class NotAtLessonActivity : ComponentActivity() {
    companion object {
        const val EXTRA_LESSON_END_MS = "lesson_end_ms"
        const val EXTRA_LESSON_TITLE = "lesson_title"
        const val EXTRA_IS_PREVIEW = "is_preview"
        const val EXTRA_RESTORE = "restore_quiet"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        if (intent.getBooleanExtra(EXTRA_RESTORE, false)) {
            app.appScope.launch(Dispatchers.IO) {
                LessonQuiet.restore(applicationContext, isPreview = isPreview)
            }
            closeQuietly()
            return
        }

        window.setDimAmount(0.20f)
        val endMs = intent.getLongExtra(EXTRA_LESSON_END_MS, 0L)
        val lessonTitle = intent.getStringExtra(EXTRA_LESSON_TITLE).orEmpty()
        val appearance = appearanceOf(app.settings.load())

        setContent {
            NastavnikTheme(appearance) {
                NotAtLessonMiniSheet(
                    lessonTitle = lessonTitle,
                    onSkipThisLesson = {
                        app.appScope.launch(Dispatchers.IO) {
                            LessonQuiet.skipLesson(applicationContext, endMs, isPreview = isPreview)
                        }
                        closeQuietly()
                    },
                    onSkipAllToday = {
                        app.appScope.launch(Dispatchers.IO) {
                            LessonQuiet.skipAllToday(applicationContext)
                        }
                        closeQuietly()
                    },
                    onDismiss = { closeQuietly() },
                )
            }
        }
    }

    private fun closeQuietly() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, android.R.anim.fade_out)
    }
}

@Composable
private fun NotAtLessonMiniSheet(
    lessonTitle: String,
    onSkipThisLesson: () -> Unit,
    onSkipAllToday: () -> Unit,
    onDismiss: () -> Unit,
) {
    val outside = remember { MutableInteractionSource() }
    val inside = remember { MutableInteractionSource() }
    val cardShape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(interactionSource = outside, indication = null, onClick = onDismiss)
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .shadow(14.dp, cardShape)
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(0.8.dp, Brand.Line, cardShape)
                .clickable(interactionSource = inside, indication = null, onClick = {})
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (lessonTitle.isNotBlank()) "Не на паре · $lessonTitle" else "Не на паре",
                style = MaterialTheme.typography.labelMedium,
                color = Brand.InkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
            MiniChoiceRow("Только на этой паре", onClick = onSkipThisLesson)
            MiniChoiceRow("Вообще сегодня нету", onClick = onSkipAllToday)
        }
    }
}

@Composable
private fun MiniChoiceRow(label: String, onClick: () -> Unit) {
    val rowBg = Brand.Ink.copy(alpha = if (Brand.dark) 0.08f else 0.045f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
