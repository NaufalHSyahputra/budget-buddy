package app.financialgps.automation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class VoiceSpeechTest {
    @Test
    fun unavailableSpeechEngineIsNeverSelected() {
        fun speech(available: Boolean) = object : SpeechToTextEngine {
            override val label = "Synthetic"
            override val available = available
            override val usesSystemService = false
            override suspend fun listen(silenceMillis: Long, vocabulary: String): SpeechSession = error("Selection only")
        }
        val unavailable = speech(false)
        val available = speech(true)
        assertNull(AutomationPlatform(systemSpeech = unavailable).speech("SYSTEM"))
        assertSame(available, AutomationPlatform(systemSpeech = unavailable, whisper = available).speech("SYSTEM"))
        assertSame(available, AutomationPlatform(systemSpeech = available, whisper = unavailable).speech("WHISPER_LOCAL"))
    }

    @Test
    fun firstTerminalEventWinsAndClosesSpeech() = runBlocking {
        val partial = SpeechEvent.Partial("transfer")
        val final = SpeechEvent.Final("transfer 25000")
        val recording = Recording(flowOf(partial, final, SpeechEvent.Final("duplicate"), SpeechEvent.Failed("late")))
        val updates = mutableListOf<SpeechEvent>()
        assertEquals(final, recording.awaitTerminal(updates::add))
        assertEquals(listOf<SpeechEvent>(partial), updates)
        assertEquals(1, recording.closes)

        val failure = SpeechEvent.Failed("Microphone permission is required")
        val denied = Recording(flowOf(failure, final))
        assertEquals(failure, denied.awaitTerminal { fail("Unexpected update") })
        assertEquals(1, denied.closes)
    }

    @Test
    fun cancelledSessionWithPartialTextClosesWithoutSubmitting() = runBlocking {
        val receivedPartial = CompletableDeferred<Unit>()
        val recording = Recording(flow {
            emit(SpeechEvent.Partial("draft speech"))
            awaitCancellation()
        })
        val pending = async {
            recording.awaitTerminal { receivedPartial.complete(Unit) }
            fail("Cancelled speech produced a result")
        }
        withTimeout(1_000) { receivedPartial.await() }
        pending.cancelAndJoin()
        assertEquals(1, recording.closes)
    }

    @Test
    fun offlineCaptureClosesMicrophoneBeforeTranscriptionAndReportsFailure() = runBlocking {
        var closes = 0
        var reads = 0
        val audio = object : MicrophonePcm {
            override fun read(samples: ShortArray): Int {
                if (reads++ > 0) return -1
                samples[0] = 16_384
                return 1
            }
            override fun close() { closes++ }
        }
        val speech = offlineSpeech(object : WhisperTranscriber {
            override val available = true
            override suspend fun text(pcm: FloatArray, count: Int, vocabulary: String): String? {
                assertEquals(1, closes)
                assertEquals(1, count)
                assertEquals(.5f, pcm[0])
                return null
            }
        }, { audio })
        val result = withTimeout(2_000) { speech.listen(1_500, "").awaitTerminal {} }
        assertIs<SpeechEvent.Failed>(result)
        assertEquals(1, closes)
    }

    private class Recording(override val events: Flow<SpeechEvent>) : SpeechSession {
        var closes = 0
        override fun stop() = Unit
        override fun close() { closes++ }
    }
}
