package app.financialgps.automation

import app.financialgps.domain.FeatureFlag
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@Volatile private var models: NativeModels? = null

internal fun androidNativeModels(context: Context): NativeModels = models ?: synchronized(AndroidFinanceStore) {
    models ?: NativeModels(
        File(context.noBackupFilesDir, "automation-models"),
        canDownload = {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            connectivity?.getNetworkCapabilities(connectivity.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        },
        usableMemory = { minimum ->
            val power = context.getSystemService(PowerManager::class.java)
            val activity = context.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo()
            activity?.getMemoryInfo(memory)
            power?.isPowerSaveMode != true && memory.availMem >= minimum
        },
        enabled = { pack ->
            AndroidFinanceStore.open(context).featureFlags.isEnabled(
                if (pack == ModelPack.QWEN) FeatureFlag.QWEN else FeatureFlag.WHISPER,
            )
        },
    ).also { models = it }
}

internal fun androidWhisperSpeech(permission: suspend () -> Boolean, transcriber: WhisperTranscriber): SpeechToTextEngine =
    offlineSpeech(transcriber) {
        if (!permission()) throw MicrophonePermissionDenied()
        openAndroidPcm()
    }

@SuppressLint("MissingPermission") // Checked before opening the recorder.
private fun openAndroidPcm(): MicrophonePcm {
    val sampleRate = 16_000
    val minimum = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 4_096))
    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED)
        recorder.startRecording()
    } catch (error: Exception) {
        recorder.release()
        throw error
    }
    return object : MicrophonePcm {
        private val closed = AtomicBoolean()
        override fun read(samples: ShortArray) = recorder.read(samples, 0, samples.size)
        override fun close() {
            if (closed.compareAndSet(false, true)) {
                runCatching { recorder.stop() }
                recorder.release()
            }
        }
    }
}
