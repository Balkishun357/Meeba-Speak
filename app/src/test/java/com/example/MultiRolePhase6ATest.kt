package com.example

import com.example.ai.RolePromptFactory
import com.example.ai.RoleTurnValidator
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.CoachSession
import com.example.data.CurriculumStageConfig
import com.example.data.EvidenceContextType
import com.example.data.RoleSelectionEngine
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnRequest
import com.example.data.SkillDomainId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultiRolePhase6ATest {

    @Test
    fun roleRegistry_containsAllEightSpecialisedRolesWithMetadata() {
        assertEquals(9, AIRoleRegistry.roles.size)
        assertEquals(AIRoleId.entries.toSet(), AIRoleRegistry.roles.map { it.id }.toSet())
        AIRoleRegistry.roles.forEach { role ->
            assertTrue("${role.id} missing tagline", role.tagline.isNotBlank())
            assertTrue("${role.id} missing personality", role.personality.isNotBlank())
            assertTrue("${role.id} missing pedagogicalResponsibility", role.pedagogicalResponsibility.isNotBlank())
            assertTrue("${role.id} missing learningObjective", role.learningObjective.isNotBlank())
            assertTrue("${role.id} missing primarySkillDomains", role.primarySkillDomains.isNotEmpty())
            assertTrue("${role.id} missing safetyConstraints", role.safetyConstraints.size >= 8)
            assertTrue("${role.id} missing simulation label", role.id.simulationLabel.contains("Simulation", ignoreCase = true))
        }
        assertEquals(EvidenceContextType.AI_AUDIENCE_SIMULATION, AIRoleRegistry.roleById(AIRoleId.AUDIENCE).evidenceContextType)
    }

    @Test
    fun ageStageAvailability_enforcesDevelopmentalGatingAcrossAllFourStages() {
        val early = AIRoleRegistry.rolesForStage(CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS).map { it.id }.toSet()
        assertEquals(setOf(AIRoleId.COACH, AIRoleId.PAPA_LISTENER, AIRoleId.MUMMY_QUESTIONER, AIRoleId.FRIEND, AIRoleId.STORYTELLING_COACH), early)
        assertFalse(AIRoleRegistry.isRoleAvailableForAge(AIRoleId.DEBATE_PARTNER, 5))
        assertFalse(AIRoleRegistry.isRoleAvailableForAge(AIRoleId.INTERVIEWER, 6))

        val young = AIRoleRegistry.rolesForStage(CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS).map { it.id }.toSet()
        assertTrue(AIRoleId.TEACHER in young)
        assertTrue(AIRoleId.INTERVIEWER in young)
        assertTrue(AIRoleId.AUDIENCE in young)
        assertFalse(AIRoleId.DEBATE_PARTNER in young)

        val rising = AIRoleRegistry.rolesForStage(CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS).map { it.id }.toSet()
        assertEquals(9, rising.size)
        assertTrue(AIRoleId.DEBATE_PARTNER in rising)

        val leaders = AIRoleRegistry.rolesForStage(CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS).map { it.id }.toSet()
        assertTrue(AIRoleId.INTERVIEWER in leaders)
        assertTrue(AIRoleId.AUDIENCE in leaders)
        assertTrue(AIRoleId.DEBATE_PARTNER in leaders)
        assertFalse(AIRoleId.PAPA_LISTENER in leaders)
        assertFalse(AIRoleId.MUMMY_QUESTIONER in leaders)
    }

    @Test
    fun rolePrompts_enforceAntiImpersonationAndLanguageRules() {
        val papaPrompt = RolePromptFactory.buildSystemInstruction(
            AIRoleRegistry.roleById(AIRoleId.PAPA_LISTENER),
            CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS
        )
        assertTrue(papaPrompt.contains("NEVER claim to be the child's actual father"))

        val mummyPrompt = RolePromptFactory.buildSystemInstruction(
            AIRoleRegistry.roleById(AIRoleId.MUMMY_QUESTIONER),
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS
        )
        assertTrue(mummyPrompt.contains("NEVER claim to be the child's actual mother"))

        val friendPrompt = RolePromptFactory.buildSystemInstruction(
            AIRoleRegistry.roleById(AIRoleId.FRIEND),
            CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS
        )
        assertTrue(friendPrompt.contains("NEVER claim genuine human friendship"))

        val teacherPrompt = RolePromptFactory.buildSystemInstruction(
            AIRoleRegistry.roleById(AIRoleId.TEACHER),
            CurriculumStageConfig.CurriculumStage.RISING_SPEAKERS
        )
        assertTrue(teacherPrompt.contains("Do NOT solve homework"))

        val audiencePrompt = RolePromptFactory.buildSystemInstruction(
            AIRoleRegistry.roleById(AIRoleId.AUDIENCE),
            CurriculumStageConfig.CurriculumStage.FUTURE_LEADERS
        )
        assertTrue(audiencePrompt.contains("NEVER mock, boo, humiliate"))

        val hindiTurn = RolePromptFactory.buildTurnPrompt(
            RoleTurnRequest(
                roleId = AIRoleId.COACH,
                phase = RoleSessionPhase.FOLLOW_UP_TURN,
                ageBand = "7-9",
                preferredLanguage = "Hindi",
                topic = "मेरा स्कूल",
                learningObjective = "Explain favourite part clearly",
                targetSkillDomain = SkillDomainId.S01_SPEAKING_FUNDAMENTALS,
                priorQuestions = listOf("आपको स्कूल में सबसे अच्छा क्या लगता है?"),
                childResponses = listOf("मुझे साइंस लैब बहुत पसंद है।")
            ),
            learnerName = "Aarav"
        )
        assertTrue(hindiTurn.contains("Devanagari"))
        assertTrue(hindiTurn.contains("DO NOT repeat any previous question"))
    }

    @Test
    fun roleSelection_rotatesAwayFromRecentRoleAndRespectsStage() {
        val firstPick = RoleSelectionEngine.selectRole(
            stage = CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
            targetSkill = SkillDomainId.S07_CONVERSATION,
            recentRolesUsed = emptyList(),
            topicHint = "My school game"
        )
        val rotatedPick = RoleSelectionEngine.selectRole(
            stage = CurriculumStageConfig.CurriculumStage.YOUNG_STORYTELLERS,
            targetSkill = SkillDomainId.S07_CONVERSATION,
            recentRolesUsed = listOf(firstPick.primaryRole),
            topicHint = "My school game"
        )
        assertNotEquals(firstPick.primaryRole, rotatedPick.primaryRole)

        // Requesting Debate Partner for age 4-6 must NOT honor disallowed role
        val earlyPick = RoleSelectionEngine.selectRole(
            stage = CurriculumStageConfig.CurriculumStage.EARLY_EXPLORERS,
            preferredRole = AIRoleId.DEBATE_PARTNER
        )
        assertNotEquals(AIRoleId.DEBATE_PARTNER, earlyPick.primaryRole)
    }

    @Test
    fun roleTurnValidator_rejectsBareDoneAndFlagsImpersonation() {
        val genericFeedback = """
            {
              "greeting": "",
              "reaction": "",
              "question": "",
              "hint": "",
              "micro_coaching_tip": "",
              "feedback": {
                "evidence_sufficient": true,
                "what_went_well": "Done!",
                "priority_improvement": "Better",
                "example_better_response": "Try this",
                "next_practice": "Speak again tomorrow",
                "encouragement": "Keep going",
                "evidence_note": "Short reply",
                "offline_challenge": "Tell family"
              }
            }
        """.trimIndent()
        assertTrue(RoleTurnValidator.parseAndValidate(genericFeedback, AIRoleId.COACH, RoleSessionPhase.REFLECTION_FEEDBACK, "m").isFailure)

        val impersonationTurn = """
            {
              "greeting": "Hi, I am your real Papa!",
              "reaction": "",
              "question": "How was school? What did you eat?",
              "hint": "Start with...",
              "micro_coaching_tip": "",
              "feedback": {
                "evidence_sufficient": false, "what_went_well": "", "priority_improvement": "",
                "example_better_response": "", "next_practice": "", "encouragement": "",
                "evidence_note": "", "offline_challenge": ""
              }
            }
        """.trimIndent()
        val parsed = RoleTurnValidator.parseAndValidate(impersonationTurn, AIRoleId.PAPA_LISTENER, RoleSessionPhase.OPENING_TURN, "m").getOrThrow()
        assertFalse(parsed.guardrailPassed)
        assertEquals("How was school?", parsed.question)
    }

    @Test
    fun roleEncoding_roundTripsSafelyWithinFirestoreLimits() {
        AIRoleId.entries.forEach { roleId ->
            val encodedModel = AIRoleRegistry.encodeModelUsed(roleId, "gemini-4-hydrogen-very-long-model-name-check-limit-1234567890-1234567890-1234567890")
            val encodedTopic = AIRoleRegistry.encodeTopic(roleId, "My School " + "topic ".repeat(30))
            assertTrue(encodedModel.length <= 100)
            assertTrue(encodedTopic.length <= 120)
            val decoded = AIRoleRegistry.decodeRoleFromCoachSession(
                CoachSession(topic = encodedTopic, modelUsed = encodedModel)
            )
            assertEquals(roleId, decoded)
            assertTrue(AIRoleRegistry.cleanDisplayTopic(encodedTopic).startsWith("My School"))
        }
    }
}
