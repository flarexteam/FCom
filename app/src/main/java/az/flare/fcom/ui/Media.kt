package az.flare.fcom.ui

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    @Suppress("DEPRECATION")
    @SuppressLint("NewApi")
    fun start(): Boolean {
        val out = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = out
            startedAt = SystemClock.elapsedRealtime()
            true
        } catch (e: Exception) {
            r.release()
            out.delete()
            false
        }
    }

    fun stop(): Pair<String, Long>? {
        val r = recorder ?: return null
        val f = file
        recorder = null
        file = null
        val duration = SystemClock.elapsedRealtime() - startedAt
        return try {
            r.stop()
            r.release()
            f?.let { it.absolutePath to duration }
        } catch (e: RuntimeException) {
            r.release()
            f?.delete()
            null
        }
    }

    fun cancel() {
        val r = recorder ?: return
        val f = file
        recorder = null
        file = null
        runCatching { r.stop() }
        r.release()
        f?.delete()
    }
}

class VoicePlayer {
    private var player: MediaPlayer? = null

    var currentPath by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    fun toggle(path: String) {
        if (currentPath == path) {
            val p = player ?: return
            if (p.isPlaying) {
                p.pause()
                playing = false
            } else {
                p.start()
                applySpeed(p)
                playing = true
            }
            return
        }
        release()
        val p = MediaPlayer()
        try {
            p.setDataSource(path)
            p.prepare()
        } catch (e: Exception) {
            p.release()
            return
        }
        p.setOnCompletionListener {
            if (player === it) {
                it.release()
                player = null
                currentPath = null
                playing = false
                progress = 0f
            }
        }
        p.start()
        applySpeed(p)
        player = p
        currentPath = path
        playing = true
    }

    @JvmName("applySpeed")
    fun setSpeed(value: Float) {
        speed = value
        player?.let { if (it.isPlaying) applySpeed(it) }
    }

    fun tick() {
        val p = player ?: return
        if (p.isPlaying && p.duration > 0) progress = p.currentPosition.toFloat() / p.duration
    }

    fun release() {
        player?.release()
        player = null
        currentPath = null
        playing = false
        progress = 0f
    }

    private fun applySpeed(p: MediaPlayer) {
        runCatching { p.playbackParams = p.playbackParams.setSpeed(speed) }
    }
}