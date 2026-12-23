package com.example.data

/**
 * Child-safe presentation of a verified SpeechEvaluation.
 * Guarantees:
 * - ZERO raw JSON, internal rubric IDs, diagnostic labels, or clinical jargon.
 * - AT MOST 2 actionable improvement suggestions.
 * - Distinguishes insufficient evidence clearly from poor performance.
 * - Separates transcript-based notes from real audio-feature notes.
 */
data class ChildFriendlyFeedback(
    val evaluationId: String,
    val headline: String,
    val encouragement: String,
    val strengths: List<String>,
    val gentleTips: List<String>, // Always <= 2 items
    val evidenceBadgeLabel: String,
    val isInsufficientEvidence: Boolean,
    val audioObservationNote: String,
    val transcriptPreviewSafe: String,
    val languageUsed: String
)

data class ChildProgressSnapshot(
    val completedMissions: Int,
    val completedRecordings: Int,
    val completedCoachChats: Int,
    val weeklyActiveDays: Int, // Gentle count out of 7, never a pressure streak
    val skillsPractised: List<String>,
    val sufficientEvidenceCount: Int,
    val insufficientEvidenceCount: Int,
    val strengthsHighlights: List<String>,
    val practiceFocus: List<String>, // Max 2 gentle priorities
    val baselineHonestyNote: String,
    val nextRecommendedTitle: String
)

data class ChildRewardBadge(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean,
    val progressLabel: String,
    val iconKey: String // "mic", "star", "book", "bilingual", "heart", "repeat"
)

data class ChildRewardsSummary(
    val totalStars: Int,
    val unlockedCount: Int,
    val badges: List<ChildRewardBadge>,
    val encouragementMessage: String
)

object ChildFeedbackMapper {

    private val technicalStripRegex = Regex(
        """(\bRUB-[A-Z0-9-]+\b|\bINSUFFICIENT_EVIDENCE\b|\bPOSSIBLE_TRANSCRIPT_ARTIFACT\b|\bAUDIO_FEATURE\b|\bSCORED\b|\{[^{}]*\})""",
        RegexOption.IGNORE_CASE
    )

    fun cleanForChild(raw: String): String {
        val cleaned = raw
            .replace(technicalStripRegex, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return cleaned
    }

    fun fromEvaluation(
        eval: SpeechEvaluation,
        learnerName: String = "Friend"
    ): ChildFriendlyFeedback {
        val quality = eval.parsedQuality()
        val parsedScores = eval.parsedScores()
        val scoredCount = parsedScores.count { it.status == "SCORED" && it.score != null }
        val insufficient = quality.evidenceSufficiency.equals("INSUFFICIENT", ignoreCase = true) || scoredCount == 0

        val safeStrengths = eval.strengths
            .map(::cleanForChild)
            .filter { it.isNotBlank() }
            .take(3)
            .ifEmpty {
                listOf("You stepped up to practise speaking out loud — that takes courage!")
            }

        val safeTips = eval.parsedImprovements()
            .map { imp ->
                val cleanAction = cleanForChild(imp.action)
                val cleanSkill = cleanForChild(imp.targetSkill)
                if (cleanAction.isNotBlank()) cleanAction else cleanSkill
            }
            .filter { it.isNotBlank() }
            .take(2)
            .ifEmpty {
                if (insufficient) {
                    listOf("Try speaking a little longer in a quieter spot so we can hear more of your ideas.")
                } else {
                    listOf("Keep pausing gently between your ideas so your listener enjoys every part.")
                }
            }

        val audioNote = when {
            eval.audioFeaturesSummary.startsWith("UNAVAILABLE", ignoreCase = true) ||
                eval.audioFeaturesSummary.isBlank() ->
                "Feedback focused on your spoken words (voice pace wasn't measured this time)."
            eval.audioFeaturesSummary.contains("Soft volume", ignoreCase = true) ->
                "Your voice was soft — we never take points off for speaking gently!"
            else ->
                "We listened to your recording length and pauses along with your words."
        }

        val headline = if (insufficient) {
            "Great warm-up, $learnerName!"
        } else {
            "You did it, $learnerName!"
        }

        val encouragement = if (insufficient) {
            "We need a little more speech to notice your full progress — that doesn't mean anything went wrong. Keep exploring!"
        } else {
            "Every time you share your own ideas out loud, your voice grows clearer and steadier."
        }

        return ChildFriendlyFeedback(
            evaluationId = eval.id,
            headline = headline,
            encouragement = encouragement,
            strengths = safeStrengths,
            gentleTips = safeTips,
            evidenceBadgeLabel = if (insufficient) "Still warming up" else "Verified practice",
            isInsufficientEvidence = insufficient,
            audioObservationNote = audioNote,
            transcriptPreviewSafe = ChildSafetyGuard.redactSensitiveInfo(eval.transcriptPreview),
            languageUsed = eval.language.ifBlank { "English" }
        )
    }

    fun buildProgressSnapshot(
        learner: LearnerProfile,
        missions: List<DailyMission>,
        evaluations: List<SpeechEvaluation>,
        coachSessions: List<CoachSession>,
        nowMillis: Long = System.currentTimeMillis()
    ): ChildProgressSnapshot {
        val completedMissions = missions.count { it.completed }
        val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
        val activeDayBuckets = mutableSetOf<Long>()
        val dayMs = 24L * 60L * 60L * 1000L

        missions.filter { it.completed }.forEach { m ->
            val t = (m.updatedAt ?: m.createdAt)?.toDate()?.time
            if (t != null && nowMillis - t <= sevenDaysMs) activeDayBuckets.add(t / dayMs)
        }
        evaluations.forEach { e ->
            val t = e.createdAt?.toDate()?.time
            if (t != null && nowMillis - t <= sevenDaysMs) activeDayBuckets.add(t / dayMs)
        }
        coachSessions.forEach { c ->
            val t = c.createdAt?.toDate()?.time
            if (t != null && nowMillis - t <= sevenDaysMs) activeDayBuckets.add(t / dayMs)
        }

        val skillsSet = linkedSetOf<String>()
        missions.filter { it.completed && it.targetSkill.isNotBlank() }.forEach { skillsSet.add(it.targetSkill) }
        evaluations.filter { it.targetSkill.isNotBlank() }.forEach { skillsSet.add(it.targetSkill) }

        val sufficientCount = evaluations.count { it.hasVerifiedSufficientEvidence() }
        val insufficientCount = (evaluations.size - sufficientCount).coerceAtLeast(0)

        val highlights = evaluations
            .flatMap { it.strengths }
            .map(::cleanForChild)
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)

        val focus = evaluations
            .flatMap { it.parsedImprovements() }
            .map { cleanForChild(it.targetSkill.ifBlank { it.action }) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(2)

        val baselineNote = when {
            evaluations.isEmpty() && completedMissions == 0 ->
                "Just getting started! Record one short mission to build your personal baseline."
            evaluations.size < 2 ->
                "We are still building your personal baseline — comparing only with you, never with others."
            else ->
                "Progress is compared only against your own earlier sessions (never other kids)."
        }

        val nextActivity = ChildMissionSelector.selectTodayMission(
            learner = learner,
            existingMissions = missions,
            completedEvaluationsCount = evaluations.size
        ).title

        return ChildProgressSnapshot(
            completedMissions = completedMissions,
            completedRecordings = evaluations.size,
            completedCoachChats = coachSessions.size,
            weeklyActiveDays = activeDayBuckets.size.coerceIn(0, 7),
            skillsPractised = skillsSet.toList().take(6),
            sufficientEvidenceCount = sufficientCount,
            insufficientEvidenceCount = insufficientCount,
            strengthsHighlights = highlights,
            practiceFocus = focus,
            baselineHonestyNote = baselineNote,
            nextRecommendedTitle = nextActivity
        )
    }

    /**
     * Effort, participation, and persistence rewards ONLY.
     * NO public leaderboards, NO comparative rankings, NO shaming broken streaks.
     */
    fun buildRewardsSummary(
        learner: LearnerProfile,
        missions: List<DailyMission>,
        evaluations: List<SpeechEvaluation>,
        coachSessions: List<CoachSession>
    ): ChildRewardsSummary {
        val completedMissions = missions.filter { it.completed }
        val completedMissionIds = completedMissions.map { it.id }.filter { it.isNotBlank() }.toSet()

        // Deduplicate repeated submissions of the exact same mission OR transcript so retries cannot farm stars.
        val uniqueEvaluations = evaluations
            .distinctBy { eval ->
                val cleanKey = eval.transcriptPreview.trim().lowercase().replace(Regex("\\s+"), " ").take(120)
                if (cleanKey.length >= 10) "t:$cleanKey" else "id:${eval.id}"
            }
            .distinctBy { eval ->
                if (eval.missionId.isNotBlank()) "m:${eval.missionId}" else "id:${eval.id}"
            }
        val verifiedEvaluations = uniqueEvaluations.filter { it.hasVerifiedSufficientEvidence() }
        // Evaluations NOT already counted under a completed mission ID prevent double-counting.
        val standaloneEvalCount = verifiedEvaluations.count { it.missionId.isBlank() || it.missionId !in completedMissionIds }

        val doneMissions = completedMissions.size
        val totalRecordings = verifiedEvaluations.size
        val totalCoach = coachSessions.size
        val totalActivities = doneMissions + standaloneEvalCount + totalCoach
        val bilingualUses = (
            verifiedEvaluations.count { it.language.contains("Hindi", true) || it.language.contains("Bilingual", true) } +
                completedMissions.count { it.language.contains("Hindi", true) || it.language.contains("Bilingual", true) } +
                coachSessions.count { it.language.contains("Hindi", true) || it.language.contains("Bilingual", true) }
            )

        val badges = listOf(
            ChildRewardBadge(
                id = "first_voice",
                title = "First Voice",
                subtitle = "Completed your first speaking practice",
                unlocked = totalActivities >= 1,
                progressLabel = "${totalActivities.coerceAtMost(1)} / 1",
                iconKey = "mic"
            ),
            ChildRewardBadge(
                id = "story_starter",
                title = "Story Starter",
                subtitle = "Finished 3 speaking missions or stories",
                unlocked = totalActivities >= 3,
                progressLabel = "${totalActivities.coerceAtMost(3)} / 3",
                iconKey = "book"
            ),
            ChildRewardBadge(
                id = "retry_champ",
                title = "Brave Practiser",
                subtitle = "Completed 2 clear voice practices in Speaking Studio",
                unlocked = totalRecordings >= 2,
                progressLabel = "${totalRecordings.coerceAtMost(2)} / 2",
                iconKey = "repeat"
            ),
            ChildRewardBadge(
                id = "bilingual_explorer",
                title = "Bilingual Explorer",
                subtitle = "Completed a practice using Hindi or Hinglish",
                unlocked = bilingualUses >= 1,
                progressLabel = if (bilingualUses >= 1) "Unlocked!" else "Try Hindi or mix",
                iconKey = "bilingual"
            ),
            ChildRewardBadge(
                id = "curious_talker",
                title = "Curious Listener",
                subtitle = "Chatted with the gentle Speaking Coach",
                unlocked = totalCoach >= 1,
                progressLabel = "${totalCoach.coerceAtMost(1)} / 1",
                iconKey = "heart"
            ),
            ChildRewardBadge(
                id = "steady_voice",
                title = "Steady Voice",
                subtitle = "Completed 7 speaking moments at your own pace",
                unlocked = totalActivities >= 7,
                progressLabel = "${totalActivities.coerceAtMost(7)} / 7",
                iconKey = "star"
            )
        )

        val unlockedCount = badges.count { it.unlocked }
        val totalStars = (totalActivities * 2 + unlockedCount * 5)
        val message = when {
            totalActivities == 0 -> "Every star starts with one small hello. Try your first mission anytime!"
            unlockedCount == badges.size -> "You unlocked every milestone badge by showing up with curiosity!"
            else -> "You're growing steadily at your own pace — no rush, no scores to beat."
        }

        return ChildRewardsSummary(
            totalStars = totalStars,
            unlockedCount = unlockedCount,
            badges = badges,
            encouragementMessage = message
        )
    }
}
