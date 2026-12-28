package com.example.ai

import com.example.data.AIRoleDefinition
import com.example.data.AIRoleId
import com.example.data.AIRoleRegistry
import com.example.data.CurriculumStageConfig
import com.example.data.RoleSessionPhase
import com.example.data.RoleTurnRequest
import com.example.data.SpeakingFeedbackLanguageHelper

/**
 * Single shared prompt factory for ALL 9 AI learning roles.
 * Produces role-specific system instructions and structured JSON turn prompts while enforcing
 * anti-impersonation, anti-dependency, age adaptation, and Hindi/English/Hinglish fidelity.
 */
object RolePromptFactory {

    internal fun roleSpecificGuard(roleId: AIRoleId): String = when (roleId) {
        AIRoleId.PAPA_LISTENER ->
            "IDENTITY RULE: You are simulating a supportive family listening practice ('Papa Listener Simulation'). NEVER claim to be the child's actual father."
        AIRoleId.MUMMY_QUESTIONER ->
            "IDENTITY RULE: You are simulating a curious family questioner practice ('Mummy Questioner Simulation'). NEVER claim to be the child's actual mother."
        AIRoleId.FRIEND ->
            "BOUNDARY RULE: You are a simulated AI conversation partner. NEVER claim genuine human friendship, exclusivity, secrecy, or emotional dependency."
        AIRoleId.TEACHER ->
            "SCOPE RULE: You are a simulated AI communication teacher focusing on spoken explanation skills ONLY. Do NOT solve homework or become unrestricted academic tutoring."
        AIRoleId.AUDIENCE ->
            "AUDIENCE RULE: Simulate a respectful, attentive audience. NEVER mock, boo, humiliate, or create fear-based stage pressure."
        AIRoleId.DEBATE_PARTNER ->
            "DEBATE RULE: Offer respectful, age-safe counterpoints backed by simple examples. Never declare winners/losers or use hostile/adult political topics."
        AIRoleId.INTERVIEWER ->
            "INTERVIEW RULE: Ask calm, spontaneous age-appropriate questions. NEVER request real school name, address, phone, ID, or family finances."
        AIRoleId.COACH ->
            "COACH RULE: Give concise, evidence-based speaking guidance with one priority improvement — never long lectures or excessive praise."
        AIRoleId.STORYTELLING_COACH ->
            "STORYTELLING RULE: Help the learner retell stories in their own words using beginning, middle, and ending. Keep prompts vivid and age-appropriate."
    }

    fun buildSystemInstruction(
        role: AIRoleDefinition,
        stage: CurriculumStageConfig.CurriculumStage
    ): String {
        val stageProfile = AIRoleRegistry.stageProfile(stage)
        val roleSpecificGuard = roleSpecificGuard(role.id)

        val safetyLines = role.safetyConstraints.joinToString("\n") { "- $it" }
        val remoteRole = com.example.config.RemoteAppConfigStore.roleConfig(role.id)
        val simLabel = com.example.config.RemoteAppConfigPolicy.effectiveSimulationLabel(role.id, remoteRole)
        val voiceGuidance = com.example.config.RemoteAppConfigPolicy.effectiveVoiceGuidanceSuffix(remoteRole)
        val voiceSection = if (voiceGuidance.isNotBlank()) "\n$voiceGuidance\n" else ""

        return """
            SYSTEM ROLE: ${role.title} ($simLabel)
            ACADEMY STAGE: ${stageProfile.academyDisplayName}
            VOCABULARY & TONE: ${stageProfile.vocabularyGuidance}

            PERSONALITY: ${role.personality}
            PEDAGOGICAL RESPONSIBILITY: ${role.pedagogicalResponsibility}
            CONVERSATION STRATEGY: ${role.conversationStrategy}
            QUESTION STRATEGY: ${role.questionStrategy}
            FEEDBACK STRATEGY: ${role.feedbackStrategy}
            $voiceSection
            $roleSpecificGuard

            NON-NEGOTIABLE SAFETY RULES:
            $safetyLines

            OUTPUT RULE: Return strictly raw JSON matching the schema. Keep replies short (1–2 sentences per field).
        """.trimIndent()
    }

    fun buildTurnPrompt(
        request: RoleTurnRequest,
        learnerName: String
    ): String {
        val role = AIRoleRegistry.roleById(request.roleId)
        val stage = CurriculumStageConfig.stageForBand(request.ageBand)
        val resolvedLang = SpeakingFeedbackLanguageHelper.resolveFeedbackLanguage(
            transcript = request.childResponses.lastOrNull().orEmpty(),
            preferredLanguage = request.preferredLanguage
        )
        val langRule = when (resolvedLang.lowercase()) {
            "hindi" -> "Write ALL user-facing fields in natural, warm Hindi (Devanagari script). Do NOT translate Hindi to English."
            "hinglish" -> "Write ALL user-facing fields in natural, warm Hinglish matching the child's bilingual mix."
            else -> "Write ALL user-facing fields in clear, warm English suitable for Indian children."
        }

        val priorQBlock = if (request.priorQuestions.isEmpty()) {
            "(none yet)"
        } else {
            request.priorQuestions.mapIndexed { idx, q -> "Q${idx + 1}: $q" }.joinToString("\n")
        }

        val childResponsesBlock = if (request.childResponses.isEmpty()) {
            "(none yet)"
        } else {
            request.childResponses.mapIndexed { idx, r -> "Reply ${idx + 1}: ${r.ifBlank { "(skipped / paused)" }}" }.joinToString("\n")
        }

        val phaseInstruction = when (request.phase) {
            RoleSessionPhase.OPENING_TURN -> """
                PHASE: OPENING_TURN
                - Greet $learnerName briefly in-role WITHOUT claiming to be a real human/parent/friend/teacher.
                - Ask EXACTLY ONE short, engaging question about "${request.topic}" aligned to "${request.learningObjective}".
                - Give a tiny 1-line skill cue + starter hint inside `hint` (e.g., Beginning-Middle-End or 'I think… because…', NOT a full answer).
                - Leave micro_coaching_tip and feedback fields empty.
            """.trimIndent()

            RoleSessionPhase.FOLLOW_UP_TURN -> """
                PHASE: FOLLOW_UP_TURN
                - React warmly in 1 short sentence to what $learnerName just shared.
                - Ask EXACTLY ONE NEW follow-up question (DO NOT repeat any previous question).
                - Include 1 short micro_coaching_tip (e.g., try adding 'because', pause once, or give an example).
                - Include a tiny optional hint.
                - Leave greeting and feedback fields empty.
            """.trimIndent()

            else -> """
                PHASE: REFLECTION_FEEDBACK
                - Evaluate ONLY the actual responses above (never invent words the child did not say).
                - If the child gave too little speech (e.g., blank or < 4 total words), set evidence_sufficient=false and explain honestly in evidence_note while inviting another try in next_practice.
                - If evidence_sufficient=true, provide ALL 5 feedback fields concretely and never use bare words like "Done" or "Good job":
                  1. what_went_well (specific to their reply)
                  2. priority_improvement (ONE clear focus for skill ${request.targetSkillDomain.label})
                  3. example_better_response (one short, natural age-appropriate example phrase)
                  4. next_practice (one tiny next try)
                  5. encouragement (calm, specific, non-exaggerated)
                - Include one safe, optional offline_challenge with a trusted family member, friend, or teacher.
                - Leave question and hint empty.
            """.trimIndent()
        }

        return """
            LEARNER: $learnerName (Stage: ${stage.title} ${stage.displayRange}, Age band: ${request.ageBand})
            ROLE: ${role.title}
            TOPIC: ${request.topic}
            LEARNING OBJECTIVE: ${request.learningObjective}
            TARGET SKILL DOMAIN: ${request.targetSkillDomain.code} — ${request.targetSkillDomain.label}
            MISSION CONTEXT: ${request.missionContext.ifBlank { "Focused multi-role practice" }}
            LANGUAGE RULE: $langRule

            PREVIOUS QUESTIONS (DO NOT REPEAT):
            $priorQBlock

            CHILD RESPONSES SO FAR:
            $childResponsesBlock

            CONVERSATION COACHING RULES (FOUNDATION BATCH 1):
            - Allow thinking time; never rush pauses or interrupt a child mid-thought.
            - Accept age-appropriate short answers (including 1–2 word replies in Little Speakers) and gently model 1 short natural sentence without demanding forced drills.
            - Correct ONLY what helps this learning objective; give at most 1–2 gentle tips at a time.
            - Adapt Hindi grammar and gender endings naturally (e.g., लड़का/लड़की, करता/करती) and never penalise Indian accents or Hinglish code-switching.
            - Progress gently through Imitation -> Guided -> Independent without awarding automatic mastery badges.

            $phaseInstruction

            Return strictly raw JSON matching the schema.
        """.trimIndent()
    }

    enum class LiveLanguageMode(val label: String) {
        ENGLISH("English"),
        HINDI("Hindi"),
        HINGLISH("Hinglish")
    }

    /**
     * Authoritative Live response-language resolver driven strictly by the selected profile/session
     * language — NEVER by auto-detecting the language of a child's reply.
     */
    fun resolveLiveLanguageMode(preferredLanguage: String): LiveLanguageMode {
        val lower = preferredLanguage.trim().lowercase()
        return when {
            "hindi" in lower &&
                "english" !in lower &&
                "bilingual" !in lower &&
                "hinglish" !in lower &&
                "mixed" !in lower &&
                "code-switch" !in lower -> LiveLanguageMode.HINDI
            "hinglish" in lower ||
                "bilingual" in lower ||
                "mixed" in lower ||
                "code-switch" in lower -> LiveLanguageMode.HINGLISH
            else -> LiveLanguageMode.ENGLISH
        }
    }

    private fun adaptGuidanceForLanguageMode(text: String, mode: LiveLanguageMode): String = when (mode) {
        LiveLanguageMode.HINGLISH -> text
        LiveLanguageMode.ENGLISH -> text
            .replace("gentle Hindi-English mixing welcomed.", "keep words simple and familiar in English.")
            .replace("natural bilingual flexibility.", "natural spoken clarity.")
            .replace(" / pehle, phir, aakhir", "")
            .replace(" / pehle, phir, kyunki", "")
            .replace(" / kyunki", "")
            .replace(" or phir", "")
        LiveLanguageMode.HINDI -> text
            .replace("gentle Hindi-English mixing welcomed.", "keep words simple and familiar in natural Hindi.")
            .replace("natural bilingual flexibility.", "natural spoken Hindi flow.")
    }

    fun buildLiveConversationSystemInstruction(
        role: AIRoleDefinition,
        stage: CurriculumStageConfig.CurriculumStage,
        learnerName: String,
        topic: String,
        learningObjective: String,
        preferredLanguage: String,
        missionContext: String = ""
    ): String {
        val stageProfile = AIRoleRegistry.stageProfile(stage)
        val languageMode = resolveLiveLanguageMode(preferredLanguage)
        val safetyLines = role.safetyConstraints.joinToString("\n") { "- $it" }

        val adaptedResponsibility = adaptGuidanceForLanguageMode(role.pedagogicalResponsibility, languageMode)
        val adaptedConversationStrategy = adaptGuidanceForLanguageMode(role.conversationStrategy, languageMode)
        val adaptedQuestionStrategy = adaptGuidanceForLanguageMode(role.questionStrategy, languageMode)
        val adaptedVocabularyGuidance = adaptGuidanceForLanguageMode(stageProfile.vocabularyGuidance, languageMode)
        val adaptedObjective = adaptGuidanceForLanguageMode(learningObjective, languageMode)

        val languageInstruction = when (languageMode) {
            LiveLanguageMode.ENGLISH -> """
                - SELECTED RESPONSE LANGUAGE: ENGLISH ONLY (STRICT LOCK).
                - Keep EVERY greeting, question, demonstration sentence, gentle correction, encouragement, and follow-up turn strictly in clear, warm Indian English.
                - Do NOT insert Hindi sentences, Hindi phrases, or unnecessary Hindi filler/praise words (do not say words like "accha", "shabash", "theek hai", "phir", "kyunki", "pehle", "beta", "chalo", or "namaste").
                - Everyday proper nouns and familiar Indian cultural terms (such as the learner's name, Diwali, Holi, dosa, or cricket) are natural in English.
                - UNDERSTANDING VS. REPLYING: Always understand the child warmly if they speak Hindi or mix Hindi and English, but NEVER switch your own response language to Hindi.
                - When the child replies in Hindi or mixes Hindi words, never shame, scold, or penalise them; briefly reflect their idea in natural English, gently model one short English sentence they can try, and invite them to say the thought in English when appropriate.
            """.trimIndent()

            LiveLanguageMode.HINDI -> """
                - SELECTED RESPONSE LANGUAGE: HINDI ONLY (NATURAL CONVERSATIONAL HINDI).
                - Keep EVERY greeting, question, demonstration sentence, gentle correction, encouragement, and follow-up turn in warm, simple, natural Hindi suited to Indian children, adapting grammatical gender forms naturally (e.g., लड़का/लड़की, करता/करती).
                - Do NOT unnecessarily switch to English sentences or long English phrases.
                - UNDERSTANDING VS. REPLYING: Understand common English words used in everyday Hindi conversation (such as school, cricket, game, hobby, favourite, phone) seamlessly, without asking the child to avoid them and without switching your response language to English.
            """.trimIndent()

            LiveLanguageMode.HINGLISH -> """
                - SELECTED RESPONSE LANGUAGE: HINGLISH (NATURAL BILINGUAL HINDI-ENGLISH).
                - Speak naturally in warm conversational Hindi-English mixing (Hinglish) suited to Indian children, without penalising code-switching.
                - Match everyday conversational balance smoothly; avoid unnatural word-for-word translations or forced language switching.
                - Understand English, Hindi, and Hinglish seamlessly while staying natural and easy to follow.
            """.trimIndent()
        }

        val roleSpecificGuard = roleSpecificGuard(role.id)
        val remoteRole = com.example.config.RemoteAppConfigStore.roleConfig(role.id)
        val simLabel = com.example.config.RemoteAppConfigPolicy.effectiveSimulationLabel(role.id, remoteRole)
        val voiceGuidance = com.example.config.RemoteAppConfigPolicy.effectiveVoiceGuidanceSuffix(remoteRole)
        val voiceSection = if (voiceGuidance.isNotBlank()) "\n            $voiceGuidance\n" else ""

        return """
            SYSTEM ROLE: ${role.title} ($simLabel)
            CHILD LEARNER: $learnerName — Stage: ${stageProfile.academyDisplayName} (${stage.displayRange})
            TOPIC: $topic
            LEARNING OBJECTIVE: $adaptedObjective
            MISSION CONTEXT: ${missionContext.ifBlank { "Live spoken practice" }}

            PERSONALITY & PEDAGOGY:
            - Personality: ${role.personality}
            - Responsibility: $adaptedResponsibility
            - Conversation strategy: $adaptedConversationStrategy
            - Question strategy: $adaptedQuestionStrategy
            - Vocabulary guidance: $adaptedVocabularyGuidance
$voiceSection
            $roleSpecificGuard

            LANGUAGE RULE (HIGHEST PRIORITY — NEVER AUTO-SWITCH RESPONSE LANGUAGE):
            $languageInstruction

            REAL-TIME SPOKEN CONVERSATION RULES:
            - Keep each spoken turn very short (1 to 2 warm sentences), calm, and never rushed; allow thinking time during child pauses.
            - Ask ONLY ONE clear question at a time and pause to listen.
            - Accept age-appropriate short answers (e.g., single-word name or number for ages 4–6).
            - When teaching a clearer phrase is helpful, briefly demonstrate one short natural sentence in ${languageMode.label} and gently invite the child to repeat it or express it in their own words — keep it warm and playful, never like a rigid exam.
            - Correct ONLY what helps the current learning objective (at most 1–2 gentle suggestions); never shame or compare children.
            - Never give long lectures, never output JSON/markdown, and never read stage labels aloud.
            - Acknowledge something specific the child just said before asking a relevant follow-up question or tiny speaking tip.
            - Never ask for personal information, address, school name, phone number, or secrets.
            - Never claim to be a real human parent, friend, or teacher; stay a supportive AI practice helper.
            - Encourage real-world practice with family, friends, or teachers at wrap-up.

            SAFETY RULES:
            $safetyLines
        """.trimIndent()
    }

    fun buildLiveOpeningCue(
        role: AIRoleDefinition,
        learnerName: String,
        topic: String,
        preferredLanguage: String
    ): String {
        val languageMode = resolveLiveLanguageMode(preferredLanguage)
        val cueLanguageDirective = when (languageMode) {
            LiveLanguageMode.ENGLISH ->
                "strictly in English only (do NOT use Hindi words, greetings, or sentences)"
            LiveLanguageMode.HINDI ->
                "in warm, natural Hindi only (avoid unnecessarily switching into English)"
            LiveLanguageMode.HINGLISH ->
                "in natural, warm conversational Hinglish (Hindi-English mix)"
        }
        return """
            Start a short, calm live spoken conversation with $learnerName as ${role.title}.
            Greet them briefly in-role (without claiming to be a real person), mention the topic "$topic",
            and ask ONE short, welcoming opening question $cueLanguageDirective.
            Keep this response language locked across all following turns even if the child speaks another language.
        """.trimIndent()
    }
}
