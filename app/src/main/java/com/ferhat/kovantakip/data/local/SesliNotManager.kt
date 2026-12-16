package com.ferhat.kovantakip.data.local

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Arazide kaydedilen sesli notları uygulamanın özel dahili dizinine
 * (Context.getFilesDir()/sesli_notlar/ altına .m4a formatında) kaydeder ve oynatır.
 */
class SesliNotManager(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var activeRecordingFile: File? = null

    var isRecording: Boolean = false
        private set

    var isPlaying: Boolean = false
        private set

    var currentlyPlayingPath: String? = null
        private set

    fun startRecording(): String? {
        stopPlayback()
        val dir = File(context.filesDir, "sesli_notlar")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val outputFile = File(dir, "not_${System.currentTimeMillis()}.m4a")

        return try {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96000)
                setAudioSamplingRate(44100)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            activeRecordingFile = outputFile
            isRecording = true
            outputFile.absolutePath
        } catch (e: Exception) {
            releaseRecorder()
            if (outputFile.exists()) outputFile.delete()
            null
        }
    }

    fun stopRecording(): String? {
        if (!isRecording) return null
        val file = activeRecordingFile
        val path = file?.absolutePath
        return try {
            recorder?.stop()
            releaseRecorder()
            activeRecordingFile = null
            if (path != null && File(path).exists() && File(path).length() > 0L) {
                path
            } else {
                file?.delete()
                null
            }
        } catch (e: Exception) {
            releaseRecorder()
            activeRecordingFile = null
            file?.delete()
            null
        }
    }

    fun cancelRecording() {
        if (isRecording) {
            try {
                recorder?.stop()
            } catch (_: Exception) {
            }
        }
        releaseRecorder()
        activeRecordingFile?.delete()
        activeRecordingFile = null
    }

    fun startPlayback(filePath: String, onCompletion: () -> Unit): Boolean {
        stopPlayback()
        val file = File(filePath)
        if (!file.exists()) return false

        return try {
            val mediaPlayer = MediaPlayer().apply {
                setDataSource(filePath)
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                    onCompletion()
                }
                start()
            }
            player = mediaPlayer
            isPlaying = true
            currentlyPlayingPath = filePath
            true
        } catch (e: Exception) {
            stopPlayback()
            false
        }
    }

    fun stopPlayback() {
        try {
            player?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
        isPlaying = false
        currentlyPlayingPath = null
    }

    fun deleteFile(filePath: String?) {
        if (filePath.isNullOrBlank()) return
        if (currentlyPlayingPath == filePath) {
            stopPlayback()
        }
        val file = File(filePath)
        if (file.exists()) {
            file.delete()
        }
    }

    fun release() {
        cancelRecording()
        stopPlayback()
    }

    private fun releaseRecorder() {
        try {
            recorder?.reset()
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        isRecording = false
    }
}
