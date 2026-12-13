package app.financialgps.automation

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.math.abs
import kotlin.time.TimeSource

internal interface MicrophonePcm {
    fun read(samples: ShortArray): Int
    fun close()
}

internal fun offlineSpeech(
    transcriber: WhisperTranscriber,
    openAudio: suspend () -> MicrophonePcm,
): SpeechToTextEngine = object : SpeechToTextEngine {
    override val label = "Whisper Offline"
    override val usesSystemService = false
    override val available get() = transcriber.available

    override suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession {
        check(available)
        val audio = openAudio()
        val stopping = AtomicBoolean(false)
        val closed = AtomicBoolean(false)
        val audioClosed = AtomicBoolean(false)
        fun closeAudio() {
            if (audioClosed.compareAndSet(false, true)) audio.close()
        }
        val events = Channel<SpeechEvent>(Channel.BUFFERED, BufferOverflow.DROP_OLDEST)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val job = scope.launch {
            val raw = ShortArray(640)
            val buffer = FloatArray(16_000 * 30)
            var size = 0
            var speech = false
            var quiet = 0
            val startedAt = TimeSource.Monotonic.markNow()
            try {
                while (!stopping.get() && size + raw.size <= buffer.size && startedAt.elapsedNow().inWholeMilliseconds < 30_000) {
                    ensureActive()
                    val count = audio.read(raw)
                    if (count < 0) break
                    if (count == 0) {
                        delay(10)
                        continue
                    }
                    var peak = 0f
                    for (index in 0 until count) {
                        val sample = raw[index] / 32768f
                        buffer[size++] = sample
                        peak = maxOf(peak, abs(sample))
                    }
                    events.trySend(SpeechEvent.Level((peak * 4).coerceAtMost(1f)))
                    if (peak >= 0.035f) {
                        speech = true
                        quiet = 0
                    } else quiet += count
                    if (speech && quiet >= silenceMillis * 16) break
                }
                closeAudio()
                if (!speech || size == 0) events.trySend(SpeechEvent.Final(""))
                else {
                    val transcript = transcriber.text(buffer, size, vocabulary)
                    events.trySend(transcript?.let(SpeechEvent::Final)
                        ?: SpeechEvent.Failed("Offline speech recognition didn’t return a transcript. Try again."))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                events.trySend(SpeechEvent.Failed("Couldn’t finish offline speech recognition."))
            } finally {
                raw.fill(0)
                buffer.fill(0f)
                closeAudio()
                events.close()
            }
        }
        return object : SpeechSession {
            override val events = events.receiveAsFlow()
            override fun stop() { stopping.set(true) }
            override fun close() {
                if (closed.compareAndSet(false, true)) {
                    stopping.set(true)
                    closeAudio()
                    job.cancel()
                    scope.cancel()
                    events.cancel()
                }
            }
        }
    }
}
