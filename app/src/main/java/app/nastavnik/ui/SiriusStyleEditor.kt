package app.nastavnik.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.data.SiriusStyle
import kotlin.math.roundToInt

@Composable
internal fun SiriusStyleEditor(style: SiriusStyle, save: (SiriusStyle) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var reset by rememberSaveable { mutableStateOf(false) }
    LinkText(if (open) "Скрыть параметры" else "Настроить стиль", Modifier.fillMaxWidth()) { open = !open }
    if (!open) return
    HorizontalDivider(color = Brand.Line)
    Row(
        Modifier.fillMaxWidth().background(Brand.Paper, RoundedCornerShape(style.radius.dp))
            .padding(horizontal = 12.dp, vertical = (10 + style.spacing * 3).dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(style.iconSize.dp).background(
                when (style.iconStyle) {
                    1 -> Brush.linearGradient(listOf(Brand.AccentSoft, Brand.AccentSoft))
                    2 -> Brush.linearGradient(listOf(Brand.Line, Brand.Line))
                    else -> Brush.verticalGradient(telegramIconGradient(R.drawable.ic_calendar))
                }, RoundedCornerShape((style.iconSize / 4).dp),
            ), contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size((style.iconSize * 0.66f).dp),
                tint = when (style.iconStyle) { 1 -> Brand.Accent; 2 -> Brand.Ink; else -> Color.White })
        }
        Column(Modifier.weight(1f)) {
            Text("Расписание", style = MaterialTheme.typography.bodyLarge)
            if (style.details) Text("Напоминания о парах", style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
        }
        Text("10 мин", color = Brand.Accent, style = MaterialTheme.typography.bodyMedium)
    }
    Segmented(listOf(0 to "Списки", 1 to "Цвет", 2 to "Текст", 3 to "Панель"), tab) { tab = it }
    when (tab) {
        0 -> {
            StyleRange("Скругление", style.radius, 0..32) { save(style.copy(radius = it)) }
            FieldLabel("Интервалы")
            Segmented(listOf(-1 to "Уже", 0 to "Авто", 1 to "Шире", 2 to "Макс."), style.spacing) {
                save(style.copy(spacing = it))
            }
            FieldLabel("Значки настроек")
            Segmented(listOf(0 to "Цветные", 1 to "Акцент", 2 to "Моно"), style.iconStyle) {
                save(style.copy(iconStyle = it))
            }
            StyleRange("Размер значков", style.iconSize, 24..36) { save(style.copy(iconSize = it)) }
            StyleToggle("Подробные подписи", style.details) { save(style.copy(details = it)) }
            StyleToggle("Разделители", style.dividers) { save(style.copy(dividers = it)) }
        }
        1 -> {
            StyleToggle("Цвета выбранной темы", style.palette) { save(style.copy(palette = it)) }
            Text("Включи, чтобы использовать фон и карточки из светлой и тёмной тем ниже.", style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
            StyleToggle("Контрастный текст и линии", style.contrast) { save(style.copy(contrast = it)) }
            StyleToggle("Переключатели в цвет акцента", style.switchAccent) { save(style.copy(switchAccent = it)) }
            val rgb = if (style.accent == 0) Brand.Accent.toArgb() else style.accent
            FieldLabel("Свой акцент   #%06X".format(rgb and 0xffffff))
            listOf("Красный", "Зелёный", "Синий").forEachIndexed { i, name ->
                val shift = (2 - i) * 8
                StyleRange(name, (rgb ushr shift) and 255, 0..255) { channel ->
                    save(style.copy(accent = (rgb and (255 shl shift).inv()) or (channel shl shift)))
                }
            }
            if (style.accent != 0) LinkText("Вернуть общий акцент") { save(style.copy(accent = 0)) }
        }
        2 -> {
            FieldLabel("Шрифт интерфейса")
            listOf("Системный", "Onest", "С засечками", "Моноширинный").forEachIndexed { i, name ->
                RadioRow(style.font == i, name) { save(style.copy(font = i)) }
            }
            StyleToggle("Жирный текст", style.bold) { save(style.copy(bold = it)) }
            Text("Размер текста меняется в разделе «Текст» ниже.", style = MaterialTheme.typography.bodySmall, color = Brand.InkSoft)
        }
        3 -> {
            FieldLabel("Обычная нижняя панель", "Размытие фона доступно на поддерживаемых устройствах с Android 12 и выше.")
            StyleRange("Размытие", style.blur, 0..48) { save(style.copy(blur = it)) }
            if (style.blur != 0) StyleRange("Непрозрачность, %", style.opacity, 50..100) { save(style.copy(opacity = it)) }
            StyleToggle("Вибрация при смене вкладки", style.vibration) { save(style.copy(vibration = it)) }
            StyleToggle("Анимация появления карточек", style.animateCards) { save(style.copy(animateCards = it)) }
        }
    }
    if (style != SiriusStyle()) LinkText("Сбросить параметры стиля") { reset = true }
    if (reset) AlertDialog(
        onDismissRequest = { reset = false },
        title = { Text("Вернуть исходный вид?") },
        text = { Text("Сбросятся только параметры стиля «Новый». Общие настройки останутся прежними.") },
        confirmButton = { TextButton(onClick = { save(SiriusStyle()); reset = false }) { Text("Сбросить") } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text("Отмена") } },
    )
}

@Composable
private fun StyleRange(label: String, value: Int, range: IntRange, onCommit: (Int) -> Unit) {
    var draft by remember(value, label) { mutableFloatStateOf(value.toFloat()) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(draft.roundToInt().toString(), color = Brand.InkSoft)
        }
        AppSlider(draft, { draft = it }, { onCommit(draft.roundToInt()) }, range.first.toFloat()..range.last.toFloat())
    }
}

@Composable
private fun StyleToggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AppSwitch(value, change)
    }
}
