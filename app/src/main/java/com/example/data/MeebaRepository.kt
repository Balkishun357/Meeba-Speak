package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MeebaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Please sign in with Google to access Meeba Speak records.")
        }
        return uid
    }

    private fun learnersCollection(uid: String) =
        db.collection("users").document(uid).collection("learners")

    private fun evidenceCollection(uid: String, learnerId: String) =
        learnersCollection(uid).document(learnerId).collection("evidence")

    private fun reportsCollection(uid: String, learnerId: String) =
        learnersCollection(uid).document(learnerId).collection("reports")

    private fun missionsCollection(uid: String, learnerId: String) =
        learnersCollection(uid).document(learnerId).collection("missions")

    private fun evaluationsCollection(uid: String, learnerId: String) =
        learnersCollection(uid).document(learnerId).collection("evaluations")

    private fun coachSessionsCollection(uid: String, learnerId: String) =
        learnersCollection(uid).document(learnerId).collection("coachSessions")

    private fun progressReportsCollection(uid: String, learnerId: String) =
        learnersCollection(uid).document(learnerId).collection("progressReports")

    private fun safetyAuditLogsCollection(uid: String) =
        db.collection("users").document(uid).collection("safetyAuditLogs")

    private fun guardianSettingsDoc(uid: String) =
        db.collection("users").document(uid).collection("guardianSettings").document("preferences")

    private fun notificationTokensCollection(uid: String) =
        db.collection("users").document(uid).collection("notificationTokens")

    private fun consentRecordsCollection(uid: String) =
        db.collection("users").document(uid).collection("consentRecords")

    fun observeLearners(userId: String): Flow<List<LearnerProfile>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/learners"
        emitAll(
            learnersCollection(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LearnerProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeEvidence(userId: String, learnerId: String): Flow<List<EvidenceEntry>> = flow {
        require(userId.isNotBlank() && learnerId.isNotBlank())
        val path = "users/$userId/learners/$learnerId/evidence"
        emitAll(
            evidenceCollection(userId, learnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EvidenceEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeReports(userId: String, learnerId: String): Flow<List<IntelligenceReport>> = flow {
        require(userId.isNotBlank() && learnerId.isNotBlank())
        val path = "users/$userId/learners/$learnerId/reports"
        emitAll(
            reportsCollection(userId, learnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        IntelligenceReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMissions(userId: String, learnerId: String): Flow<List<DailyMission>> = flow {
        require(userId.isNotBlank() && learnerId.isNotBlank())
        val path = "users/$userId/learners/$learnerId/missions"
        emitAll(
            missionsCollection(userId, learnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DailyMission::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeEvaluations(userId: String, learnerId: String): Flow<List<SpeechEvaluation>> = flow {
        require(userId.isNotBlank() && learnerId.isNotBlank())
        val path = "users/$userId/learners/$learnerId/evaluations"
        emitAll(
            evaluationsCollection(userId, learnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SpeechEvaluation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCoachSessions(userId: String, learnerId: String): Flow<List<CoachSession>> = flow {
        require(userId.isNotBlank() && learnerId.isNotBlank())
        val path = "users/$userId/learners/$learnerId/coachSessions"
        emitAll(
            coachSessionsCollection(userId, learnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CoachSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeProgressReports(userId: String, learnerId: String): Flow<List<ProgressReport>> = flow {
        require(userId.isNotBlank() && learnerId.isNotBlank())
        val path = "users/$userId/learners/$learnerId/progressReports"
        emitAll(
            progressReportsCollection(userId, learnerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ProgressReport::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveLearnerProfile(
        existingLearnerId: String?,
        displayName: String,
        ageBand: String,
        grade: String,
        preferredLanguage: String,
        bilingualBalanceNote: String,
        interests: List<String>,
        baselineSummary: String,
        baselineContexts: String,
        baselineListeningNote: String,
        baselineComfortNote: String
    ): Result<String> {
        var docPath = "users/unknown/learners"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().take(60)
            val cleanGrade = grade.trim().take(40)
            val cleanInterests = interests.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(12)
            require(cleanName.isNotEmpty()) { "Learner name is required." }
            require(cleanGrade.isNotEmpty()) { "Grade is required." }
            require(ageBand in MeebaConstants.AGE_BANDS) { "Invalid age band." }
            require(preferredLanguage in MeebaConstants.PREFERRED_LANGUAGES) { "Invalid preferred language." }

            if (existingLearnerId.isNullOrBlank()) {
                val docRef = learnersCollection(uid).document()
                docPath = docRef.path
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", cleanName)
                    put("ageBand", ageBand)
                    put("grade", cleanGrade)
                    put("preferredLanguage", preferredLanguage)
                    if (bilingualBalanceNote.isNotBlank()) put("bilingualBalanceNote", bilingualBalanceNote.trim().take(500))
                    put("interests", cleanInterests)
                    put("baselineSummary", baselineSummary.trim().take(1500))
                    if (baselineContexts.isNotBlank()) put("baselineContexts", baselineContexts.trim().take(400))
                    if (baselineListeningNote.isNotBlank()) put("baselineListeningNote", baselineListeningNote.trim().take(600))
                    if (baselineComfortNote.isNotBlank()) put("baselineComfortNote", baselineComfortNote.trim().take(600))
                    put("evidenceCount", 0L)
                    put("reportCount", 0L)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
                Result.success(docRef.id)
            } else {
                val docRef = learnersCollection(uid).document(existingLearnerId)
                docPath = docRef.path
                val updates = mutableMapOf<String, Any>(
                    "displayName" to cleanName,
                    "ageBand" to ageBand,
                    "grade" to cleanGrade,
                    "preferredLanguage" to preferredLanguage,
                    "bilingualBalanceNote" to bilingualBalanceNote.trim().take(500),
                    "interests" to cleanInterests,
                    "baselineSummary" to baselineSummary.trim().take(1500),
                    "baselineContexts" to baselineContexts.trim().take(400),
                    "baselineListeningNote" to baselineListeningNote.trim().take(600),
                    "baselineComfortNote" to baselineComfortNote.trim().take(600),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
                Result.success(existingLearnerId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existingLearnerId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteLearnerProfile(learnerId: String): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId"
        return try {
            val uid = requireUserId()
            require(learnerId.isNotBlank())
            val learnerRef = learnersCollection(uid).document(learnerId)
            docPath = learnerRef.path
            // Clean up child subcollections before deleting parent profile
            val evidenceSnap = evidenceCollection(uid, learnerId).get().await()
            val reportSnap = reportsCollection(uid, learnerId).get().await()
            val missionSnap = missionsCollection(uid, learnerId).get().await()
            val evalSnap = evaluationsCollection(uid, learnerId).get().await()
            val coachSnap = coachSessionsCollection(uid, learnerId).get().await()
            val progressSnap = progressReportsCollection(uid, learnerId).get().await()
            val safetyLogSnap = safetyAuditLogsCollection(uid)
                .whereEqualTo("learnerId", learnerId)
                .get()
                .await()
            val batch = db.batch()
            evidenceSnap.documents.forEach { batch.delete(it.reference) }
            reportSnap.documents.forEach { batch.delete(it.reference) }
            missionSnap.documents.forEach { batch.delete(it.reference) }
            evalSnap.documents.forEach { batch.delete(it.reference) }
            coachSnap.documents.forEach { batch.delete(it.reference) }
            progressSnap.documents.forEach { batch.delete(it.reference) }
            safetyLogSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(learnerRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addEvidenceEntry(
        learnerId: String,
        sourceType: EvidenceSourceType,
        title: String,
        context: String,
        languageUsed: String,
        observedFact: String,
        parentNote: String,
        activityDateLabel: String
    ): Result<String> {
        var docPath = "users/unknown/learners/$learnerId/evidence"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(120)
            val cleanContext = context.trim().take(100)
            val cleanFact = observedFact.trim().take(1500)
            require(cleanTitle.length >= 2) { "Title must be at least 2 characters." }
            require(cleanContext.length >= 2) { "Context is required." }
            require(cleanFact.length >= 5) { "Observed fact must be at least 5 characters." }
            require(languageUsed in MeebaConstants.EVIDENCE_LANGUAGES) { "Invalid language selection." }

            val learnerRef = learnersCollection(uid).document(learnerId)
            val evRef = evidenceCollection(uid, learnerId).document()
            docPath = evRef.path

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("learnerId", learnerId)
                put("sourceType", sourceType.value)
                put("title", cleanTitle)
                put("context", cleanContext)
                put("languageUsed", languageUsed)
                put("observedFact", cleanFact)
                if (parentNote.isNotBlank()) put("parentNote", parentNote.trim().take(800))
                if (activityDateLabel.isNotBlank()) put("activityDateLabel", activityDateLabel.trim().take(60))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.set(evRef, payload)
            batch.update(
                learnerRef,
                mapOf(
                    "evidenceCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(evRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEvidenceEntry(learnerId: String, evidenceId: String, currentCount: Long): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/evidence/$evidenceId"
        return try {
            val uid = requireUserId()
            val learnerRef = learnersCollection(uid).document(learnerId)
            val evRef = evidenceCollection(uid, learnerId).document(evidenceId)
            docPath = evRef.path
            val batch = db.batch()
            batch.delete(evRef)
            val nextCount = (currentCount - 1L).coerceAtLeast(0L)
            batch.update(
                learnerRef,
                mapOf(
                    "evidenceCount" to nextCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveIntelligenceReport(
        learnerId: String,
        generated: ValidatedReportPayload,
        ageBandUsed: String,
        evidenceCountUsed: Int,
        previousReportId: String?,
        modelUsed: String
    ): Result<IntelligenceReport> {
        var docPath = "users/unknown/learners/$learnerId/reports"
        return try {
            val uid = requireUserId()
            val learnerRef = learnersCollection(uid).document(learnerId)
            val reportRef = reportsCollection(uid, learnerId).document()
            docPath = reportRef.path

            val skillsMaps = generated.demonstratedSkills.take(12).map { s ->
                mapOf(
                    "skill" to s.skill.take(160),
                    "evidence" to s.evidence.take(500),
                    "context" to s.context.take(120),
                    "languageNoted" to s.languageNoted.take(80),
                    "verificationStatus" to s.verificationStatus.take(40)
                )
            }
            val targetsMaps = generated.practiceTargets.take(12).map { t ->
                mapOf(
                    "objective" to t.objective.take(260),
                    "groundedIn" to t.groundedIn.take(360),
                    "bilingualActivity" to t.bilingualActivity.take(400),
                    "timeframe" to t.timeframe.take(80)
                )
            }
            val gapsMaps = generated.evidenceGaps.take(12).map { g ->
                mapOf(
                    "area" to g.area.take(160),
                    "unknownDetail" to g.unknownDetail.take(360),
                    "suggestedObservation" to g.suggestedObservation.take(360)
                )
            }
            val nextMap = mapOf<String, Any>(
                "focusAreas" to generated.nextAssessment.focusAreas.take(8).map { it.take(160) },
                "suggestedActivity" to generated.nextAssessment.suggestedActivity.take(1000),
                "timeframe" to generated.nextAssessment.timeframe.take(120),
                "languageMode" to generated.nextAssessment.languageMode.take(120)
            )
            val checks = generated.guardrailChecks.take(10).map { it.take(80) }

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("learnerId", learnerId)
                put("learnerStage", generated.learnerStage.take(120))
                put("recommendedLevel", generated.recommendedLevel.take(80))
                put("recommendedLevelLabel", generated.recommendedLevelLabel.take(140))
                put("recommendedLevelRationale", generated.recommendedLevelRationale.take(1500))
                put("ageBandUsed", ageBandUsed)
                put("evidenceCountUsed", evidenceCountUsed.toLong())
                if (!previousReportId.isNullOrBlank()) put("previousReportId", previousReportId.take(128))
                put("selfComparisonNote", generated.selfComparisonNote.take(1500))
                put("assumptionsAvoidedNote", generated.assumptionsAvoidedNote.take(1500))
                put("demonstratedSkills", skillsMaps)
                put("practiceTargets", targetsMaps)
                put("evidenceGaps", gapsMaps)
                put("nextAssessment", nextMap)
                put("guardrailPassed", generated.guardrailPassed)
                put("guardrailChecks", checks)
                put("modelUsed", modelUsed.take(100))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.set(reportRef, payload)
            batch.update(
                learnerRef,
                mapOf(
                    "reportCount" to FieldValue.increment(1L),
                    "latestRecommendedLevel" to generated.recommendedLevel.take(80),
                    "latestLearnerStage" to generated.learnerStage.take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            val saved = IntelligenceReport(
                id = reportRef.id,
                userId = uid,
                learnerId = learnerId,
                learnerStage = generated.learnerStage,
                recommendedLevel = generated.recommendedLevel,
                recommendedLevelLabel = generated.recommendedLevelLabel,
                recommendedLevelRationale = generated.recommendedLevelRationale,
                ageBandUsed = ageBandUsed,
                evidenceCountUsed = evidenceCountUsed.toLong(),
                previousReportId = previousReportId.orEmpty(),
                selfComparisonNote = generated.selfComparisonNote,
                assumptionsAvoidedNote = generated.assumptionsAvoidedNote,
                demonstratedSkills = skillsMaps,
                practiceTargets = targetsMaps,
                evidenceGaps = gapsMaps,
                nextAssessment = nextMap,
                guardrailPassed = generated.guardrailPassed,
                guardrailChecks = checks,
                modelUsed = modelUsed,
                createdAt = null,
                updatedAt = null
            )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteReport(learnerId: String, reportId: String, currentCount: Long): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/reports/$reportId"
        return try {
            val uid = requireUserId()
            val learnerRef = learnersCollection(uid).document(learnerId)
            val reportRef = reportsCollection(uid, learnerId).document(reportId)
            docPath = reportRef.path
            val batch = db.batch()
            batch.delete(reportRef)
            batch.update(
                learnerRef,
                mapOf(
                    "reportCount" to (currentCount - 1L).coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveDailyMission(
        learnerId: String,
        request: DailyMissionRequest,
        generated: ValidatedDailyMissionPayload,
        modelUsed: String
    ): Result<DailyMission> {
        var docPath = "users/unknown/learners/$learnerId/missions"
        return try {
            val uid = requireUserId()
            require(learnerId.isNotBlank())
            val missionRef = missionsCollection(uid, learnerId).document()
            docPath = missionRef.path

            val safeQuestions = generated.guidingQuestions.take(6).map { it.take(300) }
            val safeChecks = generated.safetyChecks.take(10).map { it.take(80) }
            val cleanAge = request.childAge.coerceIn(4, 18)

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("learnerId", learnerId)
                put("childAge", cleanAge.toLong())
                put("ageBand", request.ageBand)
                put("learningAcademy", request.learningAcademy.take(100))
                put("learningLevel", request.learningLevel.take(100))
                put("targetSkill", request.targetSkill.take(100))
                put("difficulty", request.activityDifficulty.take(20))
                put("approvedActivityId", generated.approvedActivityId.take(40))
                put("title", generated.title.take(160))
                put("instructions", generated.instructions.take(2000))
                put("objective", generated.objective.take(600))
                put("guidingQuestions", safeQuestions)
                put("duration", generated.duration.take(80))
                put("language", generated.language.take(120))
                put("practiceTarget", generated.practiceTarget.take(600))
                put("rubricId", generated.rubricId.take(40))
                put("optionalParentActivity", generated.optionalParentActivity.take(800))
                put("completionCriteria", generated.completionCriteria.take(600))
                put("completed", false)
                put("safetyPassed", generated.safetyPassed)
                put("safetyChecks", safeChecks)
                put("modelUsed", modelUsed.take(100))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            missionRef.set(payload).await()

            Result.success(
                DailyMission(
                    id = missionRef.id,
                    userId = uid,
                    learnerId = learnerId,
                    childAge = cleanAge.toLong(),
                    ageBand = request.ageBand,
                    learningAcademy = request.learningAcademy,
                    learningLevel = request.learningLevel,
                    targetSkill = request.targetSkill,
                    difficulty = request.activityDifficulty,
                    approvedActivityId = generated.approvedActivityId,
                    title = generated.title,
                    instructions = generated.instructions,
                    objective = generated.objective,
                    guidingQuestions = safeQuestions,
                    duration = generated.duration,
                    language = generated.language,
                    practiceTarget = generated.practiceTarget,
                    rubricId = generated.rubricId,
                    optionalParentActivity = generated.optionalParentActivity,
                    completionCriteria = generated.completionCriteria,
                    completed = false,
                    safetyPassed = generated.safetyPassed,
                    safetyChecks = safeChecks,
                    modelUsed = modelUsed,
                    createdAt = null,
                    updatedAt = null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleMissionCompleted(
        learnerId: String,
        missionId: String,
        completed: Boolean
    ): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/missions/$missionId"
        return try {
            val uid = requireUserId()
            val missionRef = missionsCollection(uid, learnerId).document(missionId)
            docPath = missionRef.path
            missionRef.update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMission(learnerId: String, missionId: String): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/missions/$missionId"
        return try {
            val uid = requireUserId()
            val missionRef = missionsCollection(uid, learnerId).document(missionId)
            docPath = missionRef.path
            missionRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSpeechEvaluation(
        learnerId: String,
        request: SpeechEvaluationRequest,
        generated: ValidatedSpeechEvaluationPayload,
        modelUsed: String
    ): Result<SpeechEvaluation> {
        var docPath = "users/unknown/learners/$learnerId/evaluations"
        return try {
            val uid = requireUserId()
            require(learnerId.isNotBlank())
            val evalRef = evaluationsCollection(uid, learnerId).document()
            docPath = evalRef.path

            val scoresMaps = generated.scores.map { s ->
                buildMap<String, Any> {
                    put("dimensionKey", s.dimensionKey.take(60))
                    put("dimensionLabel", s.dimensionLabel.take(80))
                    put("status", s.status.take(40))
                    if (s.score != null) put("score", s.score.toLong())
                    put("rationale", s.rationale.take(400))
                }
            }
            val evidenceMaps = generated.evidence.take(16).map { ev ->
                mapOf(
                    "dimension" to ev.dimension.take(60),
                    "source" to ev.source.take(40),
                    "quoteOrFeature" to ev.quoteOrFeature.take(300),
                    "note" to ev.note.take(350)
                )
            }
            val safeStrengths = generated.strengths.take(8).map { it.take(240) }
            val improvementMaps = generated.improvementTargets.take(2).map { imp ->
                mapOf(
                    "targetSkill" to imp.targetSkill.take(100),
                    "action" to imp.action.take(350),
                    "groundedIn" to imp.groundedIn.take(300)
                )
            }
            val q = generated.evaluationQuality
            val qualityMap = mapOf<String, Any>(
                "transcriptStatus" to q.transcriptStatus.take(40),
                "audioFeaturesStatus" to q.audioFeaturesStatus.take(40),
                "evidenceSufficiency" to q.evidenceSufficiency.take(40),
                "possibleTranscriptErrors" to q.possibleTranscriptErrors.take(400),
                "missingEvidenceNotes" to q.missingEvidenceNotes.take(8).map { it.take(240) },
                "rubricId" to q.rubricId.take(40),
                "guardrailNotes" to q.guardrailNotes.take(400)
            )
            val safeChecks = generated.guardrailChecks.take(10).map { it.take(80) }
            // Defensive PII redaction before persistence — raw personal details are NEVER stored.
            val transcriptPreview = ChildSafetyGuard.redactSensitiveInfo(request.transcript.trim()).take(3000)
            val safeInstructions = ChildSafetyGuard.redactSensitiveInfo(request.activityInstructions.trim()).take(2000)
            val audioSummary = request.audioFeatures.toSummaryText().take(400)

            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("learnerId", learnerId)
                if (!request.missionId.isNullOrBlank()) put("missionId", request.missionId.take(128))
                put("ageBand", request.ageBand)
                put("targetSkill", request.targetSkill.take(100))
                put("language", request.language.take(120))
                put("rubricId", request.rubricId.take(40))
                put("activityInstructions", safeInstructions)
                put("transcriptPreview", transcriptPreview)
                put("audioFeaturesSummary", audioSummary)
                put("scores", scoresMaps)
                put("evidence", evidenceMaps)
                put("strengths", safeStrengths)
                put("improvementTargets", improvementMaps)
                put("evaluationQuality", qualityMap)
                put("guardrailPassed", generated.guardrailPassed)
                put("guardrailChecks", safeChecks)
                put("modelUsed", modelUsed.take(100))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            evalRef.set(payload).await()

            Result.success(
                SpeechEvaluation(
                    id = evalRef.id,
                    userId = uid,
                    learnerId = learnerId,
                    missionId = request.missionId.orEmpty(),
                    ageBand = request.ageBand,
                    targetSkill = request.targetSkill,
                    language = request.language,
                    rubricId = request.rubricId,
                    activityInstructions = safeInstructions,
                    transcriptPreview = transcriptPreview,
                    audioFeaturesSummary = audioSummary,
                    scores = scoresMaps,
                    evidence = evidenceMaps,
                    strengths = safeStrengths,
                    improvementTargets = improvementMaps,
                    evaluationQuality = qualityMap,
                    guardrailPassed = generated.guardrailPassed,
                    guardrailChecks = safeChecks,
                    modelUsed = modelUsed,
                    createdAt = null,
                    updatedAt = null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEvaluation(learnerId: String, evaluationId: String): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/evaluations/$evaluationId"
        return try {
            val uid = requireUserId()
            val evalRef = evaluationsCollection(uid, learnerId).document(evaluationId)
            docPath = evalRef.path
            evalRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveCoachSession(
        learnerId: String,
        ageBand: String,
        language: String,
        topic: String,
        finalStage: CoachStage,
        firstQuestion: String,
        followUpQuestion: String,
        practiceSuggestion: String,
        closureMessage: String,
        safetyEscalated: Boolean,
        guardrailPassed: Boolean,
        modelUsed: String
    ): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/coachSessions"
        return try {
            val uid = requireUserId()
            require(learnerId.isNotBlank())
            val sessionRef = coachSessionsCollection(uid, learnerId).document()
            docPath = sessionRef.path

            val safeStage = if (finalStage == CoachStage.SAFETY_PAUSE) "SAFETY_PAUSE" else "CLOSURE"
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("learnerId", learnerId)
                put("ageBand", ageBand)
                put("language", language.take(120))
                put("topic", topic.trim().ifBlank { "Speaking practice" }.take(120))
                put("finalStage", safeStage)
                put("firstQuestion", firstQuestion.take(300))
                put("followUpQuestion", followUpQuestion.take(300))
                put("practiceSuggestion", practiceSuggestion.take(400))
                put("closureMessage", closureMessage.take(400))
                put("safetyEscalated", safetyEscalated)
                put("guardrailPassed", guardrailPassed)
                put("modelUsed", modelUsed.take(100))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            sessionRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveProgressReport(
        learnerId: String,
        input: ProgressHistoryInput,
        generated: ValidatedProgressReportPayload,
        modelUsed: String
    ): Result<ProgressReport> {
        var docPath = "users/unknown/learners/$learnerId/progressReports"
        return try {
            val uid = requireUserId()
            require(learnerId.isNotBlank())
            val docRef = progressReportsCollection(uid, learnerId).document()
            docPath = docRef.path

            val s = generated.overallSummary
            val summaryMap = mapOf<String, Any>(
                "summaryText" to s.summaryText.take(1500),
                "baselineComparison" to s.baselineComparison.take(1000),
                "participationVsMastery" to s.participationVsMastery.take(1000),
                "parentReportPlainLanguage" to s.parentReportPlainLanguage.take(1500)
            )
            val trendMaps = generated.skillTrends.take(12).map { t ->
                mapOf<String, Any>(
                    "skill" to t.skill.take(120),
                    "trendStatus" to t.trendStatus.take(40),
                    "comparableEvidence" to t.comparableEvidence,
                    "rubricOrDifficultyNote" to t.rubricOrDifficultyNote.take(400),
                    "evidenceSummary" to t.evidenceSummary.take(500)
                )
            }
            val q = generated.evidenceQuality
            val qualityMap = mapOf<String, Any>(
                "overallRating" to q.overallRating.take(40),
                "comparableRubricCount" to q.comparableRubricCount.toLong(),
                "rubricOrDifficultyChanges" to q.rubricOrDifficultyChanges.take(800),
                "participationCount" to q.participationCount.toLong(),
                "verifiedMasteryObservations" to q.verifiedMasteryObservations.toLong(),
                "insufficientOrContradictoryNotes" to q.insufficientOrContradictoryNotes.take(10).map { it.take(300) },
                "teacherObservationsAuthorized" to q.teacherObservationsAuthorized
            )
            val safeStrengths = generated.strengths.take(10).map { it.take(260) }
            val priorityMaps = generated.practicePriorities.take(8).map { p ->
                mapOf<String, Any>(
                    "skill" to p.skill.take(120),
                    "reason" to p.reason.take(400),
                    "nextObjective" to p.nextObjective.take(400),
                    "groundedIn" to p.groundedIn.take(300)
                )
            }
            val activityMaps = generated.recommendedActivities.take(8).map { a ->
                mapOf<String, Any>(
                    "title" to a.title.take(140),
                    "focusSkill" to a.focusSkill.take(120),
                    "languageMode" to a.languageMode.take(100),
                    "duration" to a.duration.take(80),
                    "activityType" to a.activityType.take(100),
                    "parentTip" to a.parentTip.take(400)
                )
            }
            val safeChecks = generated.guardrailChecks.take(10).map { it.take(80) }

            val teacherIncluded = input.teacherObservationsAuthorized && input.teacherObservationsText.isNotBlank()
            val payload = buildMap<String, Any> {
                put("userId", uid)
                put("learnerId", learnerId)
                put("ageBandUsed", input.learner.ageBand)
                put("assessmentsAnalyzedCount", input.reports.size.toLong())
                put("evaluationsAnalyzedCount", input.evaluations.size.toLong())
                put("completedActivitiesCount", input.totalParticipationCount.toLong())
                put("parentObservationsCount", input.parentObservations.size.toLong())
                put("teacherObservationsIncluded", teacherIncluded)
                put("overallLearningSummary", summaryMap)
                put("skillTrends", trendMaps)
                put("evidenceQuality", qualityMap)
                put("strengths", safeStrengths)
                put("practicePriorities", priorityMaps)
                put("recommendedActivities", activityMaps)
                put("guardrailPassed", generated.guardrailPassed)
                put("guardrailChecks", safeChecks)
                put("modelUsed", modelUsed.take(100))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.set(payload).await()

            Result.success(
                ProgressReport(
                    id = docRef.id,
                    userId = uid,
                    learnerId = learnerId,
                    ageBandUsed = input.learner.ageBand,
                    assessmentsAnalyzedCount = input.reports.size.toLong(),
                    evaluationsAnalyzedCount = input.evaluations.size.toLong(),
                    completedActivitiesCount = input.totalParticipationCount.toLong(),
                    parentObservationsCount = input.parentObservations.size.toLong(),
                    teacherObservationsIncluded = teacherIncluded,
                    overallLearningSummary = summaryMap,
                    skillTrends = trendMaps,
                    evidenceQuality = qualityMap,
                    strengths = safeStrengths,
                    practicePriorities = priorityMaps,
                    recommendedActivities = activityMaps,
                    guardrailPassed = generated.guardrailPassed,
                    guardrailChecks = safeChecks,
                    modelUsed = modelUsed,
                    createdAt = null,
                    updatedAt = null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProgressReport(learnerId: String, progressReportId: String): Result<Unit> {
        var docPath = "users/unknown/learners/$learnerId/progressReports/$progressReportId"
        return try {
            val uid = requireUserId()
            val ref = progressReportsCollection(uid, learnerId).document(progressReportId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeSafetyAuditLogs(userId: String): Flow<List<SafetyAuditLog>> = flow {
        require(userId.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$userId/safetyAuditLogs"
        emitAll(
            safetyAuditLogsCollection(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SafetyAuditLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveSafetyAuditLog(
        decision: SafetyDecision,
        prepared: SafetyEventCoordinator.PreparedSafetyEvent? = null
    ): Result<Unit> {
        var docPath = "users/unknown/safetyAuditLogs"
        return try {
            if (prepared?.isDuplicate == true) {
                return Result.success(Unit)
            }
            val uid = requireUserId()
            val ref = if (prepared != null && prepared.documentId.isNotBlank()) {
                safetyAuditLogsCollection(uid).document(prepared.documentId)
            } else {
                safetyAuditLogsCollection(uid).document()
            }
            docPath = ref.path
            val eventKind = prepared?.eventKind ?: decision.eventKind
            val reviewStatus = prepared?.reviewStatus ?: if (decision.requiresAdultReview) {
                SafetyReviewStatus.PENDING_REVIEW
            } else {
                SafetyReviewStatus.NOT_REQUIRED
            }
            val notificationStatus = prepared?.notificationStatus ?: if (decision.requiresParentNotification) {
                SafetyNotificationStatus.IN_APP_PENDING
            } else {
                SafetyNotificationStatus.NOT_REQUIRED
            }
            // Privacy-first: NEVER persist raw unsafe text, contact details, or internal rule names.
            val payload = buildMap<String, Any> {
                put("userId", uid)
                if (decision.learnerId.isNotBlank()) put("learnerId", decision.learnerId.take(128))
                put("sourceType", decision.sourceType.value)
                put("ageBand", decision.ageBand)
                put("action", decision.action.value)
                put("severity", decision.severity.value)
                put("eventKind", eventKind.value)
                if (prepared != null) put("eventFingerprint", prepared.fingerprint.take(80))
                put("notificationStatus", notificationStatus.value)
                put("reviewStatus", reviewStatus.value)
                put("detectedCategories", decision.detectedCategories.map { it.code }.take(8))
                put("requiresAdultReview", decision.requiresAdultReview)
                put("adultSummary", ChildSafetyGuard.redactSensitiveInfo(decision.adultSummary).take(600))
                put("recommendedNextStep", decision.recommendedNextStep.take(400))
                put("screenedBy", decision.screenedBy.take(100))
                val expireAtMillis = System.currentTimeMillis() +
                    (com.example.config.RemoteAppConfigStore.effectiveSafetyRetentionDays() * 24L * 60L * 60L * 1000L)
                put("expireAt", com.google.firebase.Timestamp(java.util.Date(expireAtMillis)))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun reviewSafetyAuditLog(
        logId: String,
        reviewStatus: SafetyReviewStatus,
        reviewNote: String
    ): Result<Unit> {
        var docPath = "users/unknown/safetyAuditLogs/$logId"
        return try {
            val uid = requireUserId()
            val ref = safetyAuditLogsCollection(uid).document(logId)
            docPath = ref.path
            val safeNote = ChildSafetyGuard.redactSensitiveInfo(reviewNote.trim()).take(300)
            ref.update(
                mapOf(
                    "reviewStatus" to reviewStatus.value,
                    "reviewNote" to safeNote,
                    "reviewedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun purgeExpiredSafetyLogs(
        retentionDays: Long = com.example.config.RemoteAppConfigStore.effectiveSafetyRetentionDays()
    ): Result<Int> {
        var docPath = "users/unknown/safetyAuditLogs"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid/safetyAuditLogs"
            val cutoffMillis = System.currentTimeMillis() - (retentionDays * 24L * 60L * 60L * 1000L)
            val snap = safetyAuditLogsCollection(uid).get().await()
            val expired = snap.documents.filter { doc ->
                val ts = doc.getTimestamp("createdAt")
                ts != null && (ts.toDate().time < cutoffMillis)
            }
            if (expired.isEmpty()) return Result.success(0)
            val batch = db.batch()
            expired.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(expired.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeGuardianPreferencesChecked(userId: String): Flow<Result<GuardianPreferences>> = flow {
        require(userId.isNotBlank())
        val path = "users/$userId/guardianSettings/preferences"
        emitAll(
            guardianSettingsDoc(userId)
                .snapshots()
                .map { snapshot ->
                    Result.success(
                        snapshot.toObject(
                            GuardianPreferences::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: GuardianPreferences(userId = userId)
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    emit(Result.failure(firestoreError ?: error))
                }
        )
    }

    fun observeGuardianPreferences(userId: String): Flow<GuardianPreferences> =
        observeGuardianPreferencesChecked(userId).map { result ->
            result.getOrDefault(GuardianPreferences(userId = userId))
        }

    suspend fun saveGuardianPreferences(
        safeguardingAlertsEnabled: Boolean,
        routineBlockSummaryEnabled: Boolean,
        aiProcessingConsentGranted: Boolean,
        consentAction: ConsentAction = ConsentAction.UPDATED
    ): Result<Unit> {
        var docPath = "users/unknown/guardianSettings/preferences"
        return try {
            val uid = requireUserId()
            val prefRef = guardianSettingsDoc(uid)
            val consentRef = consentRecordsCollection(uid).document()
            docPath = prefRef.path
            db.runTransaction { transaction ->
                val existing = transaction.get(prefRef)
                val existingConsentTs = existing.getTimestamp("consentUpdatedAt")
                val existingCreatedAt = existing.getTimestamp("createdAt")
                val shouldStampConsent =
                    consentAction != ConsentAction.UPDATED ||
                        (aiProcessingConsentGranted && existingConsentTs == null)

                if (existing.exists()) {
                    val updates = mutableMapOf<String, Any>(
                        "safeguardingAlertsEnabled" to safeguardingAlertsEnabled,
                        "routineBlockSummaryEnabled" to routineBlockSummaryEnabled,
                        "aiProcessingConsentGranted" to aiProcessingConsentGranted,
                        "consentPolicyVersion" to SafetyPolicyConstants.CONSENT_POLICY_VERSION,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (shouldStampConsent) {
                        updates["consentUpdatedAt"] = FieldValue.serverTimestamp()
                    }
                    if (existingCreatedAt == null) {
                        updates["createdAt"] = FieldValue.serverTimestamp()
                    }
                    transaction.update(prefRef, updates)
                } else {
                    transaction.set(
                        prefRef,
                        mapOf(
                            "userId" to uid,
                            "safeguardingAlertsEnabled" to safeguardingAlertsEnabled,
                            "routineBlockSummaryEnabled" to routineBlockSummaryEnabled,
                            "aiProcessingConsentGranted" to aiProcessingConsentGranted,
                            "consentPolicyVersion" to SafetyPolicyConstants.CONSENT_POLICY_VERSION,
                            "consentUpdatedAt" to FieldValue.serverTimestamp(),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                transaction.set(
                    consentRef,
                    mapOf(
                        "userId" to uid,
                        "action" to consentAction.value,
                        "scope" to GuardianConsentPolicy.AI_PROCESSING_PURPOSE_SCOPE,
                        "policyVersion" to SafetyPolicyConstants.CONSENT_POLICY_VERSION,
                        "aiProcessingEnabled" to aiProcessingConsentGranted,
                        "safeguardingAlertsEnabled" to safeguardingAlertsEnabled,
                        "source" to "parent-app",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertNotificationToken(token: String, appVersion: String = "1.0"): Result<Unit> {
        var docPath = "users/unknown/notificationTokens"
        return try {
            val clean = token.trim()
            if (clean.length < 20 || clean.length > 512) {
                return Result.failure(IllegalArgumentException("Invalid FCM token format."))
            }
            val uid = requireUserId()
            val tokenHash = sha256Hex40(clean)
            val ref = notificationTokensCollection(uid).document(tokenHash)
            docPath = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "token" to clean,
                        "appVersion" to appVersion.take(40),
                        "active" to true,
                        "lastErrorCode" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "tokenHash" to tokenHash,
                        "token" to clean,
                        "platform" to "android",
                        "appVersion" to appVersion.take(40),
                        "active" to true,
                        "lastErrorCode" to "",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deactivateAllNotificationTokens(): Result<Unit> {
        var docPath = "users/unknown/notificationTokens"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid/notificationTokens"
            val snap = notificationTokensCollection(uid).get().await()
            if (snap.documents.isNotEmpty()) {
                val batch = db.batch()
                snap.documents.forEach {
                    batch.update(
                        it.reference,
                        mapOf(
                            "active" to false,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun buildBulkAccountExportJson(): Result<String> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val prefSnap = guardianSettingsDoc(uid).get().await()
            val prefs = prefSnap.toObject(GuardianPreferences::class.java) ?: GuardianPreferences(userId = uid)
            val consentSnap = consentRecordsCollection(uid).get().await()
            val consents = consentSnap.toObjects(ConsentRecord::class.java)
            val learners = learnersCollection(uid).get().await().toObjects(LearnerProfile::class.java)

            val evidenceMap = mutableMapOf<String, List<EvidenceEntry>>()
            val missionsMap = mutableMapOf<String, List<DailyMission>>()
            val evalsMap = mutableMapOf<String, List<SpeechEvaluation>>()
            val reportsMap = mutableMapOf<String, List<IntelligenceReport>>()
            val progressMap = mutableMapOf<String, List<ProgressReport>>()
            val coachMap = mutableMapOf<String, List<CoachSession>>()

            for (learner in learners) {
                evidenceMap[learner.id] = evidenceCollection(uid, learner.id).get().await().toObjects(EvidenceEntry::class.java)
                missionsMap[learner.id] = missionsCollection(uid, learner.id).get().await().toObjects(DailyMission::class.java)
                evalsMap[learner.id] = evaluationsCollection(uid, learner.id).get().await().toObjects(SpeechEvaluation::class.java)
                reportsMap[learner.id] = reportsCollection(uid, learner.id).get().await().toObjects(IntelligenceReport::class.java)
                progressMap[learner.id] = progressReportsCollection(uid, learner.id).get().await().toObjects(ProgressReport::class.java)
                coachMap[learner.id] = coachSessionsCollection(uid, learner.id).get().await().toObjects(CoachSession::class.java)
            }

            val safetyLogs = safetyAuditLogsCollection(uid).get().await().toObjects(SafetyAuditLog::class.java)
            val exportedAt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())

            Result.success(
                AccountExportBuilder.buildExportJson(
                    exportedAtIso = exportedAt,
                    preferences = prefs,
                    consentRecords = consents,
                    learners = learners,
                    evidenceByLearner = evidenceMap,
                    missionsByLearner = missionsMap,
                    evaluationsByLearner = evalsMap,
                    reportsByLearner = reportsMap,
                    progressByLearner = progressMap,
                    coachSessionsByLearner = coachMap,
                    safetyAuditLogs = safetyLogs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, docPath)
            Result.failure(e)
        }
    }

    suspend fun revokeConsentAndDeleteAllData(): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            // Step 1: Immediately disable AI processing & alerts so concurrent operations stop.
            saveGuardianPreferences(
                safeguardingAlertsEnabled = false,
                routineBlockSummaryEnabled = false,
                aiProcessingConsentGranted = false,
                consentAction = ConsentAction.REVOKED
            ).getOrThrow()
            // Step 2: Delete all learners + linked subcollections + linked safety logs.
            val learnersSnap = learnersCollection(uid).get().await()
            for (doc in learnersSnap.documents) {
                deleteLearnerProfile(doc.id).getOrThrow()
            }
            // Step 3: Delete remaining safety audit logs & FCM notification tokens.
            val logsSnap = safetyAuditLogsCollection(uid).get().await()
            val tokensSnap = notificationTokensCollection(uid).get().await()
            if (logsSnap.documents.isNotEmpty() || tokensSnap.documents.isNotEmpty()) {
                val batch = db.batch()
                logsSnap.documents.forEach { batch.delete(it.reference) }
                tokensSnap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSafetyAuditLog(logId: String): Result<Unit> {
        var docPath = "users/unknown/safetyAuditLogs/$logId"
        return try {
            val uid = requireUserId()
            val ref = safetyAuditLogsCollection(uid).document(logId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private fun sha256Hex40(value: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(40)
    }
}
