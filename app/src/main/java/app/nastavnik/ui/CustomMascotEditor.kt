package app.nastavnik.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nastavnik.R
import app.nastavnik.data.SettingsRepo
import kotlinx.coroutines.launch

/**
 * Общий редактор пользовательского спрайта маскота и всех его эмоций (работает в обеих редакциях).
 * Поддерживает PNG с прозрачностью и круглую обрезку, плюс интерактивное превью каждой эмоции.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomMascotEditorContent(
    repo: SettingsRepo,
    onChanged: () -> Unit = {},
    showPreviewStage: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val spriteVersion = CustomMascotSprites.version

    var enabled by remember { mutableStateOf(repo.customMascotEnabled()) }
    var circleCrop by remember { mutableStateOf(repo.customMascotCircle()) }
    var pickingFor by remember { mutableStateOf<MascotEmotion?>(null) }
    var previewEmotion by remember { mutableStateOf(MascotEmotion.IDLE) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val configuredCount = remember(spriteVersion) { CustomMascotSprites.configuredCount(context) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val target = pickingFor
        pickingFor = null
        if (uri != null && target != null) {
            scope.launch {
                val ok = CustomMascotSprites.save(context, target, uri)
                if (ok) {
                    if (!enabled) {
                        enabled = true
                        repo.setCustomMascotEnabled(true)
                        onChanged()
                    }
                    previewEmotion = target
                    statusText = "Спрайт для эмоции «${target.title}» сохранён."
                } else {
                    statusText = "Не удалось прочитать изображение. Попробуй PNG или JPEG."
                }
            }
        }
    }

    fun launchPick(emotion: MascotEmotion) {
        pickingFor = emotion
        runCatching {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.onFailure {
            pickingFor = null
            statusText = "Не удалось открыть галерею на устройстве."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Режим: 3D-сфера vs Свой спрайт
        Segmented(
            options = listOf(false to "3D-сфера", true to "Свой спрайт"),
            selected = enabled,
        ) { next ->
            enabled = next
            repo.setCustomMascotEnabled(next)
            onChanged()
        }

        if (enabled) {
            if (showPreviewStage) {
                // Живое превью с переключением всех 7 эмоций
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF101218))
                        .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(20.dp))
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MascotIcon(
                        writing = previewEmotion == MascotEmotion.WRITING,
                        thinking = previewEmotion == MascotEmotion.THINKING,
                        speaking = previewEmotion == MascotEmotion.SPEAKING,
                        listening = previewEmotion == MascotEmotion.LISTENING,
                        happy = previewEmotion == MascotEmotion.SUCCESS,
                        alert = previewEmotion == MascotEmotion.ALERT,
                        voiceLevel = if (previewEmotion == MascotEmotion.LISTENING || previewEmotion == MascotEmotion.SPEAKING) 0.65f else 0f,
                        emotionOverride = previewEmotion,
                        sizeDp = 88.dp,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MascotEmotion.entries.forEach { emo ->
                            val active = emo == previewEmotion
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (active) Color.White else Color(0x1AFFFFFF))
                                    .border(1.dp, if (active) Color.White else Color(0x2AFFFFFF), CircleShape)
                                    .clickable { previewEmotion = emo }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    emo.shortTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (active) Color(0xFF101218) else Color(0xFFDCE0EB),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Форма кадрирования (PNG с прозрачностью vs круг)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Форма спрайта", style = MaterialTheme.typography.labelLarge, color = Brand.Ink)
                Segmented(
                    options = listOf(false to "PNG без рамки", true to "В круге"),
                    selected = circleCrop,
                ) { next ->
                    circleCrop = next
                    repo.setCustomMascotCircle(next)
                    onChanged()
                }
            }

            Text(
                "Загрузи картинку для «Спокойный» — она станет базовой. Остальные эмоции можно добавить отдельно (поддерживаются PNG с прозрачным фоном).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            statusText?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = Brand.Accent)
            }

            // 3. Список всех 7 эмоций с миниатюрами и кнопками выбора/очистки
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MascotEmotion.entries.forEach { emo ->
                    EmotionSpriteRow(
                        emotion = emo,
                        circleCrop = circleCrop,
                        version = spriteVersion,
                        onPick = { launchPick(emo) },
                        onClear = {
                            CustomMascotSprites.remove(context, emo)
                            statusText = "Спрайт «${emo.title}» удалён."
                            onChanged()
                        },
                        onPreview = { previewEmotion = emo },
                    )
                }
            }

            if (configuredCount > 0) {
                SoftButton(
                    text = "Сбросить все спрайты ($configuredCount)",
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_trash,
                ) {
                    CustomMascotSprites.clearAll(context)
                    statusText = "Все пользовательские спрайты очищены."
                    onChanged()
                }
            }
        }
    }
}

@Composable
private fun EmotionSpriteRow(
    emotion: MascotEmotion,
    circleCrop: Boolean,
    version: Int,
    onPick: () -> Unit,
    onClear: () -> Unit,
    onPreview: () -> Unit,
) {
    val context = LocalContext.current
    val hasExact = remember(emotion, version) { CustomMascotSprites.hasExact(context, emotion) }
    val hasFallback = remember(emotion, version) {
        !hasExact && CustomMascotSprites.resolveEffectiveEmotion(context, emotion) != null
    }
    val thumb by produceState<ImageBitmap?>(null, emotion, version) {
        value = CustomMascotSprites.loadImageBitmap(context, emotion, exactOnly = true)
    }

    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.Ink.copy(alpha = 0.04f))
            .border(0.7.dp, Brand.Line.copy(alpha = 0.7f), shape)
            .clickable(onClick = onPreview)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val thumbShape = if (circleCrop) CircleShape else RoundedCornerShape(10.dp)
        Box(
            Modifier
                .size(44.dp)
                .clip(thumbShape)
                .background(Brand.Ink.copy(alpha = 0.06f))
                .border(0.8.dp, if (hasExact) Brand.Accent else Brand.Line, thumbShape)
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = emotion.title,
                    contentScale = if (circleCrop) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(if (circleCrop) 0.dp else 3.dp),
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_image),
                    contentDescription = null,
                    tint = Brand.InkSoft.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    emotion.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Brand.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasExact) {
                    Text(
                        "свой",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.Accent,
                    )
                } else if (hasFallback) {
                    Text(
                        "общий",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.InkSoft,
                    )
                }
            }
            Text(
                emotion.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .clip(CircleShape)
                .background(Brand.Accent.copy(alpha = 0.14f))
                .clickable(onClick = onPick)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .semantics { contentDescription = "Выбрать спрайт для ${emotion.title}" },
        ) {
            Text(
                if (hasExact) "Сменить" else "Выбрать",
                style = MaterialTheme.typography.labelSmall,
                color = Brand.Accent,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (hasExact) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClear)
                    .semantics { contentDescription = "Удалить спрайт ${emotion.title}" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = Brand.InkSoft, modifier = Modifier.size(15.dp))
            }
        }
    }
}

/** Модальный диалог настройки своего спрайта наставника (для массовой редакции и быстрого доступа). */
@Composable
fun CustomMascotDialog(
    repo: SettingsRepo,
    onDismiss: () -> Unit,
    onChanged: () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Спрайт наставника и эмоции") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                CustomMascotEditorContent(repo = repo, onChanged = onChanged, showPreviewStage = true)
            }
        },
        confirmButton = { InkButton("Готово", onClick = onDismiss) },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
    )
}
