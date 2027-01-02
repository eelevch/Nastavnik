package app.nastavnik.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nastavnik.R
import app.nastavnik.ink.LectureAudioController
import app.nastavnik.ink.LectureAudioTrack

/**
 * Компактная плавающая пилюля «Аудио-чернил» на листе тетради:
 * запись лекции с живым уровнем звука, переключение дорожек, перемотка, скорость и подсказка о касании штрихов.
 */
@Composable
fun LectureAudioHud(
    ctl: NotebookController,
    onRequestRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val audio = ctl.audio
    val tracks = ctl.audioTracks
    val visible = ctl.audioHudOpen || audio.isRecording || audio.isPlaying
    var selectedTrackId by remember(ctl.notebookId, tracks.size) {
        mutableLongStateOf(
            when {
                audio.playingTrackId != 0L -> audio.playingTrackId
                else -> tracks.lastOrNull()?.id ?: 0L
            },
        )
    }
    if (audio.playingTrackId != 0L && selectedTrackId != audio.playingTrackId) {
        selectedTrackId = audio.playingTrackId
    }
    val activeTrack = tracks.firstOrNull { it.id == selectedTrackId } ?: tracks.lastOrNull()
    var confirmDeleteTrack by remember { mutableStateOf<LectureAudioTrack?>(null) }

    confirmDeleteTrack?.let { tr ->
        AlertDialog(
            onDismissRequest = { confirmDeleteTrack = null },
            title = { Text("Удалить «${tr.title}»?") },
            text = {
                Text(
                    "Аудиозапись лекции (${LectureAudioController.formatTime(tr.durationMs)}) будет удалена без возможности восстановления. Рукописные записи на листе останутся.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                InkButton("Удалить", danger = true) {
                    ctl.deleteAudioTrack(tr.id)
                    confirmDeleteTrack = null
                }
            },
            dismissButton = { SoftButton("Отмена") { confirmDeleteTrack = null } },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
        )
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.94f),
    ) {
        val cardShape = RoundedCornerShape(if (Brand.experimental) 20.dp else 22.dp)
        Column(
            Modifier
                .widthIn(min = 248.dp, max = 352.dp)
                .glass(cardShape, 12.dp, strong = true)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (audio.isRecording) {
                RecordingRow(
                    elapsedMs = audio.recordingElapsedMs,
                    paused = audio.isRecordingPaused,
                    level = audio.inputLevel,
                    onTogglePause = { ctl.toggleLecturePause() },
                    onStop = { ctl.stopLectureRecording() },
                )
            } else {
                // Шапка: заголовок + кнопка записи + закрытие HUD
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Brand.Accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_mic),
                            contentDescription = null,
                            tint = Brand.Accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Аудио-чернила",
                            style = MaterialTheme.typography.labelLarge,
                            color = Brand.Ink,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        Text(
                            if (tracks.isEmpty()) "Штрихи привяжутся к голосу"
                            else "Коснись штриха для повтора",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.InkSoft,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        Modifier
                            .height(28.dp)
                            .clip(CircleShape)
                            .background(Brand.Error)
                            .clickable(onClick = onRequestRecord)
                            .semantics { contentDescription = "Начать запись лекции" }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
                        Text(
                            "Запись",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { ctl.setAudioHudVisible(false) }
                            .semantics { contentDescription = "Скрыть аудио-панель" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = null,
                            tint = Brand.InkSoft,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                if (tracks.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tracks.forEach { t ->
                            val sel = t.id == activeTrack?.id
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) Brand.Accent else Brand.Ink.copy(alpha = 0.06f))
                                    .clickable {
                                        selectedTrackId = t.id
                                        if (audio.playingTrackId != t.id) ctl.playAudioTrack(t.id, 0)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    "${t.title} · ${LectureAudioController.formatTime(t.durationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sel) Brand.OnAccent else Brand.Ink,
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                if (activeTrack != null) {
                    TrackPlayerRow(
                        track = activeTrack,
                        audio = audio,
                        onTogglePlay = { ctl.togglePlayAudioTrack(activeTrack.id) },
                        onSeek = { targetMs ->
                            if (audio.playingTrackId == activeTrack.id) {
                                audio.seekTo(targetMs)
                            } else {
                                ctl.playAudioTrack(activeTrack.id, targetMs)
                            }
                        },
                        onCycleSpeed = { audio.cycleSpeed() },
                        onDelete = { confirmDeleteTrack = activeTrack },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingRow(
    elapsedMs: Long,
    paused: Boolean,
    level: Float,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "recPulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "recDotAlpha",
    )
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (paused) Brand.Theory else Brand.Error.copy(alpha = dotAlpha)),
        )
        LiveLevelBars(level = if (paused) 0.08f else level, color = if (paused) Brand.Theory else Brand.Error)
        Text(
            LectureAudioController.formatTime(elapsedMs),
            style = MaterialTheme.typography.labelLarge,
            color = Brand.Ink,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .height(28.dp)
                .clip(CircleShape)
                .background(Brand.Ink.copy(alpha = 0.08f))
                .clickable(onClick = onTogglePause)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (paused) "Продолжить" else "Пауза",
                style = MaterialTheme.typography.labelSmall,
                color = Brand.Ink,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box(
            Modifier
                .height(28.dp)
                .clip(CircleShape)
                .background(Brand.Error)
                .clickable(onClick = onStop)
                .semantics { contentDescription = "Остановить запись лекции" }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Стоп", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LiveLevelBars(level: Float, color: Color) {
    val weights = remember { floatArrayOf(0.55f, 0.9f, 1.0f, 0.78f, 0.48f) }
    Canvas(Modifier.width(24.dp).height(16.dp)) {
        val barW = size.width / 8f
        val gap = (size.width - barW * weights.size) / (weights.size - 1)
        weights.forEachIndexed { idx, w ->
            val h = (size.height * (0.22f + level * 0.78f * w)).coerceIn(3f, size.height)
            val x = idx * (barW + gap)
            val y = (size.height - h) * 0.5f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

@Composable
internal fun TrackPlayerRow(
    track: LectureAudioTrack,
    audio: LectureAudioController,
    onTogglePlay: () -> Unit,
    onSeek: (Int) -> Unit,
    onCycleSpeed: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val active = audio.playingTrackId == track.id
    val playing = active && audio.isPlaying
    val durMs = if (active && audio.playbackDurationMs > 0) audio.playbackDurationMs else track.durationMs.toInt().coerceAtLeast(1)
    val posMs = if (active) audio.playbackPosMs.coerceIn(0, durMs) else 0
    val frac = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Brand.Accent)
                    .clickable(onClick = onTogglePlay)
                    .semantics { contentDescription = if (playing) "Пауза" else "Воспроизвести" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (playing) "❚❚" else "▶",
                    color = Brand.OnAccent,
                    fontSize = if (playing) 10.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Slider(
                value = frac,
                onValueChange = { f ->
                    onSeek((f * durMs).toInt())
                },
                modifier = Modifier.weight(1f).height(24.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Brand.Accent,
                    activeTrackColor = Brand.Accent,
                    inactiveTrackColor = Brand.Ink.copy(alpha = 0.14f),
                ),
            )
            Box(
                Modifier
                    .height(24.dp)
                    .clip(CircleShape)
                    .background(Brand.Ink.copy(alpha = 0.07f))
                    .border(0.6.dp, Brand.Line.copy(alpha = 0.7f), CircleShape)
                    .clickable(onClick = onCycleSpeed)
                    .padding(horizontal = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                val spLabel = if (audio.playbackSpeed == 1f || audio.playbackSpeed == 2f) {
                    "${audio.playbackSpeed.toInt()}×"
                } else {
                    "${audio.playbackSpeed}×"
                }
                Text(spLabel, style = MaterialTheme.typography.labelSmall, color = Brand.Ink, fontWeight = FontWeight.SemiBold)
            }
            if (onDelete != null) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDelete)
                        .semantics { contentDescription = "Удалить аудиодорожку" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_trash),
                        contentDescription = null,
                        tint = Brand.InkSoft,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                track.title,
                style = MaterialTheme.typography.labelSmall,
                color = Brand.InkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${LectureAudioController.formatTime(posMs.toLong())} / ${LectureAudioController.formatTime(durMs.toLong())}",
                style = MaterialTheme.typography.labelSmall,
                color = Brand.InkSoft,
            )
        }
    }
}
