package com.geminikeyboard.ime

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Records 16kHz 16-bit mono PCM audio and wraps it as WAV.
 * Tracks peak amplitude and duration to prevent sending silence/noise to Gemini.
 */
class AudioRecorderHelper {

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private val pcmStream = ByteArrayOutputStream()
    private var startTimeMs: Long = 0L

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var lastMaxRms: Int = 0
        private set

    @Volatile
    var lastDurationMs: Long = 0L
        private set

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        liveChunkCallback: ((ByteArray) -> Unit)? = null,
        onAmplitude: (Int) -> Unit = {},
        onError: (String) -> Unit = {}
    ): Boolean {
        if (isRecording) return false

        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            onError("میکروفون دستگاه قابل راه‌اندازی نیست.")
            return false
        }

        val bufferSize = maxOf(minBuf * 2, 4096)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            )
        } catch (e: Exception) {
            onError("خطا در دسترسی به میکروفون: ${e.localizedMessage}")
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("مقداردهی میکروفون ناموفق بود. مجوز میکروفون را بررسی کنید.")
            return false
        }

        synchronized(pcmStream) { pcmStream.reset() }
        audioRecord = recorder
        lastMaxRms = 0
        lastDurationMs = 0L
        startTimeMs = System.currentTimeMillis()
        isRecording = true
        recorder.startRecording()

        recordingJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(bufferSize)
            while (isActive && isRecording) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    val rms = computeRms(buffer, read)
                    if (rms > lastMaxRms) lastMaxRms = rms
                    onAmplitude(rms)
                    synchronized(pcmStream) {
                        pcmStream.write(buffer, 0, read)
                    }
                }
            }
        }
        return true
    }

    fun stopAndGetWav(): ByteArray {
        isRecording = false
        lastDurationMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        recordingJob?.cancel()
        recordingJob = null

        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null

        val pcmData = synchronized(pcmStream) {
            val bytes = pcmStream.toByteArray()
            pcmStream.reset()
            bytes
        }
        if (pcmData.size < 3200) return ByteArray(0)
        return wrapPcmAsWav(pcmData)
    }

    fun hasValidSpeech(): Boolean {
        return lastDurationMs >= 350L && lastMaxRms >= MIN_SPEECH_RMS
    }

    fun cancel() {
        isRecording = false
        recordingJob?.cancel()
        recordingJob = null
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
        synchronized(pcmStream) { pcmStream.reset() }
    }

    private fun computeRms(data: ByteArray, length: Int): Int {
        var sum = 0.0
        val sampleCount = length / 2
        if (sampleCount == 0) return 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((data[i + 1].toInt() shl 8) or (data[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
            i += 2
        }
        return sqrt(sum / sampleCount).toInt()
    }

    private fun wrapPcmAsWav(pcm: ByteArray): ByteArray {
        val totalDataLen = pcm.size + 36
        val byteRate = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)

        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(totalDataLen)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(CHANNELS.toShort())
        header.putInt(SAMPLE_RATE)
        header.putInt(byteRate)
        header.putShort((CHANNELS * BITS_PER_SAMPLE / 8).toShort())
        header.putShort(BITS_PER_SAMPLE.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(pcm.size)

        val wav = ByteArray(44 + pcm.size)
        System.arraycopy(header.array(), 0, wav, 0, 44)
        System.arraycopy(pcm, 0, wav, 44, pcm.size)
        return wav
    }

    companion object {
        private const val SAMPLE_RATE = 16000
        private const val CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val MIN_SPEECH_RMS = 260
    }
}
