package com.example.util

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

private const val REC_TAG = "AudioRecorder"

class AudioRecorderHelper(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun startRecording(): Result<Unit> {
        return try {
            stopAndCleanup()
            val file = File(context.cacheDir, "meridian_voice_${System.currentTimeMillis()}.m4a")
            outputFile = file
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
                setAudioEncodingBitRate(64000)
                setAudioSamplingRate(16000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(REC_TAG, "Failed to start audio recording", e)
            stopAndCleanup()
            Result.failure(e)
        }
    }

    fun stopAndReadBytes(): Result<ByteArray> {
        return try {
            recorder?.apply {
                stop()
                release()
            }
            recorder = null
            val bytes = outputFile?.takeIf { it.exists() }?.readBytes() ?: ByteArray(0)
            outputFile?.delete()
            outputFile = null
            if (bytes.isEmpty()) {
                Result.failure(IllegalStateException("Recorded audio clip was empty."))
            } else {
                Result.success(bytes)
            }
        } catch (e: Exception) {
            Log.e(REC_TAG, "Failed to stop recording", e)
            stopAndCleanup()
            Result.failure(e)
        }
    }

    fun stopAndCleanup() {
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }
}
