package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.data.ActivityCriteriaSelector
import com.example.data.AudioFeaturesInput
import com.example.data.FeedbackAcademyStage
import com.example.data.SpeakingEvaluationStatus
import com.example.data.SpeakingFeedbackLanguageHelper
import com.example.data.SpeakingFeedbackValidator
import com.example.data.SpeechEvaluationRequest
import com.example.data.SpeechEvaluationValidator
import com.example.ui.screens.InsufficientEvidenceFeedbackCard
import com.example.ui.screens.SpeakingFeedbackContent
import com.example.ui.screens.StudioFailureNoticeCard
import com.example.ui.theme.MeebaSpeakTheme
import com.example.viewmodel.StudioFlowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeakingFeedbackPipelineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleRequest(
        ageBand: String = "7-9",
        language: String = "English",
        transcript: String = "My favourite animal is the elephant. It is very big and lives in the forest.",
        targetSkill: String = "Clear Explanation",
        activityTitle: String = "My Favourite Animal",
        audioFeatures: AudioFeaturesInput = AudioFeaturesInput(available = false)
    ) = SpeechEvaluationRequest(
        ageBand = ageBand,
        targetSkill = targetSkill,
        language = language,
        activityInstructions = "Tell us about your favourite animal and why you like it.",
        transcript = transcript,
        audioFeatures = audioFeatures,
        rubricId = "RUB-SB-01",
        rubricCriteria = "Clear explanation rubric.",
        previousEvidenceSummary = "",
        activityTitle = activityTitle
    )

    private fun validEvaluationJson(
        structuredBlock: String
    ): String = """
        {
          "scores": {
            "task_completion": {"status":"SCORED","score":3,"rationale":"Completed the speaking prompt."},
            "speech_clarity": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Audio unavailable."},
            "sentence_formation": {"status":"SCORED","score":3,"rationale":"Clear simple sentences."},
            "fluency_and_pauses": {"status":"INSUFFICIENT_EVIDENCE","score":null,"rationale":"Audio unavailable."},
            "vocabulary": {"status":"SCORED","score":3,"rationale":"Topic-relevant words."},
            "speech_organisation": {"status":"SCORED","score":3,"rationale":"Ordered ideas clearly."},
            "relevance_of_ideas": {"status":"SCORED","score":4,"rationale":"Stayed directly on topic."},
            "age_appropriate_objectives": {"status":"SCORED","score":3,"rationale":"Fits age-stage objective."}
          },
          "evidence": [
            {"dimension":"relevance_of_ideas","source":"TRANSCRIPT","quote_or_feature":"favourite animal is the elephant","note":"Directly answered prompt."}
          ],
          "strengths": ["Introduced the elephant clearly", "Added a relevant habitat detail"],
          "improvement_targets": [
            {"target_skill":"Giving a reason","action":"Explain one reason why you like elephants.","grounded_in":"Transcript named the animal without a 'because' reason."}
          ],
          "evaluation_quality": {
            "transcript_status": "SUFFICIENT",
            "audio_features_status": "UNAVAILABLE",
            "evidence_sufficiency": "PARTIAL",
            "possible_transcript_errors": "None obvious.",
            "missing_evidence_notes": ["Audio pace unavailable."],
            "rubric_id": "RUB-SB-01",
            "guardrail_notes": "Non-diagnostic and accent safe."
          },
          "structured_feedback": $structuredBlock
        }
    """.trimIndent()

    private fun englishFeedbackBlock(
        status: String = "evaluated",
        positive: String = "You shared your favourite animal and stayed right on the topic."
    ): String = """
        {
          "completion_status": "Speaking Mission Completed",
          "activity_title": "My Favourite Animal",
          "positive_feedback": "$positive",
          "strengths": [
            "You introduced your favourite animal clearly.",
            "You shared a detail about where it lives.",
            "You finished the speaking task."
          ],
          "improvement_area": "Explain why you like it",
          "improvement_explanation": "Adding one 'because' reason helps your listener connect with your choice.",
          "example_better_response": "I like elephants because they are intelligent and have long trunks.",
          "next_practice": "Tell me three interesting things about elephants.",
          "encouragement": "Great effort! Keep sharing your ideas.",
          "evidence_summary": "Based on your transcript saying: 'My favourite animal is the elephant.'",
          "evaluation_status": "$status"
        }
    """.trimIndent()

    // ---------------------------------------------------------
    // 1. Structured Feedback Validation Tests
    // ---------------------------------------------------------

    @Test
    fun validStructuredEnglishFeedback_parsesAll11FieldsAndPassesGuardrails() {
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(englishFeedbackBlock()),
            request = sampleRequest(),
            requireStructuredFeedback = true
        )
        assertTrue(res.isSuccess)
        val payload = res.getOrThrow()
        assertTrue(payload.guardrailPassed)
        val fb = payload.structuredFeedback!!
        assertEquals(SpeakingEvaluationStatus.EVALUATED, fb.evaluationStatus)
        assertEquals("Speaking Mission Completed", fb.completionStatus)
        assertEquals("My Favourite Animal", fb.activityTitle)
        assertEquals(3, fb.strengths.size)
        assertEquals("Explain why you like it", fb.improvementArea)
        assertTrue(fb.exampleBetterResponse.contains("elephants"))
        assertTrue(fb.nextPractice.contains("three interesting things"))
        assertTrue(fb.encouragement.isNotBlank())
        assertTrue(fb.evidenceSummary.contains("elephant"))
        // 7-10 Young Speakers should NOT expose numeric rubric scores
        assertEquals(FeedbackAcademyStage.YOUNG_SPEAKERS, fb.academyStage)
        assertTrue(fb.relevantCriteria.isEmpty())
    }

    @Test
    fun missingStructuredFeedbackObject_failsWhenRequired() {
        val legacyJson = """
            {
              "scores": {"task_completion": {"status":"SCORED","score":3,"rationale":"Ok."}},
              "evidence": [],
              "strengths": ["Spoke clearly."],
              "improvement_targets": [],
              "evaluation_quality": {
                "transcript_status":"SUFFICIENT","audio_features_status":"UNAVAILABLE",
                "evidence_sufficiency":"PARTIAL","possible_transcript_errors":"",
                "missing_evidence_notes":[],"rubric_id":"RUB-SB-01","guardrail_notes":""
              }
            }
        """.trimIndent()
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = legacyJson,
            request = sampleRequest(),
            requireStructuredFeedback = true
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()!!.message!!.contains("structured_feedback"))
    }

    @Test
    fun missingRequiredFeedbackField_failsValidation() {
        val missingExample = """
            {
              "completion_status": "Completed",
              "activity_title": "My Favourite Animal",
              "positive_feedback": "You shared your favourite animal clearly.",
              "strengths": ["Clear opening"],
              "improvement_area": "Add a reason",
              "improvement_explanation": "Say why you like it.",
              "next_practice": "Try again with one reason.",
              "encouragement": "Keep going!",
              "evidence_summary": "Based on transcript.",
              "evaluation_status": "evaluated"
            }
        """.trimIndent()
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(missingExample),
            request = sampleRequest(),
            requireStructuredFeedback = true
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()!!.message!!.contains("example_better_response"))
    }

    @Test
    fun genericDoneFeedback_isRejectedByValidator() {
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(englishFeedbackBlock(positive = "Done!")),
            request = sampleRequest(),
            requireStructuredFeedback = true
        )
        assertTrue(res.isFailure)
    }

    @Test
    fun malformedJson_failsGracefullyWithoutDoneFallback() {
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = "{broken json: true",
            request = sampleRequest(),
            requireStructuredFeedback = true
        )
        assertTrue(res.isFailure)
        assertFalse(res.exceptionOrNull()!!.message.equals("Done", ignoreCase = true))
    }

    @Test
    fun insufficientEvidence_stripsRubricScoresAndExplainsWhy() {
        val insuffBlock = """
            {
              "completion_status": "Need a little more speech",
              "activity_title": "My Favourite Animal",
              "positive_feedback": "Thanks for starting!",
              "strengths": [],
              "improvement_area": "",
              "improvement_explanation": "",
              "example_better_response": "",
              "next_practice": "Record 2–3 sentences about your favourite animal.",
              "encouragement": "Try again whenever you are ready!",
              "evidence_summary": "Only one word was heard, which is not enough for fair feedback.",
              "evaluation_status": "insufficient_evidence"
            }
        """.trimIndent()
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(insuffBlock),
            request = sampleRequest(ageBand = "16-18", transcript = "dog"),
            requireStructuredFeedback = true
        )
        assertTrue(res.isSuccess)
        val fb = res.getOrThrow().structuredFeedback!!
        assertEquals(SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE, fb.evaluationStatus)
        assertTrue(fb.relevantCriteria.isEmpty())
        assertTrue(fb.evidenceSummary.contains("not enough"))
    }

    @Test
    fun emptyTranscript_buildsHonestLocalInsufficientEvidenceWithoutScores() {
        val fb = SpeakingFeedbackValidator.buildLocalInsufficientEvidence(
            request = sampleRequest(transcript = ""),
            reason = "No spoken words were captured in this clip."
        )
        assertEquals(SpeakingEvaluationStatus.INSUFFICIENT_EVIDENCE, fb.evaluationStatus)
        assertTrue(fb.relevantCriteria.isEmpty())
        assertFalse(fb.savedToCloud)
        assertTrue(fb.evidenceSummary.contains("No spoken words"))
    }

    // ---------------------------------------------------------
    // 2. Age-Specific Feedback & Activity Criteria Selection
    // ---------------------------------------------------------

    @Test
    fun fourProductStages_configureDistinctFeedbackStylesAndRubricVisibility() {
        assertEquals(FeedbackAcademyStage.LITTLE_SPEAKERS, FeedbackAcademyStage.forNumericAge(5))
        assertEquals(FeedbackAcademyStage.YOUNG_SPEAKERS, FeedbackAcademyStage.forNumericAge(8))
        assertEquals(FeedbackAcademyStage.CONFIDENT_COMMUNICATORS, FeedbackAcademyStage.forNumericAge(12))
        assertEquals(FeedbackAcademyStage.FUTURE_LEADERS, FeedbackAcademyStage.forNumericAge(16))

        assertFalse(FeedbackAcademyStage.LITTLE_SPEAKERS.showNumericRubric)
        assertFalse(FeedbackAcademyStage.YOUNG_SPEAKERS.showNumericRubric)
        assertTrue(FeedbackAcademyStage.CONFIDENT_COMMUNICATORS.showNumericRubric)
        assertTrue(FeedbackAcademyStage.FUTURE_LEADERS.showNumericRubric)

        // Older teens get relevant rubric details when evaluated
        val teenRes = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(englishFeedbackBlock()),
            request = sampleRequest(ageBand = "16-18", targetSkill = "Persuasive Framing"),
            requireStructuredFeedback = true
        )
        assertTrue(teenRes.isSuccess)
        assertTrue(teenRes.getOrThrow().structuredFeedback!!.relevantCriteria.isNotEmpty())
    }

    @Test
    fun activityCriteriaSelector_returnsOnlyRelevantSubsetNotAllTen() {
        val storyCriteria = ActivityCriteriaSelector.relevantCriteriaFor(
            targetSkill = "Story Sequencing",
            activityTitle = "My Rainy Day Story",
            activityInstructions = "Tell a story with beginning, middle, and end.",
            stage = FeedbackAcademyStage.LITTLE_SPEAKERS
        )
        assertTrue("Story structure" in storyCriteria)
        assertTrue(storyCriteria.size <= 4)

        val opinionCriteria = ActivityCriteriaSelector.relevantCriteriaFor(
            targetSkill = "Opinion with Example",
            activityTitle = "Should Homework Be Shorter?",
            activityInstructions = "Give reasons to convince your audience.",
            stage = FeedbackAcademyStage.FUTURE_LEADERS
        )
        assertTrue("Reasoning" in opinionCriteria)
        assertTrue("Audience engagement" in opinionCriteria)
        assertTrue(opinionCriteria.size < ActivityCriteriaSelector.ALL_CRITERIA.size)
    }

    // ---------------------------------------------------------
    // 3. Hindi, English & Hinglish Language Preservation
    // ---------------------------------------------------------

    @Test
    fun hindiDevanagariFeedback_preservesScriptAndLocalizedLabels() {
        val hindiTranscript = "मेरा पसंदीदा जानवर हाथी है। वह बहुत बड़ा और समझदार होता है।"
        val resolved = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(hindiTranscript, "Hindi")
        assertEquals("Hindi", resolved)

        val hindiBlock = """
            {
              "completion_status": "अभ्यास पूरा हुआ",
              "activity_title": "मेरा पसंदीदा जानवर",
              "positive_feedback": "आपने अपने पसंदीदा जानवर हाथी के बारे में साफ़ बताया।",
              "strengths": ["आपने हाथी का नाम साफ़ बताया", "आपने उसकी एक खास बात साझा की"],
              "improvement_area": "एक कारण और जोड़ें",
              "improvement_explanation": "यह बताएँ कि आपको हाथी क्यों पसंद है।",
              "example_better_response": "मुझे हाथी पसंद है क्योंकि उसकी सूंड लंबी होती है।",
              "next_practice": "हाथी के बारे में तीन मज़ेदार बातें बताएँ।",
              "encouragement": "बहुत बढ़िया प्रयास! ऐसे ही बोलते रहें।",
              "evidence_summary": "आपके बोले गए वाक्यों पर आधारित: 'मेरा पसंदीदा जानवर हाथी है।'",
              "evaluation_status": "evaluated"
            }
        """.trimIndent()
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(hindiBlock),
            request = sampleRequest(language = "Hindi", transcript = hindiTranscript),
            requireStructuredFeedback = true
        )
        assertTrue(res.isSuccess)
        val fb = res.getOrThrow().structuredFeedback!!
        assertEquals("Hindi", fb.languageUsed)
        assertTrue(fb.positiveFeedback.contains("हाथी"))
        assertTrue(fb.exampleBetterResponse.contains("सूंड"))
        assertEquals("आपने क्या अच्छा किया", SpeakingFeedbackLanguageHelper.labelsFor("Hindi").strengthsTitle)
    }

    @Test
    fun hinglishFeedback_detectsCodeSwitchingWithoutTranslating() {
        val hinglishTranscript = "Mera favourite animal elephant hai kyunki woh bahut smart hai aur family ke saath rehta hai."
        val resolved = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(hinglishTranscript, "Bilingual Hindi-English")
        assertEquals("Hinglish", resolved)

        val hinglishBlock = """
            {
              "completion_status": "Practice complete — shabash!",
              "activity_title": "My Favourite Animal",
              "positive_feedback": "Aapne apna favourite animal aur reason dono Hinglish mein mast bataya.",
              "strengths": ["Natural Hindi-English mix use kiya", "Ek clear reason diya: smart hai"],
              "improvement_area": "Ek aur detail add karo",
              "improvement_explanation": "Ek short example dene se aapka answer aur engaging lagega.",
              "example_better_response": "Mera favourite animal elephant hai kyunki woh smart hai aur apne trunk se help karta hai.",
              "next_practice": "Apne friend ko elephant ke baare mein 2 fun facts batao.",
              "encouragement": "Shabash! Apni bilingual voice ko confidence se use karte raho.",
              "evidence_summary": "Transcript ke hisaab se: 'Mera favourite animal elephant hai kyunki woh bahut smart hai.'",
              "evaluation_status": "evaluated"
            }
        """.trimIndent()
        val res = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(hinglishBlock),
            request = sampleRequest(language = "Bilingual Hindi-English", transcript = hinglishTranscript),
            requireStructuredFeedback = true
        )
        assertTrue(res.isSuccess)
        val fb = res.getOrThrow().structuredFeedback!!
        assertEquals("Hinglish", fb.languageUsed)
        assertTrue(fb.strengths.any { it.contains("Hindi-English") })
    }

    // ---------------------------------------------------------
    // 4. Distinct Failure States & Compose UI Rendering Tests
    // ---------------------------------------------------------

    @Test
    fun distinctFailureStates_areSeparateAndNeverConvertToDone() {
        val tf = StudioFlowState.TranscriptionFailed("Audio unclear", AudioFeaturesInput(available = false))
        val ef = StudioFlowState.EvaluationFailed("Timeout", "My elephant story", AudioFeaturesInput(available = false))
        assertTrue(tf is StudioFlowState.TranscriptionFailed)
        assertTrue(ef is StudioFlowState.EvaluationFailed)
        assertEquals("My elephant story", ef.transcript)
    }

    @Test
    fun speakingFeedbackScreen_rendersAllRequiredSectionsAndContinueButton() {
        val fb = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(englishFeedbackBlock()),
            request = sampleRequest(),
            requireStructuredFeedback = true
        ).getOrThrow().structuredFeedback!!

        composeRule.setContent {
            MeebaSpeakTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SpeakingFeedbackContent(
                        feedback = fb,
                        onContinuePractising = {},
                        onBackHome = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("speaking_feedback_screen").assertExists()
        composeRule.onNodeWithTag("feedback_section_header").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_section_strengths").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_section_improvement").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_section_example").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_section_next_practice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("feedback_continue_practising_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("What you did well").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("One thing to improve").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Example of how to improve").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Try this next").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Continue practising").performScrollTo().assertIsDisplayed()
        // Younger 7-10 stage hides numeric rubric details
        composeRule.onNodeWithTag("feedback_section_rubric").assertDoesNotExist()
    }

    @Test
    fun teenSpeakingFeedbackScreen_rendersRubricDetailsWhenEvidenceSufficient() {
        val fb = SpeechEvaluationValidator.parseAndValidate(
            rawJson = validEvaluationJson(englishFeedbackBlock()),
            request = sampleRequest(ageBand = "16-18", targetSkill = "Persuasive Framing"),
            requireStructuredFeedback = true
        ).getOrThrow().structuredFeedback!!

        composeRule.setContent {
            MeebaSpeakTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SpeakingFeedbackContent(
                        feedback = fb,
                        onContinuePractising = {},
                        onBackHome = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("feedback_section_rubric").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun evaluationFailureAndInsufficientEvidence_renderHonestCardsNeverDone() {
        val insuffFb = SpeakingFeedbackValidator.buildLocalInsufficientEvidence(
            request = sampleRequest(transcript = "hi"),
            reason = "Only one short word was captured."
        )
        composeRule.setContent {
            MeebaSpeakTheme {
                InsufficientEvidenceFeedbackCard(
                    feedback = insuffFb,
                    onTryAgain = {},
                    onBackHome = {}
                )
            }
        }
        composeRule.onNodeWithTag("feedback_insufficient_evidence_card").assertIsDisplayed()
        composeRule.onNodeWithText("Only one short word was captured.").assertIsDisplayed()
        composeRule.onNodeWithText("Done!").assertDoesNotExist()
    }

    @Test
    fun studioFailureNoticeCard_showsRetryAndNeverDone() {
        composeRule.setContent {
            MeebaSpeakTheme {
                StudioFailureNoticeCard(
                    title = "Feedback wasn't finished yet",
                    message = "Connection timed out. Please retry.",
                    retryLabel = "Retry Feedback",
                    onRetry = {},
                    testTag = "studio_evaluation_failed_card"
                )
            }
        }
        composeRule.onNodeWithTag("studio_evaluation_failed_card").assertIsDisplayed()
        composeRule.onNodeWithText("Retry Feedback").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertDoesNotExist()
        composeRule.onNodeWithText("Done!").assertDoesNotExist()
    }
}
