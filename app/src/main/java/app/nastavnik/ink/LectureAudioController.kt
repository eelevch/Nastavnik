package app.nastavnik.ink

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Локальный диктофон и плеер для режима «Аудио-чернила» на лекциях.
 *
 * Пишет экономичный AAC/M4A (24 кГц, 32 кбит/с моно ≈ 14 МБ/час), ведёт точный таймкод с учётом пауз,
 * выдаёт живой уровень сигнала для визуализатора и синхронизирует подсветку штрихов при воспроизведении.
 */
class LectureAudioController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPlaybackTick: (audioId: Long, positionMs: Int) -> Unit = { _, _ -> },
) {
    var isRecording by mutableStateOf(false)
        private set
    var isRecordingPaused by mutableStateOf(false)
        private set
    var recordingTrackId by mutableLongStateOf(0L)
        private set
    var recordingElapsedMs by mutableLongStateOf(0L)
        private set
    var inputLevel by mutableFloatStateOf(0f)
        private set

    var playingTrackId by mutableLongStateOf(0L)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var playbackPosMs by mutableIntStateOf(0)
        private set
    var playbackDurationMs by mutableIntStateOf(0)
        private set
    var playbackSpeed by mutableFloatStateOf(1f)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var accumulatedRecMs = 0L
    private var segmentStartUptime = 0L
    private var recTicker: Job? = null

    private var player: MediaPlayer? = null
    private var loadedTrackId = 0L
    private var playTicker: Job? = null

    /** Текущий точный таймкод активной записи (мс) для штамповки штриха, или `null`, если запись не идёт. */
    fun currentRecordingStamp(): Pair<Long, Int>? {
        if (!isRecording || recordingTrackId == 0L) return null
        val ms = currentRecordingOffsetMs().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return recordingTrackId to ms
    }

    fun currentRecordingOffsetMs(): Long {
        if (!isRecording) return 0L
        return if (isRecordingPaused) {
            accumulatedRecMs
        } else {
            accumulatedRecMs + (SystemClock.uptimeMillis() - segmentStartUptime).coerceAtLeast(0L)
        }
    }

    @Suppress("DEPRECATION")
    fun startRecording(trackId: Long, outFile: File): Boolean {
        stopPlayback()
        errorMessage = null
        if (isRecording) return false
        outFile.parentFile?.mkdirs()
        val mr = try {
            if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        } catch (e: Exception) {
            errorMessage = "Не удалось открыть микрофон"
            return false
        }
        return try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioChannels(1)
            mr.setAudioSamplingRate(24_000)
            mr.setAudioEncodingBitRate(32_000)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            recordingFile = outFile
            recordingTrackId = trackId
            accumulatedRecMs = 0L
            segmentStartUptime = SystemClock.uptimeMillis()
            recordingElapsedMs = 0L
            isRecordingPaused = false
            isRecording = true
            inputLevel = 0f

            recTicker?.cancel()
            recTicker = scope.launch {
                while (isActive && isRecording) {
                    recordingElapsedMs = currentRecordingOffsetMs()
                    val amp = if (isRecordingPaused) {
                        0f
                    } else {
                        val raw = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                        (raw / 14_000f).coerceIn(0f, 1f)
                    }
                    inputLevel = inputLevel * 0.45f + amp * 0.55f
                    delay(75L)
                }
            }
            true
        } catch (_: Exception) {
            runCatching { mr.release() }
            runCatching { outFile.delete() }
            recorder = null
            recordingFile = null
            errorMessage = "Не удалось начать запись лекции"
            false
        }
    }

    fun toggleRecordingPause(): Boolean {
        val mr = recorder ?: return false
        if (!isRecording) return false
        return try {
            if (isRecordingPaused) {
                mr.resume()
                segmentStartUptime = SystemClock.uptimeMillis()
                isRecordingPaused = false
            } else {
                accumulatedRecMs += (SystemClock.uptimeMillis() - segmentStartUptime).coerceAtLeast(0L)
                mr.pause()
                isRecordingPaused = true
                inputLevel = 0f
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Завершить запись. Возвращает `(trackId, durationMs)` если запись валидна (≥ 600 мс),
     * иначе безопасно удаляет слишком короткий/битый файл и возвращает `null`.
     */
    fun stopRecording(): Pair<Long, Long>? {
        if (!isRecording) return null
        val duration = currentRecordingOffsetMs()
        val id = recordingTrackId
        val file = recordingFile
        val mr = recorder

        recTicker?.cancel()
        recTicker = null
        isRecording = false
        isRecordingPaused = false
        recordingTrackId = 0L
        recordingElapsedMs = 0L
        inputLevel = 0f
        recorder = null
        recordingFile = null

        var stoppedCleanly = false
        if (mr != null) {
            stoppedCleanly = runCatching { mr.stop(); true }.getOrDefault(false)
            runCatching { mr.release() }
        }
        if (!stoppedCleanly || duration < MIN_VALID_RECORDING_MS || file == null || !file.exists() || file.length() < 512L) {
            runCatching { file?.delete() }
            return null
        }
        return id to duration
    }

    fun playTrack(trackId: Long, file: File, seekToMs: Int = 0): Boolean {
        errorMessage = null
        if (isRecording) return false
        if (!file.exists() || file.length() == 0L) {
            errorMessage = "Аудиофайл недоступен на этом устройстве"
            return false
        }
        try {
            val mp = if (player != null && loadedTrackId == trackId) {
                player!!
            } else {
                releasePlayerOnly()
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                    setOnCompletionListener {
                        this@LectureAudioController.isPlaying = false
                        playbackPosMs = playbackDurationMs
                        playTicker?.cancel()
                        onPlaybackTick(0L, -1)
                    }
                }.also {
                    player = it
                    loadedTrackId = trackId
                    playingTrackId = trackId
                    playbackDurationMs = it.duration.coerceAtLeast(1)
                }
            }
            val safeSeek = seekToMs.coerceIn(0, playbackDurationMs.coerceAtLeast(0))
            mp.seekTo(safeSeek)
            applySpeed(mp, playbackSpeed)
            mp.start()
            playingTrackId = trackId
            playbackPosMs = safeSeek
            isPlaying = true
            onPlaybackTick(trackId, safeSeek)
            startPlaybackTicker(trackId)
            return true
        } catch (_: Exception) {
            releasePlayerOnly()
            errorMessage = "Не удалось воспроизвести аудиодорожку"
            return false
        }
    }

    fun togglePlayPause(trackId: Long, file: File) {
        if (playingTrackId == trackId && player != null) {
            if (isPlaying) {
                runCatching { player?.pause() }
                isPlaying = false
                playTicker?.cancel()
                onPlaybackTick(0L, -1)
            } else {
                val restart = playbackPosMs >= (playbackDurationMs - 150).coerceAtLeast(0)
                val pos = if (restart) 0 else playbackPosMs
                playTrack(trackId, file, pos)
            }
        } else {
            playTrack(trackId, file, 0)
        }
    }

    fun seekTo(ms: Int) {
        val mp = player ?: return
        val clamped = ms.coerceIn(0, playbackDurationMs.coerceAtLeast(0))
        runCatching { mp.seekTo(clamped) }
        playbackPosMs = clamped
        if (isPlaying && playingTrackId != 0L) {
            onPlaybackTick(playingTrackId, clamped)
        }
    }

    fun cycleSpeed() {
        val idx = SPEEDS.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.05f }
        playbackSpeed = SPEEDS[(idx + 1) % SPEEDS.size]
        player?.let { mp ->
            if (isPlaying) applySpeed(mp, playbackSpeed)
        }
    }

    fun stopPlayback() {
        releasePlayerOnly()
        onPlaybackTick(0L, -1)
    }

    fun release() {
        stopRecording()
        stopPlayback()
    }

    private fun startPlaybackTicker(trackId: Long) {
        playTicker?.cancel()
        playTicker = scope.launch {
            while (isActive && isPlaying && playingTrackId == trackId) {
                val pos = runCatching { player?.currentPosition ?: playbackPosMs }.getOrDefault(playbackPosMs)
                playbackPosMs = pos
                onPlaybackTick(trackId, pos)
                delay(80L)
            }
        }
    }

    private fun applySpeed(mp: MediaPlayer, speed: Float) {
        runCatching {
            val params = PlaybackParams().setSpeed(speed)
            mp.playbackParams = params
        }
    }

    private fun releasePlayerOnly() {
        playTicker?.cancel()
        playTicker = null
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        loadedTrackId = 0L
        playingTrackId = 0L
        isPlaying = false
        playbackPosMs = 0
        playbackDurationMs = 0
    }

    companion object {
        private const val MIN_VALID_RECORDING_MS = 600L
        val SPEEDS = floatArrayOf(1f, 1.25f, 1.5f, 2f)

        fun formatTime(ms: Long): String {
            val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
            val min = totalSec / 60
            val sec = totalSec % 60
            return "%02d:%02d".format(min, sec)
        }
    }
}
