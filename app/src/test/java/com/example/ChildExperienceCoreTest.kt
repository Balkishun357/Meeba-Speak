package com.example

import com.example.audio.SpeakingAudioMetrics
import com.example.data.ChildFeedbackMapper
import com.example.data.ChildMissionSelector
import com.example.data.CurriculumStageConfig
import com.example.data.DailyMission
import com.example.data.LearnerProfile
import com.example.data.SpeechEvaluation
import com.example.data.StorytellingAcademyCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChildExperienceCoreTest {

    @Test
    fun ageBandsMapLosslesslyBetweenLegacy5AndCanonical4() {
        assertEquals(CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS, CurriculumStageConfig.stageForBand("4-6"))
        assertEquals(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForBand("7-9"))
        assertEquals(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS, CurriculumStageConfig.stageForBand("7-10"))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForBand("10-12"))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForBand("11-14"))
        assertEquals(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS, CurriculumStageConfig.stageForBand("13-15"))
        assertEquals(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForBand("15-18"))
        assertEquals(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS, CurriculumStageConfig.stageForBand("16-18"))

        // Firestore rules compatibility: every output stays inside legacy enum
        listOf("4-6", "7-9", "7-10", "10-12", "11-14", "13-15", "15-18", "16-18").forEach { raw ->
            val stored = CurriculumStageConfig.safeStorageBandFor(raw)
            assertTrue(
                "Stored value '$stored' must stay accepted by firestore.rules",
                stored in CurriculumStageConfig.LEGACY_FIRESTORE_BANDS
            )
        }
        assertNull(CurriculumStageConfig.legacyCompatibilityNote("4-6"))
        assertNotNull(CurriculumStageConfig.legacyCompatibilityNote("7-9"))
    }

    @Test
    fun missionAutoSelectorSupportsAllStagesAndPrefersIncompleteSafeMission() {
        val bands = listOf("4-6", "7-9", "10-12", "16-18")
        bands.forEach { band ->
            val learner = LearnerProfile(
                id = "l_$band",
                displayName = "Aarav",
                ageBand = band,
                preferredLanguage = "Bilingual Hindi-English",
                interests = listOf("cricket")
            )
            val autoPlan = ChildMissionSelector.selectTodayMission(learner, emptyList(), 0)
            assertTrue(autoPlan.title.isNotBlank())
            assertTrue(autoPlan.estimatedMinutes <= autoPlan.stage.maxDurationMin)
            assertTrue(autoPlan.prepChecklist.isNotEmpty())
            assertTrue(autoPlan.sampleStructure.isNotEmpty())
        }

        val learner = LearnerProfile(id = "l1", displayName = "Diya", ageBand = "7-9")
        val pendingMission = DailyMission(
            id = "m1",
            learnerId = "l1",
            title = "My Monsoon Story",
            objective = "Share beginning, middle, end",
            safetyPassed = true,
            completed = false,
            duration = "10 min"
        )
        val picked = ChildMissionSelector.selectTodayMission(learner, listOf(pendingMission), 2)
        assertEquals("My Monsoon Story", picked.title)
        assertEquals("m1", picked.sourceMissionId)
    }

    @Test
    fun storytellingCatalogContainsAllEightInteractiveActivities() {
        assertEquals(8, StorytellingAcademyCatalog.activities.size)
        CurriculumStageConfig.CurriculumStage.entries.forEach { stage ->
            assertTrue(StorytellingAcademyCatalog.activitiesForStage(stage).isNotEmpty())
        }
    }

    @Test
    fun childFeedbackStripsTechnicalTokensCapsTipsAtTwoAndSeparatesInsufficientEvidence() {
        val eval = SpeechEvaluation(
            id = "ev1",
            learnerId = "l1",
            ageBand = "7-9",
            language = "Bilingual Hindi-English",
            audioFeaturesSummary = "duration=12s, audio_note=Soft volume (do not penalise)",
            strengths = listOf("Clear ideas under RUB-SB-02!", "Great bilingual flow"),
            improvementTargets = listOf(
                mapOf("targetSkill" to "Pacing", "action" to "Pause gently between scenes {score:2}"),
                mapOf("targetSkill" to "Detail", "action" to "Add one describing word"),
                mapOf("targetSkill" to "Third tip", "action" to "Should be dropped because max 2")
            ),
            scores = emptyList(),
            evaluationQuality = mapOf("evidenceSufficiency" to "INSUFFICIENT")
        )

        val friendly = ChildFeedbackMapper.fromEvaluation(eval, "Meera")
        assertTrue(friendly.isInsufficientEvidence)
        assertEquals(2, friendly.gentleTips.size)
        assertFalse(friendly.strengths.joinToString().contains("RUB-SB-02"))
        assertFalse(friendly.gentleTips.joinToString().contains("{score:2}"))
        assertTrue(friendly.audioObservationNote.contains("never take points off"))
    }

    @Test
    fun rewardsAreEffortBasedWithZeroLeaderboards() {
        val learner = LearnerProfile(id = "l1", displayName = "Kabir", ageBand = "7-9", preferredLanguage = "Hindi")
        val doneMission = DailyMission(id = "m1", learnerId = "l1", completed = true, language = "Hindi")
        val rewards = ChildFeedbackMapper.buildRewardsSummary(learner, listOf(doneMission), emptyList(), emptyList())
        assertTrue(rewards.totalStars > 0)
        assertTrue(rewards.badges.any { it.id == "first_voice" && it.unlocked })
        assertTrue(rewards.badges.any { it.id == "bilingual_explorer" && it.unlocked })
    }

    @Test
    fun audioMetricsDetectsPausesAndDoesNotPenalizeSoftVolume() {
        val softSamples = List(20) { 600 } // Soft quiet voice
        val softMetrics = SpeakingAudioMetrics.compute(durationMs = 2000L, amplitudeSamples = softSamples)
        assertTrue(softMetrics.available)
        assertEquals(2, softMetrics.durationSeconds)
        assertEquals("Soft volume (do not penalise)", softMetrics.clarityNote)

        val speechWithPause = List(10) { 5000 } + List(6) { 200 } + List(10) { 4800 }
        val pauseMetrics = SpeakingAudioMetrics.compute(durationMs = 2600L, amplitudeSamples = speechWithPause)
        assertEquals(1, pauseMetrics.pauseCount)
        assertEquals(600, pauseMetrics.avgPauseMs)
        assertEquals("Clear recording", pauseMetrics.clarityNote)
    }

    @Test
    fun storytellingRubricAlwaysAlignsWithLearnerStorageAgeBand() {
        val teen = LearnerProfile(id = "t1", displayName = "Riya", ageBand = "16-18")
        val early = LearnerProfile(id = "e1", displayName = "Anay", ageBand = "4-6")

        val teenDescribe = StorytellingAcademyCatalog.activities.first { it.id == "ST-04" } // base RUB-EE-01
        val teenPlan = ChildMissionSelector.fromStorytellingActivity(teenDescribe, teen)
        assertTrue(
            "16-18 teen must not receive an Early Explorers RUB-EE rubric, got ${teenPlan.rubricId}",
            teenPlan.rubricId.startsWith("RUB-CC-")
        )

        val earlyComplete = StorytellingAcademyCatalog.activities.first { it.id == "ST-02" } // base RUB-SB-02
        val earlyPlan = ChildMissionSelector.fromStorytellingActivity(earlyComplete, early)
        assertTrue(
            "4-6 learner must receive an Early Explorers RUB-EE rubric, got ${earlyPlan.rubricId}",
            earlyPlan.rubricId.startsWith("RUB-EE-")
        )
    }

    @Test
    fun rewardsPreventDoubleCountingDuplicateFarmingAndUnearnedLanguageBadges() {
        val learnerNoActivity = LearnerProfile(
            id = "l0",
            displayName = "Ira",
            ageBand = "7-9",
            preferredLanguage = "Bilingual Hindi-English"
        )
        val zeroRewards = ChildFeedbackMapper.buildRewardsSummary(learnerNoActivity, emptyList(), emptyList(), emptyList())
        assertEquals(0, zeroRewards.totalStars)
        assertFalse(zeroRewards.badges.first { it.id == "bilingual_explorer" }.unlocked)

        val completedMission = DailyMission(id = "m1", learnerId = "l0", completed = true, language = "English")
        val linkedVerifiedEval = SpeechEvaluation(
            id = "e1",
            learnerId = "l0",
            missionId = "m1",
            language = "English",
            transcriptPreview = "Today I saw a bird in the park",
            scores = listOf(mapOf("dimensionKey" to "task_completion", "status" to "SCORED", "score" to 3)),
            evaluationQuality = mapOf("evidenceSufficiency" to "SUFFICIENT")
        )
        val duplicateSameTranscript = linkedVerifiedEval.copy(id = "e2", missionId = "")
        val insufficientEval = SpeechEvaluation(
            id = "e3",
            learnerId = "l0",
            language = "English",
            transcriptPreview = "uh",
            scores = emptyList(),
            evaluationQuality = mapOf("evidenceSufficiency" to "INSUFFICIENT")
        )

        val rewards = ChildFeedbackMapper.buildRewardsSummary(
            learner = learnerNoActivity,
            missions = listOf(completedMission),
            evaluations = listOf(linkedVerifiedEval, duplicateSameTranscript, insufficientEval),
            coachSessions = emptyList()
        )
        // m1 + linked e1 + duplicate same-transcript e2 + insufficient e3 MUST equal exactly 1 unique verified practice!
        assertEquals(7, rewards.totalStars) // 1 activity * 2 + 1 badge (first_voice) * 5
        assertFalse(rewards.badges.first { it.id == "retry_champ" }.unlocked)
        assertFalse(rewards.badges.first { it.id == "bilingual_explorer" }.unlocked)
        assertTrue(rewards.badges.first { it.id == "first_voice" }.unlocked)
    }

    @Test
    fun parentAccessGateFailsClosedWhenLockedOrExpired() {
        assertFalse(com.example.auth.ParentAccessGate.isSessionUnlocked(0L, nowMs = 1000L))
        assertFalse(com.example.auth.ParentAccessGate.isSessionUnlocked(1000L, nowMs = 1000L))
        assertTrue(com.example.auth.ParentAccessGate.isSessionUnlocked(5000L, nowMs = 1000L))
    }
}
