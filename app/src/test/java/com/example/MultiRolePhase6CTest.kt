package com.example

import com.example.audio.RoleVoiceCapabilities
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.AIRoleSessionManager
import com.example.data.CoachSession
import com.example.data.CoachStage
import com.example.data.LearnerProfile
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnOutput
import com.example.data.SkillDomainId
import com.example.data.VoiceTransportMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiRolePhase6CTest {

    @Test
    fun voiceCapabilities_neverFalselyClaimsSequentialFallbackIsRealtime() {
        val report = RoleVoiceCapabilities.currentReport(ttsReady = true)
        assertFalse(report.nativeRealtimeAvailable)
        assertEquals(VoiceTransportMode.TURN_BASED_VOICE, report.activeMode)
        assertFalse(report.activeMode.isNativeRealtime)
        assertTrue(report.modeDisplayLabel.contains("not real-time", ignoreCase = true))
        assertTrue(report.fallbackExplanation.contains("NOT yet enabled"))
        assertTrue(report.safetyGatingVerified)

        val textReport = RoleVoiceCapabilities.currentReport(ttsReady = false)
        assertEquals(VoiceTransportMode.TEXT_ONLY, textReport.activeMode)
        assertFalse(textReport.activeMode.isNativeRealtime)
    }

    @Test
    fun sessionManager_supportsPauseResumeSkipRepeatFinishEarlyWithoutPunishment() {
        val started = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.TEACHER,
            topic = "How plants make food",
            learningObjective = "Explain a concept in 3 clear steps",
            targetSkillDomain = SkillDomainId.S06_THINKING,
            language = "Bilingual Hindi-English",
            transportMode = VoiceTransportMode.TURN_BASED_VOICE
        )
        assertEquals(RoleSessionPhase.INTRO, started.phase)

        val afterTurn1 = AIRoleSessionManager.applyTurnResult(
            snapshot = started,
            requestedPhase = RoleSessionPhase.OPENING_TURN,
            turn = RoleTurnOutput(
                roleId = AIRoleId.TEACHER,
                greeting = "Hello! Let's practise explaining.",
                question = "How would you explain photosynthesis to a younger kid?"
            )
        )
        assertEquals(RoleSessionPhase.OPENING_TURN, afterTurn1.phase)
        assertEquals(1, afterTurn1.questionsAsked.size)

        val paused = AIRoleSessionManager.pause(afterTurn1)
        assertEquals(RoleSessionPhase.PAUSED, paused.phase)
        val resumed = AIRoleSessionManager.resume(paused)
        assertEquals(RoleSessionPhase.OPENING_TURN, resumed.phase)

        val repeated = AIRoleSessionManager.markRepeated(resumed)
        val skipped = AIRoleSessionManager.markSkipped(repeated)
        assertEquals(1, skipped.repeatedCount)
        assertEquals(1, skipped.skippedCount)

        val early = AIRoleSessionManager.finishEarly(skipped)
        assertEquals(RoleSessionPhase.REFLECTION_FEEDBACK, early.phase)
        assertTrue(early.finishedEarly)
        assertFalse(early.latestTurn?.feedback?.evidenceSufficient ?: true)
        assertTrue(early.latestTurn?.feedback?.encouragement.orEmpty().contains("okay", ignoreCase = true))
    }

    @Test
    fun sessionManager_safetyEscalationPausesAndOmitsRawTopicInPersistablePayload() {
        val learner = LearnerProfile(id = "kid_1", displayName = "Riya", ageBand = "7-9")
        val started = AIRoleSessionManager.beginSession(
            roleId = AIRoleId.FRIEND,
            topic = "A fun day",
            learningObjective = "Turn-taking practice",
            targetSkillDomain = SkillDomainId.S07_CONVERSATION,
            language = "English"
        )
        val escalated = AIRoleSessionManager.applyTurnResult(
            snapshot = started,
            requestedPhase = RoleSessionPhase.FOLLOW_UP_TURN,
            turn = RoleTurnOutput(
                roleId = AIRoleId.FRIEND,
                reaction = "Please talk with a trusted adult right away.",
                safetyEscalated = true,
                modelUsed = "child-safety-guard"
            )
        )
        assertEquals(RoleSessionPhase.SAFETY_PAUSE, escalated.phase)

        val payload = AIRoleSessionManager.toPersistableSummary(learner, escalated)
        assertEquals(CoachStage.SAFETY_PAUSE, payload.finalStage)
        assertTrue(payload.safetyEscalated)
        assertEquals("", payload.firstQuestion)
        assertTrue(payload.encodedTopic.contains("Paused session"))
        assertTrue(payload.encodedTopic.length <= 120)
        assertTrue(payload.encodedModelUsed.length <= 100)
        assertEquals(
            AIRoleId.FRIEND,
            AIRoleRegistry.decodeRoleFromCoachSession(
                CoachSession(topic = payload.encodedTopic, modelUsed = payload.encodedModelUsed)
            )
        )
    }
}
