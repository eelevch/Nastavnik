package app.nastavnik.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nastavnik.R

/**
 * 6 вариантов фирменной иконки приложения «Наставник»:
 * 3 стиля знака («Перо», «Перо и книга», «Акцент») × 2 фирменных цвета (синий и белый).
 */
enum class AppIconChoice(
    val id: String,
    val styleTitle: String,
    val colorTitle: String,
    val isBlueBg: Boolean,
    val aliasClassName: String,
    @DrawableRes val bgRes: Int,
    @DrawableRes val fgRes: Int,
) {
    PEN_BLUE(
        id = "pen_blue",
        styleTitle = "Перо",
        colorTitle = "Синий",
        isBlueBg = true,
        aliasClassName = "app.nastavnik.LauncherPenBlue",
        bgRes = R.drawable.ic_launcher_bg_blue,
        fgRes = R.drawable.ic_launcher_fg_pen_white,
    ),
    PEN_BOOK_BLUE(
        id = "pen_book_blue",
        styleTitle = "Перо и книга",
        colorTitle = "Синий",
        isBlueBg = true,
        aliasClassName = "app.nastavnik.LauncherPenBookBlue",
        bgRes = R.drawable.ic_launcher_bg_blue,
        fgRes = R.drawable.ic_launcher_fg_pen_book_white,
    ),
    ACCENT_BLUE(
        id = "accent_blue",
        styleTitle = "Акцент",
        colorTitle = "Синий",
        isBlueBg = true,
        aliasClassName = "app.nastavnik.LauncherAccentBlue",
        bgRes = R.drawable.ic_launcher_bg_blue,
        fgRes = R.drawable.ic_launcher_fg_accent_white,
    ),
    PEN_WHITE(
        id = "pen_white",
        styleTitle = "Перо",
        colorTitle = "Белый",
        isBlueBg = false,
        aliasClassName = "app.nastavnik.LauncherPenWhite",
        bgRes = R.drawable.ic_launcher_bg_white,
        fgRes = R.drawable.ic_launcher_fg_pen_blue,
    ),
    PEN_BOOK_WHITE(
        id = "pen_book_white",
        styleTitle = "Перо и книга",
        colorTitle = "Белый",
        isBlueBg = false,
        aliasClassName = "app.nastavnik.LauncherPenBookWhite",
        bgRes = R.drawable.ic_launcher_bg_white,
        fgRes = R.drawable.ic_launcher_fg_pen_book_blue,
    ),
    ACCENT_WHITE(
        id = "accent_white",
        styleTitle = "Акцент",
        colorTitle = "Белый",
        isBlueBg = false,
        aliasClassName = "app.nastavnik.LauncherAccentWhite",
        bgRes = R.drawable.ic_launcher_bg_white,
        fgRes = R.drawable.ic_launcher_fg_accent_blue,
    ),
    ;

    val fullTitle: String get() = "$styleTitle · $colorTitle"

    companion object {
        val DEFAULT: AppIconChoice = PEN_WHITE

        val BLUE_ROW: List<AppIconChoice> = listOf(PEN_BLUE, PEN_BOOK_BLUE, ACCENT_BLUE)
        val WHITE_ROW: List<AppIconChoice> = listOf(PEN_WHITE, PEN_BOOK_WHITE, ACCENT_WHITE)

        fun byId(id: String?): AppIconChoice =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * Безопасное переключение иконки приложения на рабочем столе через `<activity-alias>`.
 * Сначала включает выбранный alias, затем отключает остальные — приложение никогда не исчезает с лаунчера.
 */
object AppIconManager {
    private const val PREF_FILE = "app_icon_prefs"
    private const val KEY_CHOICE = "selected_icon"
    private const val KEY_MIGRATED_PEN_WHITE = "migrated_pen_white_2026_12"

    /** Один раз переводит существующие установки на новый фирменный логотип (белый фон + синее перо). */
    fun migrateToNewDefaultLogoOnce(context: Context) {
        val prefs = runCatching { context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE) }.getOrNull() ?: return
        if (prefs.getBoolean(KEY_MIGRATED_PEN_WHITE, false)) return
        prefs.edit().putBoolean(KEY_MIGRATED_PEN_WHITE, true).apply()
        if (current(context) != AppIconChoice.DEFAULT) {
            apply(context, AppIconChoice.DEFAULT)
        }
    }

    fun current(context: Context): AppIconChoice {
        val pm = context.packageManager
        val pkg = context.packageName
        // Сначала проверяем реальный включённый alias в системе
        for (choice in AppIconChoice.entries) {
            val state = runCatching {
                pm.getComponentEnabledSetting(ComponentName(pkg, choice.aliasClassName))
            }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return choice
            }
        }
        val saved = runCatching {
            context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).getString(KEY_CHOICE, null)
        }.getOrNull()
        return AppIconChoice.byId(saved)
    }

    fun apply(context: Context, choice: AppIconChoice): Boolean {
        val pm = context.packageManager
        val pkg = context.packageName
        val ok = runCatching {
            // 1. Сначала включаем новый alias, чтобы всегда оставался активный LAUNCHER-компонент
            pm.setComponentEnabledSetting(
                ComponentName(pkg, choice.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            // 2. Затем отключаем остальные alias
            for (other in AppIconChoice.entries) {
                if (other == choice) continue
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, other.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }.isSuccess
        if (ok) {
            runCatching {
                context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CHOICE, choice.id)
                    .apply()
            }
        }
        return ok
    }
}

/**
 * Сетка выбора фирменной иконки (2 ряда × 3 стиля: синий и белый).
 * Повторяет точную композицию и пропорции адаптивной иконки на рабочем столе.
 */
@Composable
fun AppIconPickerGrid(
    selected: AppIconChoice,
    onSelect: (AppIconChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Верхний ряд: фирменный синий фон + белый знак
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconChoice.BLUE_ROW.forEach { choice ->
                AppIconTile(
                    choice = choice,
                    isSelected = choice == selected,
                    showCaption = false,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(choice) },
                )
            }
        }

        // Подписи 3 стилей посередине между синим и белым рядами (как на брендбуке)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconChoice.BLUE_ROW.forEach { choice ->
                val styleActive = selected.styleTitle == choice.styleTitle
                Text(
                    text = choice.styleTitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (styleActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (styleActive) Brand.Accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Нижний ряд: белый фон + фирменный синий знак
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIconChoice.WHITE_ROW.forEach { choice ->
                AppIconTile(
                    choice = choice,
                    isSelected = choice == selected,
                    showCaption = false,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(choice) },
                )
            }
        }
    }
}

@Composable
private fun AppIconTile(
    choice: AppIconChoice,
    isSelected: Boolean,
    showCaption: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val accentBlue = Color(0xFF2563EB)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(
                    if (isSelected) {
                        Modifier
                            .border(2.5.dp, accentBlue, RoundedCornerShape(23.dp))
                            .padding(4.dp)
                    } else {
                        Modifier.padding(4.dp)
                    }
                )
                .shadow(
                    elevation = if (isSelected) 6.dp else 2.dp,
                    shape = shape,
                    ambientColor = Color(0x22000000),
                    spotColor = Color(0x28000000),
                )
                .clip(shape)
                .then(
                    if (!choice.isBlueBg) {
                        Modifier.border(0.8.dp, Color(0x220F172A), shape)
                    } else {
                        Modifier
                    }
                )
                .clickable(role = Role.RadioButton, onClick = onClick)
                .semantics {
                    contentDescription = "Иконка ${choice.fullTitle}"
                    selected = isSelected
                },
            contentAlignment = Alignment.Center,
        ) {
            // Адаптивная иконка 108dp в лаунчере обрезается до 72dp (scale 1.5x)
            Image(
                painter = painterResource(choice.bgRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = 1.46f; scaleY = 1.46f },
            )
            Image(
                painter = painterResource(choice.fgRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = 1.46f; scaleY = 1.46f },
            )
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (choice.isBlueBg) Color.White else accentBlue)
                        .border(1.dp, if (choice.isBlueBg) accentBlue.copy(alpha = 0.25f) else Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = if (choice.isBlueBg) accentBlue else Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
        if (showCaption) {
            Text(
                text = choice.fullTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Компактный диалог выбора иконки приложения (для Mass Профиля и Настроек). */
@Composable
fun AppIconPickerDialog(
    onDismiss: () -> Unit,
    onApplied: (AppIconChoice) -> Unit = {},
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppIconManager.current(context)) }
    var note by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Иконка приложения") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Выбери стиль знака и цвет фона. Лаунчер обновит иконку на рабочем столе за пару секунд.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppIconPickerGrid(
                    selected = selected,
                    onSelect = { next ->
                        selected = next
                        val ok = AppIconManager.apply(context, next)
                        note = if (ok) {
                            onApplied(next)
                            "Выбрана: ${next.fullTitle}"
                        } else {
                            "Не удалось сменить иконку на этом устройстве."
                        }
                    },
                )
                note?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF2563EB),
                    )
                }
            }
        },
        confirmButton = {
            InkButton("Готово", onClick = onDismiss)
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
    )
}
