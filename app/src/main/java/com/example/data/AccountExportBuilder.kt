package com.example.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds a privacy-safe, bulk account-wide JSON export for the authenticated guardian.
 * Explicitly excludes raw FCM device tokens and internal safety rule names, and applies
 * defensive PII redaction to free-text fields.
 */
object AccountExportBuilder {

    fun buildExportJson(
        exportedAtIso: String,
        preferences: GuardianPreferences,
        consentRecords: List<ConsentRecord>,
        learners: List<LearnerProfile>,
        evidenceByLearner: Map<String, List<EvidenceEntry>>,
        missionsByLearner: Map<String, List<DailyMission>>,
        evaluationsByLearner: Map<String, List<SpeechEvaluation>>,
        reportsByLearner: Map<String, List<IntelligenceReport>>,
        progressByLearner: Map<String, List<ProgressReport>>,
        coachSessionsByLearner: Map<String, List<CoachSession>>,
        safetyAuditLogs: List<SafetyAuditLog>
    ): String {
        val root = JSONObject()
        root.put("schema_version", "meeba-export-v1")
        root.put("exported_at", exportedAtIso)
        root.put("safety_policy_version", SafetyPolicyConstants.SAFETY_POLICY_VERSION)
        root.put("retention_days_safety_logs", SafetyPolicyConstants.DEFAULT_RETENTION_DAYS)
        root.put(
            "excluded_fields_note",
            "Device push tokens (FCM), authentication credentials, raw unredacted child crisis text, and internal moderation rules are intentionally excluded."
        )

        root.put(
            "guardian_preferences",
            JSONObject().apply {
                put("safeguarding_alerts_enabled", preferences.safeguardingAlertsEnabled)
                put("routine_block_summary_enabled", preferences.routineBlockSummaryEnabled)
                put("ai_processing_consent_granted", preferences.aiProcessingConsentGranted)
                put("consent_policy_version", preferences.consentPolicyVersion)
            }
        )

        root.put(
            "consent_history",
            JSONArray().apply {
                consentRecords.forEach { rec ->
                    put(
                        JSONObject().apply {
                            put("id", rec.id)
                            put("action", rec.action)
                            put("scope", rec.scope)
                            put("policy_version", rec.policyVersion)
                            put("ai_processing_enabled", rec.aiProcessingEnabled)
                            put("safeguarding_alerts_enabled", rec.safeguardingAlertsEnabled)
                            put("source", rec.source)
                            put("created_at_epoch_sec", rec.createdAt?.seconds ?: JSONObject.NULL)
                        }
                    )
                }
            }
        )

        root.put(
            "learners",
            JSONArray().apply {
                learners.forEach { learner ->
                    put(
                        JSONObject().apply {
                            put("id", learner.id)
                            put("display_name", learner.displayName)
                            put("age_band", learner.ageBand)
                            put("grade", learner.grade)
                            put("preferred_language", learner.preferredLanguage)
                            put("interests", JSONArray(learner.interests))
                            put("baseline_summary", ChildSafetyGuard.redactSensitiveInfo(learner.baselineSummary))
                            put("evidence_count", evidenceByLearner[learner.id]?.size ?: 0)
                            put("missions_count", missionsByLearner[learner.id]?.size ?: 0)
                            put("evaluations_count", evaluationsByLearner[learner.id]?.size ?: 0)
                            put("reports_count", reportsByLearner[learner.id]?.size ?: 0)
                            put("progress_reports_count", progressByLearner[learner.id]?.size ?: 0)
                            put("coach_sessions_count", coachSessionsByLearner[learner.id]?.size ?: 0)

                            put(
                                "evidence",
                                JSONArray().apply {
                                    evidenceByLearner[learner.id].orEmpty().forEach { ev ->
                                        put(
                                            JSONObject().apply {
                                                put("id", ev.id)
                                                put("source_type", ev.sourceType)
                                                put("title", ev.title)
                                                put("language_used", ev.languageUsed)
                                                put("observed_fact", ChildSafetyGuard.redactSensitiveInfo(ev.observedFact))
                                                put("parent_note", ChildSafetyGuard.redactSensitiveInfo(ev.parentNote))
                                            }
                                        )
                                    }
                                }
                            )
                            put(
                                "missions",
                                JSONArray().apply {
                                    missionsByLearner[learner.id].orEmpty().forEach { m ->
                                        put(
                                            JSONObject().apply {
                                                put("id", m.id)
                                                put("title", m.title)
                                                put("rubric_id", m.rubricId)
                                                put("completed", m.completed)
                                                put("safety_passed", m.safetyPassed)
                                            }
                                        )
                                    }
                                }
                            )
                            put(
                                "evaluations",
                                JSONArray().apply {
                                    evaluationsByLearner[learner.id].orEmpty().forEach { ev ->
                                        put(
                                            JSONObject().apply {
                                                put("id", ev.id)
                                                put("rubric_id", ev.rubricId)
                                                put("target_skill", ev.targetSkill)
                                                put("transcript_preview", ChildSafetyGuard.redactSensitiveInfo(ev.transcriptPreview))
                                                put("guardrail_passed", ev.guardrailPassed)
                                            }
                                        )
                                    }
                                }
                            )
                            put(
                                "intelligence_reports",
                                JSONArray().apply {
                                    reportsByLearner[learner.id].orEmpty().forEach { r ->
                                        put(
                                            JSONObject().apply {
                                                put("id", r.id)
                                                put("learner_stage", r.learnerStage)
                                                put("recommended_level", r.recommendedLevel)
                                                put("guardrail_passed", r.guardrailPassed)
                                            }
                                        )
                                    }
                                }
                            )
                            put(
                                "progress_reports",
                                JSONArray().apply {
                                    progressByLearner[learner.id].orEmpty().forEach { p ->
                                        put(
                                            JSONObject().apply {
                                                put("id", p.id)
                                                put("age_band_used", p.ageBandUsed)
                                                put("guardrail_passed", p.guardrailPassed)
                                            }
                                        )
                                    }
                                }
                            )
                            put(
                                "coach_sessions",
                                JSONArray().apply {
                                    coachSessionsByLearner[learner.id].orEmpty().forEach { s ->
                                        put(
                                            JSONObject().apply {
                                                put("id", s.id)
                                                put("final_stage", s.finalStage)
                                                put("safety_escalated", s.safetyEscalated)
                                                put("guardrail_passed", s.guardrailPassed)
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    )
                }
            }
        )

        root.put(
            "safety_audit_logs",
            JSONArray().apply {
                safetyAuditLogs.forEach { log ->
                    put(
                        JSONObject().apply {
                            put("id", log.id)
                            put("learner_id", log.learnerId)
                            put("source_type", log.sourceType)
                            put("action", log.action)
                            put("severity", log.severity)
                            put("event_kind", log.eventKind)
                            put("review_status", log.reviewStatus)
                            put("notification_status", log.notificationStatus)
                            put("detected_categories", JSONArray(log.detectedCategories))
                            put("adult_summary", ChildSafetyGuard.redactSensitiveInfo(log.adultSummary))
                            put("created_at_epoch_sec", log.createdAt?.seconds ?: JSONObject.NULL)
                            put("expire_at_epoch_sec", log.expireAt?.seconds ?: JSONObject.NULL)
                        }
                    )
                }
            }
        )

        return root.toString(2)
    }
}
