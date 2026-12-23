package com.example

import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.CommunicationCurriculum
import com.example.data.CurriculumLevelId
import com.example.data.CurriculumStageConfig
import com.example.data.LearnerProfile
import com.example.data.MultiRoleMissionCoordinator
import com.example.data.SkillDomainId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiRolePhase6BTest {

    @Test
    fun curriculum_hasSixVersionedLevelsAndRequiresEvidenceNotActivityCount() {
        assertEquals(6, CommunicationCurriculum.levels.size)
        assertEquals(
            listOf("Speak Freely", "Speak Clearly", "Express and Connect", "Think and Respond", "Present and Persuade", "Lead and Influence"),
            CommunicationCurriculum.levels.map { it.id.title }
        )

        // Single-role repeated assessments MUST NOT unlock L2+ (cross-context evidence required).
        val singleRoleStuck = CommunicationCurriculum.evaluateLevelStatus(
            stage = CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS,
            verifiedAssessmentCount = 10,
            distinctRolesWithEvidence = setOf(AIRoleId.FRIEND),
            hasAudienceOrParentEvidence = false
        )
        assertEquals(CurriculumLevelId.L1_SPEAK_FREELY, singleRoleStuck.unlockedUpTo)
        assertNotNull(singleRoleStuck.evidenceShortfall)

        // Adding distinct role contexts + audience/parent evidence unlocks L4/L5/L6 progressively.
        val unlockedL5 = CommunicationCurriculum.evaluateLevelStatus(
            stage = CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS,
            verifiedAssessmentCount = 6,
            distinctRolesWithEvidence = setOf(AIRoleId.FRIEND, AIRoleId.TEACHER, AIRoleId.AUDIENCE),
            hasAudienceOrParentEvidence = true
        )
        assertEquals(CurriculumLevelId.L5_PRESENT_PERSUADE, unlockedL5.unlockedUpTo)

        val earlyCap = CommunicationCurriculum.evaluateLevelStatus(
            stage = CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
            verifiedAssessmentCount = 9,
            distinctRolesWithEvidence = setOf(AIRoleId.COACH, AIRoleId.PAPA_LISTENER, AIRoleId.FRIEND),
            hasAudienceOrParentEvidence = true
        )
        assertEquals(CurriculumLevelId.L2_SPEAK_CLEARLY, earlyCap.unlockedUpTo)
    }

    @Test
    fun roleRotation_usesSameObjectiveWithUniqueQuestionsAcrossRoles() {
        val rotation = MultiRoleMissionCoordinator.buildRoleRotationPlan(
            stage = CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
            topic = "My School",
            maxAiRoles = 4
        )
        val aiSteps = rotation.steps.filter { it.roleId != null }
        assertEquals(4, aiSteps.size)
        // Last step is always the safe optional offline challenge
        assertEquals(null, rotation.steps.last().roleId)
        assertTrue(rotation.steps.last().label.contains("Offline"))

        // Questions must never repeat across roles
        val uniqueQuestions = aiSteps.map { it.uniqueQuestion.lowercase() }.toSet()
        assertEquals(aiSteps.size, uniqueQuestions.size)

        // All roles must be developmentally allowed for Young Storytellers (7-10)
        aiSteps.forEach { step ->
            assertTrue(AIRoleRegistry.isRoleAvailableForStage(step.roleId!!, CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS))
        }
    }

    @Test
    fun dailyMission_hasSingleObjectiveAndConvertsCleanlyForAllFourStages() {
        val stages = listOf("4-6" to 5, "7-9" to 8, "10-12" to 12, "16-18" to 17)
        stages.forEach { (band, _) ->
            val learner = LearnerProfile(id = "l_$band", displayName = "Ananya", ageBand = band, preferredLanguage = "Bilingual Hindi-English")
            val mission = MultiRoleMissionCoordinator.buildDailyMission(
                learner = learner,
                currentLevel = CurriculumLevelId.L1_SPEAK_FREELY,
                recentRolesUsed = listOf(AIRoleId.COACH),
                completedCount = 1
            )
            assertTrue(mission.learningObjective.isNotBlank())
            assertTrue(mission.offlineChallenge.isNotBlank())
            assertTrue(mission.completionRequirements.contains("pause", ignoreCase = true))
            assertTrue(AIRoleRegistry.isRoleAvailableForStage(mission.primaryRole, CurriculumStageConfig.stageForBand(band)))
            assertFalse(mission.prompts.isEmpty())

            // Must convert cleanly to ChildMissionPlan
            val plan = mission.toChildMissionPlan()
            assertEquals(mission.title, plan.title)
            assertEquals(mission.learningObjective, plan.objective)
        }
    }

    @Test
    fun weeklyPlan_respectsStageRoleLimitsAndFocusSkill() {
        val earlyLearner = LearnerProfile(id = "early", displayName = "Kabir", ageBand = "4-6")
        val plan = MultiRoleMissionCoordinator.buildWeeklyPlan(
            learner = earlyLearner,
            currentLevel = CurriculumLevelId.L1_SPEAK_FREELY,
            focusSkill = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
            completedRolesThisWeek = setOf(AIRoleId.PAPA_LISTENER)
        )
        val aiRoles = plan.rotationPlan.steps.mapNotNull { it.roleId }
        assertTrue(aiRoles.none { it == AIRoleId.DEBATE_PARTNER || it == AIRoleId.INTERVIEWER })
        assertTrue(plan.rotationPlan.steps.first { it.roleId == AIRoleId.PAPA_LISTENER }.completed)
        assertTrue(plan.recommendedFamilyParticipation.isNotBlank())
    }
}
