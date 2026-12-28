package com.example.audio

import com.example.ai.LiveModelSessionTransport
import com.example.ai.LiveRoleConversationEngine
import com.example.ai.LiveSessionConnector
import com.example.ai.LiveSessionStartRequest
import com.example.ai.LiveVoiceActivityType
import com.example.data.AIRoleId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

class LiveAudioVolumeRoutingTest {

    @Test
    fun routingPolicy_routesToSpeakerOnlyWhenNoHeadsetOrBluetoothConnected() {
        assertTrue(
            LiveAudioRoutingPolicy.shouldRouteToSpeaker(
                hasWiredOrUsbHeadset = false,
                hasBluetoothCommDevice = false
            )
        )
        assertFalse(
            LiveAudioRoutingPolicy.shouldRouteToSpeaker(
                hasWiredOrUsbHeadset = true,
                hasBluetoothCommDevice = false
            )
        )
        assertFalse(
            LiveAudioRoutingPolicy.shouldRouteToSpeaker(
                hasWiredOrUsbHeadset = false,
                hasBluetoothCommDevice = true
            )
        )
        assertFalse(
            LiveAudioRoutingPolicy.shouldRouteToSpeaker(
                hasWiredOrUsbHeadset = true,
                hasBluetoothCommDevice = true
            )
        )
    }

    @Test
    fun pcmDiagnostics_computesAccurateStatsWithoutMutatingSamples() {
        val silence = ByteArray(960)
        val silenceStats = LivePcmDiagnostics.computePcm16Stats(silence)
        assertEquals(480, silenceStats.sampleCount)
        assertEquals(0, silenceStats.peakAbs)
        assertEquals(0f, silenceStats.rmsNormalized, 0.0001f)

        val sine = createPcm16SineWave(sampleCount = 480, amplitude = 16_384, frequencyHz = 440.0)
        val originalCopy = sine.copyOf()
        val sineStats = LivePcmDiagnostics.computePcm16Stats(sine)

        assertArrayEquals("Diagnostics must never mutate PCM bytes", originalCopy, sine)
        assertEquals(480, sineStats.sampleCount)
        assertTrue("Expected peak near 16384, got ${sineStats.peakAbs}", sineStats.peakAbs in 16_000..16_385)
        // RMS of 0.5 amplitude sine wave is 0.5 / sqrt(2) ~= 0.3535
        assertEquals(0.3535f, sineStats.rmsNormalized, 0.02f)

        val emptyStats = LivePcmDiagnostics.computePcm16Stats(ByteArray(1))
        assertEquals(0, emptyStats.sampleCount)
    }

    @Test
    fun engine_passesIdenticalUnmodifiedPcmToPlayback_acrossCoachPapaAndMummy() = runBlocking {
        val samplePcm = createPcm16SineWave(sampleCount = 240, amplitude = 12_000, frequencyHz = 330.0)
        val roles = listOf(
            AIRoleId.COACH,
            AIRoleId.PAPA_LISTENER,
            AIRoleId.MUMMY_QUESTIONER
        )
        val capturedByRole = mutableMapOf<AIRoleId, ByteArray>()

        for (roleId in roles) {
            val played = mutableListOf<ByteArray>()
            val fakeAudio = object : LiveAudioDuplexTransport {
                override var isCapturing: Boolean = false
                override val isMuted: Boolean = false
                override fun startCapture(
                    onAudioChunk: suspend (ByteArray) -> Unit,
                    onMicLevel: (Float) -> Unit,
                    onError: (String) -> Unit
                ): Result<Unit> {
                    isCapturing = true
                    return Result.success(Unit)
                }
                override fun setMuted(muted: Boolean) {}
                override fun enqueuePlaybackPcm(pcm24kBytes: ByteArray) {
                    played.add(pcm24kBytes.copyOf())
                }
                override fun interruptPlayback() {}
                override fun stopAll() {
                    isCapturing = false
                }
            }
            val transport = object : LiveModelSessionTransport {
                private var onAudio: ((ByteArray) -> Unit)? = null
                val attached = CompletableDeferred<Unit>()
                val closed = CompletableDeferred<Unit>()
                override suspend fun sendOpeningCue(cue: String) {}
                override suspend fun sendAudioPcm16k(pcmBytes: ByteArray) {}
                override suspend fun close() { closed.complete(Unit) }
                override suspend fun collectServerMessages(
                    onAudioPcm24k: (ByteArray) -> Unit,
                    onInputTranscription: suspend (String) -> Unit,
                    onOutputTranscription: suspend (String) -> Unit,
                    onInterrupted: () -> Unit,
                    onTurnComplete: suspend () -> Unit,
                    onGoAway: (Long?) -> Unit,
                    onVoiceActivity: (LiveVoiceActivityType) -> Unit
                ) {
                    onAudio = onAudioPcm24k
                    attached.complete(Unit)
                    closed.await()
                }
                suspend fun emit(pcm: ByteArray) {
                    attached.await()
                    onAudio?.invoke(pcm)
                }
            }

            val engine = LiveRoleConversationEngine(
                audioTransport = fakeAudio,
                connector = LiveSessionConnector { _, _, _ -> transport },
                parentScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            )
            val res = engine.startSession(
                request = LiveSessionStartRequest(
                    roleId = roleId,
                    topic = "My school day",
                    learningObjective = "Speak clearly",
                    preferredLanguage = "Bilingual Hindi-English",
                    missionContext = "Warm-up",
                    ageBand = "7-9",
                    learnerName = "Aarav",
                    learnerId = "kid_audio_test"
                ),
                isConsentGranted = { true }
            )
            assertTrue("startSession failed for $roleId", res.isSuccess)
            transport.emit(samplePcm.copyOf())
            assertEquals("Expected one PCM chunk for $roleId", 1, played.size)
            assertArrayEquals("PCM bytes must be unmodified for $roleId", samplePcm, played.first())
            capturedByRole[roleId] = played.first()
            engine.finishSession()
        }

        // Confirm identical PCM playback pass-through across Coach, Papa, and Mummy.
        assertArrayEquals(capturedByRole.getValue(AIRoleId.COACH), capturedByRole.getValue(AIRoleId.PAPA_LISTENER))
        assertArrayEquals(capturedByRole.getValue(AIRoleId.COACH), capturedByRole.getValue(AIRoleId.MUMMY_QUESTIONER))
    }

    @Test
    fun controller_preservesDefaultNoArgConstructionAndAudioContract() {
        val controller = LiveAudioDuplexController()
        assertFalse(controller.isCapturing)
        assertFalse(controller.isMuted)
        assertEquals(16_000, LiveAudioDuplexController.INPUT_SAMPLE_RATE_HZ)
        assertEquals(24_000, LiveAudioDuplexController.OUTPUT_SAMPLE_RATE_HZ)
        assertEquals("audio/pcm;rate=16000", LiveAudioDuplexController.INPUT_MIME_TYPE)
    }

    private fun createPcm16SineWave(
        sampleCount: Int,
        amplitude: Int,
        frequencyHz: Double,
        sampleRateHz: Int = LiveAudioDuplexController.OUTPUT_SAMPLE_RATE_HZ
    ): ByteArray {
        val bytes = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val angle = 2.0 * PI * frequencyHz * i / sampleRateHz
            val sample = (sin(angle) * amplitude).roundToInt().coerceIn(-32768, 32767)
            bytes[i * 2] = (sample and 0xFF).toByte()
            bytes[i * 2 + 1] = ((sample ushr 8) and 0xFF).toByte()
        }
        return bytes
    }
}
