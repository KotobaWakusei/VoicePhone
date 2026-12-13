package dev.ygkali.vocalchat.chat

import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * M3 语音条录制/播放（最小版）。
 * 录制：AAC in M4A（兼容 API30+），存 filesDir/chat_voices。
 * 播放：单实例 MediaPlayer，start 时自动停上一个。
 */
class ChatVoiceRecorder(private val outDir: () -> File) {
    var recordingPath: String? = null
        private set
    private var recorder: MediaRecorder? = null
    private var startedAt: Long = 0

    /** 开录；返回 false 表示启动失败（占用/无权限由调用方保证）。 */
    fun start(): Boolean {
        if (recorder != null) return false
        val dir = outDir().apply { mkdirs() }
        val file = File(dir, "voice-${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder()
        else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(48_000)
            r.setAudioSamplingRate(16_000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            recordingPath = file.absolutePath
            startedAt = System.currentTimeMillis()
            true
        } catch (t: Throwable) {
            runCatching { r.release() }
            false
        }
    }

    /** 停录，返回时长秒数（<1s 视为无效，删文件返回 0）。 */
    fun stop(): Int {
        val r = recorder ?: return 0
        recorder = null
        val path = recordingPath
        recordingPath = null
        val sec = ((System.currentTimeMillis() - startedAt) / 1000L).toInt().coerceIn(0, 300)
        return try {
            r.stop()
            r.release()
            if (sec < 1) { path?.let { File(it).delete() }; 0 } else sec
        } catch (t: Throwable) {
            runCatching { r.release() }
            path?.let { File(it).delete() }
            0
        }
    }

    fun cancel() {
        recorder?.let { runCatching { it.stop() }; runCatching { it.release() } }
        recorder = null
        recordingPath?.let { File(it).delete() }
        recordingPath = null
    }
}

class ChatVoicePlayer {
    private var player: MediaPlayer? = null
    var playingPath: String? = null
        private set

    /** 播放指定路径；再点同一个即停止。返回当前是否在播。 */
    fun toggle(path: String): Boolean {
        if (playingPath == path) { stop(); return false }
        stop()
        return try {
            val p = MediaPlayer()
            p.setDataSource(path)
            p.setOnCompletionListener { stop() }
            p.prepare()
            p.start()
            player = p
            playingPath = path
            true
        } catch (t: Throwable) {
            runCatching { player?.release() }
            player = null
            false
        }
    }

    /** M8a：播放一条角色语音（非 toggle），结束后回调 onDone。 */
    fun play(path: String, onDone: () -> Unit = {}) {
        stop()
        try {
            val p = MediaPlayer()
            p.setDataSource(path)
            p.setOnCompletionListener { stop(); onDone() }
            p.prepare()
            p.start()
            player = p
            playingPath = path
        } catch (t: Throwable) {
            runCatching { player?.release() }
            player = null
            onDone()
        }
    }

    fun stop() {
        player?.let { runCatching { it.stop() }; runCatching { it.release() } }
        player = null
        playingPath = null
    }
}
