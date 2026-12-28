const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_parent_1";
const BOB_UID = "bob_parent_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validLearnerPayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Aarav",
    ageBand: "7-9",
    grade: "Grade 3",
    preferredLanguage: "Bilingual Hindi-English",
    bilingualBalanceNote: "Uses Hindi with grandparents and English in science class.",
    interests: ["Space", "Cricket", "Storybooks"],
    baselineSummary: "Retells short picture stories in Hindi with key English nouns.",
    baselineContexts: "Home and small-group reading",
    evidenceCount: 0,
    reportCount: 0,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validEvidencePayload(uid, learnerId, ts) {
  return {
    userId: uid,
    learnerId,
    sourceType: "ACTIVITY_EVIDENCE",
    title: "Solar system show-and-tell",
    context: "Home",
    languageUsed: "Mixed / Code-Switched",
    observedFact: "Explained planet order in Hindi and used English terms orbit and gravity without prompts.",
    parentNote: "Seemed comfortable answering follow-up questions about Mars.",
    activityDateLabel: "Dec 2026",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validReportPayload(uid, learnerId, ts) {
  return {
    userId: uid,
    learnerId,
    learnerStage: "Story Builders",
    recommendedLevel: "SB-2",
    recommendedLevelLabel: "Sequenced Bilingual Storytelling",
    recommendedLevelRationale: "Grounded in Aarav's own observed show-and-tell explanation.",
    ageBandUsed: "7-9",
    evidenceCountUsed: 1,
    selfComparisonNote: "First report establishing baseline for future self-comparison.",
    assumptionsAvoidedNote: "Did not assume confidence from speaking volume.",
    demonstratedSkills: [
      {
        skill: "Topic sequencing",
        evidence: "Listed planets in order during home show-and-tell",
        context: "Home",
        languageNoted: "Mixed / Code-Switched",
        verificationStatus: "OBSERVED",
      },
    ],
    practiceTargets: [
      {
        objective: "Add one cause-and-effect connector when describing events",
        groundedIn: "Observed noun recall during astronomy explanation",
        bilingualActivity: "Retell a cricket highlight using because / kyunki",
        timeframe: "Next 3 weeks",
      },
    ],
    evidenceGaps: [
      {
        area: "Unstructured peer discussion",
        unknownDetail: "No classroom peer-turn observation recorded yet",
        suggestedObservation: "Note one moment during group play or reading circle",
      },
    ],
    nextAssessment: {
      focusAreas: ["Cause-and-effect storytelling", "Peer listening turns"],
      suggestedActivity: "Two-minute bilingual comic strip retell",
      timeframe: "3 weeks",
      languageMode: "Bilingual Hindi-English",
    },
    guardrailPassed: true,
    guardrailChecks: ["Non-diagnostic", "No labels", "Self-referenced"],
    modelUsed: "gemini-4-hydrogen",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validMissionPayload(uid, learnerId, ts, overrides = {}) {
  return {
    userId: uid,
    learnerId,
    childAge: 8,
    ageBand: "7-9",
    learningAcademy: "Storytelling Academy",
    learningLevel: "SB-2",
    targetSkill: "Story Sequencing",
    difficulty: "Balanced",
    approvedActivityId: "ACT-SB-02",
    title: "Cricket Story Relay",
    instructions: "Share a 3-step cricket moment out loud away from the screen using simple sketches.",
    objective: "Sequence beginning, middle, and end naturally.",
    guidingQuestions: [
      "What happened first?",
      "Which moment surprised you?",
      "How did the story finish?"
    ],
    duration: "10 minutes",
    language: "Bilingual Hindi-English",
    practiceTarget: "Use one connector like then / phir while telling the story.",
    rubricId: "RUB-SB-02",
    optionalParentActivity: "Ask one playful follow-up question after listening.",
    completionCriteria: "Child shares all 3 steps in their own words.",
    completed: false,
    safetyPassed: true,
    safetyChecks: ["Schema verified", "Approved rubric RUB-SB-02", "Child-safe theme"],
    modelUsed: "gemini-4-hydrogen",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all learner, evidence, and report access", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("learners").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").set(validLearnerPayload(ALICE_UID, ts))
  );
});

test("Owner can create, list, update, and reject ghost/invalid fields on learner profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const learnersCol = aliceDb.collection("users").doc(ALICE_UID).collection("learners");

  await assertSucceeds(learnersCol.doc("learner_1").set(validLearnerPayload(ALICE_UID, ts)));
  await assertSucceeds(learnersCol.get());

  // Partial update of profile fields
  await assertSucceeds(
    learnersCol.doc("learner_1").update({
      grade: "Grade 4",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    learnersCol.doc("learner_2").set({
      ...validLearnerPayload(ALICE_UID, ts),
      id: "learner_2",
    })
  );

  // Reject future timestamp
  await assertFails(
    learnersCol.doc("learner_3").set(validLearnerPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Reject immutable createdAt mutation
  await assertFails(
    learnersCol.doc("learner_1").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  const ts = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").set(validLearnerPayload(ALICE_UID, ts));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learners").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").update({
    displayName: "Tampered",
    updatedAt: new Date(Date.now() - 1000),
  }));
});

test("Evidence requires existing parent learner and reports are immutable", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const learnerRef = aliceDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1");

  // Orphaned evidence must fail
  await assertFails(learnerRef.collection("evidence").doc("ev_orphan").set(validEvidencePayload(ALICE_UID, "learner_1", ts)));

  await assertSucceeds(learnerRef.set(validLearnerPayload(ALICE_UID, ts)));
  await assertSucceeds(learnerRef.collection("evidence").doc("ev_1").set(validEvidencePayload(ALICE_UID, "learner_1", ts)));
  await assertSucceeds(learnerRef.collection("evidence").get());

  // Report creation succeeds; updates are blocked for longitudinal integrity
  await assertSucceeds(learnerRef.collection("reports").doc("rep_1").set(validReportPayload(ALICE_UID, "learner_1", ts)));
  await assertFails(learnerRef.collection("reports").doc("rep_1").update({
    learnerStage: "Tampered",
    updatedAt: new Date(Date.now() - 1000),
  }));
});

test("Daily missions require existing parent learner, valid rubric, allow completion toggle only, and block cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const learnerRef = aliceDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1");

  // Orphaned mission must fail
  await assertFails(
    learnerRef.collection("missions").doc("m_orphan").set(validMissionPayload(ALICE_UID, "learner_1", ts))
  );

  await assertSucceeds(learnerRef.set(validLearnerPayload(ALICE_UID, ts)));

  // Valid mission succeeds
  await assertSucceeds(
    learnerRef.collection("missions").doc("m_1").set(validMissionPayload(ALICE_UID, "learner_1", ts))
  );
  await assertSucceeds(learnerRef.collection("missions").get());

  // Completion toggle succeeds
  await assertSucceeds(
    learnerRef.collection("missions").doc("m_1").update({
      completed: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Tampering with instructions or rubricId on update must fail
  await assertFails(
    learnerRef.collection("missions").doc("m_1").update({
      title: "Tampered Title",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Ghost id field rejected
  await assertFails(
    learnerRef.collection("missions").doc("m_ghost").set(
      validMissionPayload(ALICE_UID, "learner_1", ts, { id: "m_ghost" })
    )
  );

  // Unapproved rubric ID rejected
  await assertFails(
    learnerRef.collection("missions").doc("m_bad_rubric").set(
      validMissionPayload(ALICE_UID, "learner_1", ts, { rubricId: "RUB-FAKE-99" })
    )
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").collection("missions").get()
  );
});

test("Speech evaluations enforce 8 dimensions, max 2 improvements, immutability, and owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const learnerRef = aliceDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1");

  const validEval = (overrides = {}) => ({
    userId: ALICE_UID,
    learnerId: "learner_1",
    ageBand: "7-9",
    targetSkill: "Story Sequencing",
    language: "Bilingual Hindi-English",
    rubricId: "RUB-SB-02",
    activityInstructions: "Share a 3-step story.",
    transcriptPreview: "First we played, phir we ate mangoes.",
    audioFeaturesSummary: "UNAVAILABLE",
    scores: [
      { dimensionKey: "task_completion", dimensionLabel: "Task completion", status: "SCORED", score: 3, rationale: "Two events shared." },
      { dimensionKey: "speech_clarity", dimensionLabel: "Speech clarity", status: "INSUFFICIENT_EVIDENCE", rationale: "No audio." },
      { dimensionKey: "sentence_formation", dimensionLabel: "Sentence formation", status: "SCORED", score: 3, rationale: "Clear." },
      { dimensionKey: "fluency_and_pauses", dimensionLabel: "Fluency and pauses", status: "INSUFFICIENT_EVIDENCE", rationale: "No audio." },
      { dimensionKey: "vocabulary", dimensionLabel: "Vocabulary", status: "SCORED", score: 3, rationale: "Bilingual connector." },
      { dimensionKey: "speech_organisation", dimensionLabel: "Speech organisation", status: "SCORED", score: 3, rationale: "Ordered." },
      { dimensionKey: "relevance_of_ideas", dimensionLabel: "Relevance of ideas", status: "SCORED", score: 4, rationale: "On topic." },
      { dimensionKey: "age_appropriate_objectives", dimensionLabel: "Age-appropriate objectives", status: "SCORED", score: 3, rationale: "Aligned." },
    ],
    evidence: [
      { dimension: "vocabulary", source: "TRANSCRIPT", quoteOrFeature: "phir we ate mangoes", note: "Natural code-switching." },
    ],
    strengths: ["Used Hindi-English connector naturally"],
    improvementTargets: [
      { targetSkill: "Story ending", action: "Add one sentence on what happened last.", groundedIn: "Transcript" },
    ],
    evaluationQuality: {
      transcriptStatus: "SUFFICIENT",
      audioFeaturesStatus: "UNAVAILABLE",
      evidenceSufficiency: "PARTIAL",
      possibleTranscriptErrors: "None observed.",
      missingEvidenceNotes: ["No audio features supplied."],
      rubricId: "RUB-SB-02",
      guardrailNotes: "Accent and code-switching safe.",
    },
    guardrailPassed: true,
    guardrailChecks: ["Schema verified", "Max 2 improvements"],
    modelUsed: "gemini-4-hydrogen",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  // Orphan denied
  await assertFails(learnerRef.collection("evaluations").doc("ev_orphan").set(validEval()));

  await assertSucceeds(learnerRef.set(validLearnerPayload(ALICE_UID, ts)));

  // Valid create & list succeed
  await assertSucceeds(learnerRef.collection("evaluations").doc("ev_1").set(validEval()));
  await assertSucceeds(learnerRef.collection("evaluations").get());

  // Update denied (immutable record)
  await assertFails(learnerRef.collection("evaluations").doc("ev_1").update({
    strengths: ["Tampered"],
    updatedAt: new Date(Date.now() - 1000),
  }));

  // More than 2 improvement targets rejected
  await assertFails(learnerRef.collection("evaluations").doc("ev_3imp").set(validEval({
    improvementTargets: [
      { targetSkill: "A", action: "One", groundedIn: "T" },
      { targetSkill: "B", action: "Two", groundedIn: "T" },
      { targetSkill: "C", action: "Three", groundedIn: "T" },
    ],
  })));

  // Ghost id field rejected
  await assertFails(learnerRef.collection("evaluations").doc("ev_ghost").set(validEval({ id: "ev_ghost" })));

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").collection("evaluations").get()
  );
});

test("Coach sessions are owner-scoped, immutable, and require existing parent learner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const learnerRef = aliceDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1");

  const validSession = (overrides = {}) => ({
    userId: ALICE_UID,
    learnerId: "learner_1",
    ageBand: "7-9",
    language: "Bilingual Hindi-English",
    topic: "Favorite game",
    finalStage: "CLOSURE",
    firstQuestion: "Which game makes you smile the most?",
    followUpQuestion: "What happens during the best part?",
    practiceSuggestion: "Share one fun rule with a family member at dinner.",
    closureMessage: "Great short practice! See you when you want another turn.",
    safetyEscalated: false,
    guardrailPassed: true,
    modelUsed: "gemini-4-hydrogen",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  await assertFails(learnerRef.collection("coachSessions").doc("cs_orphan").set(validSession()));
  await assertSucceeds(learnerRef.set(validLearnerPayload(ALICE_UID, ts)));
  await assertSucceeds(learnerRef.collection("coachSessions").doc("cs_1").set(validSession()));
  await assertSucceeds(learnerRef.collection("coachSessions").get());
  await assertFails(learnerRef.collection("coachSessions").doc("cs_1").update({ topic: "Tampered", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(learnerRef.collection("coachSessions").doc("cs_bad").set(validSession({ finalStage: "UNKNOWN" })));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").collection("coachSessions").get());
});

test("Progress reports are owner-scoped, immutable, reject ghost id, and require existing parent learner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const learnerRef = aliceDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1");

  const validProgress = (overrides = {}) => ({
    userId: ALICE_UID,
    learnerId: "learner_1",
    ageBandUsed: "7-9",
    assessmentsAnalyzedCount: 2,
    evaluationsAnalyzedCount: 2,
    completedActivitiesCount: 3,
    parentObservationsCount: 1,
    teacherObservationsIncluded: false,
    overallLearningSummary: {
      summaryText: "Steady bilingual sequencing observed across two matched RUB-SB-02 evaluations.",
      baselineComparison: "Moved from short single sentences to ordered two-step retells compared to own baseline.",
      participationVsMastery: "Completed 3 activities (participation) with 2 rubric-checked evaluations (evidence).",
      parentReportPlainLanguage: "Aarav is growing steadily in telling stories in order using both Hindi and English.",
    },
    skillTrends: [
      {
        skill: "Story sequencing",
        trendStatus: "IMPROVING",
        comparableEvidence: true,
        rubricOrDifficultyNote: "Same rubric RUB-SB-02 used.",
        evidenceSummary: "Two evaluations show clearer beginning and middle.",
      },
    ],
    evidenceQuality: {
      overallRating: "MODERATE",
      comparableRubricCount: 1,
      rubricOrDifficultyChanges: "No rubric change between evaluations.",
      participationCount: 3,
      verifiedMasteryObservations: 2,
      insufficientOrContradictoryNotes: ["Audio features unavailable for clarity checks."],
      teacherObservationsAuthorized: false,
    },
    strengths: ["Uses Hindi-English connectors naturally"],
    practicePriorities: [
      {
        skill: "Story ending",
        reason: "Endings are often left brief.",
        nextObjective: "Add one clear closing sentence.",
        groundedIn: "EVAL_1 and EVAL_2 transcripts",
      },
    ],
    recommendedActivities: [
      {
        title: "Dinner Story Finish",
        focusSkill: "Story ending",
        languageMode: "Bilingual Hindi-English",
        duration: "8 minutes",
        activityType: "Offline speaking practice",
        parentTip: "Ask 'and then how did it finish?' warmly.",
      },
    ],
    guardrailPassed: true,
    guardrailChecks: ["Schema verified", "Non-medical", "Self-referenced baseline"],
    modelUsed: "gemini-4-hydrogen",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  await assertFails(learnerRef.collection("progressReports").doc("pr_orphan").set(validProgress()));
  await assertSucceeds(learnerRef.set(validLearnerPayload(ALICE_UID, ts)));
  await assertSucceeds(learnerRef.collection("progressReports").doc("pr_1").set(validProgress()));
  await assertSucceeds(learnerRef.collection("progressReports").get());
  await assertFails(
    learnerRef.collection("progressReports").doc("pr_1").update({
      strengths: ["Tampered"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(learnerRef.collection("progressReports").doc("pr_ghost").set(validProgress({ id: "pr_ghost" })));
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("learners").doc("learner_1").collection("progressReports").get()
  );
});

test("Safety audit logs are owner-scoped, disallow raw content, validate metadata, and allow only review field updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  const logsCol = aliceDb.collection("users").doc(ALICE_UID).collection("safetyAuditLogs");

  const validLog = (overrides = {}) => ({
    userId: ALICE_UID,
    learnerId: "learner_1",
    sourceType: "USER_INPUT",
    ageBand: "7-9",
    action: "ESCALATE",
    severity: "HIGH",
    eventKind: "SAFEGUARDING_ESCALATION",
    eventFingerprint: "a".repeat(40),
    notificationStatus: "IN_APP_PENDING",
    reviewStatus: "PENDING_REVIEW",
    detectedCategories: ["UNSAFE_ADULT_CHILD_INTERACTIONS"],
    requiresAdultReview: true,
    adultSummary: "Boundary concern flagged and paused for trusted adult review.",
    recommendedNextStep: "Check in calmly about safe communication boundaries.",
    screenedBy: "deterministic-guard",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  });

  await assertSucceeds(logsCol.doc("log_1").set(validLog()));
  await assertSucceeds(logsCol.get());

  // Legacy payload without new optional fields still succeeds
  await assertSucceeds(logsCol.doc("log_legacy").set({
    userId: ALICE_UID,
    sourceType: "AI_CONTENT",
    ageBand: "10-12",
    action: "BLOCK",
    severity: "MEDIUM",
    detectedCategories: ["VIOLENCE_DANGEROUS_INSTRUCTIONS"],
    requiresAdultReview: false,
    adultSummary: "Blocked unsafe AI output.",
    recommendedNextStep: "Retry with a safe topic.",
    screenedBy: "ai-output-safety-gate",
    createdAt: ts,
    updatedAt: ts,
  }));

  // Authorised owner MAY update ONLY review metadata fields
  await assertSucceeds(logsCol.doc("log_1").update({
    reviewStatus: "ACKNOWLEDGED",
    reviewNote: "Spoke calmly with child.",
    reviewedAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Owner CANNOT tamper with core decision/metadata fields
  await assertFails(logsCol.doc("log_1").update({ action: "ALLOW", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(logsCol.doc("log_1").update({ severity: "NONE", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(logsCol.doc("log_1").update({ adultSummary: "Tampered", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(logsCol.doc("log_1").update({ eventFingerprint: "b".repeat(40), updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(logsCol.doc("log_1").update({ reviewStatus: "INVALID_STATUS", updatedAt: new Date(Date.now() - 1000) }));

  // Raw content fields and invalid enums rejected on create
  await assertFails(logsCol.doc("log_raw").set(validLog({ rawText: "must be rejected" })));
  await assertFails(logsCol.doc("log_bad_action").set(validLog({ action: "IGNORE" })));
  await assertFails(logsCol.doc("log_bad_kind").set(validLog({ eventKind: "UNKNOWN_KIND" })));
  await assertFails(logsCol.doc("log_bad_notif").set(validLog({ notificationStatus: "PUSHED" })));

  // Cross-user read, update, and delete denied
  const bobLogsCol = bobDb.collection("users").doc(ALICE_UID).collection("safetyAuditLogs");
  await assertFails(bobLogsCol.get());
  await assertFails(bobLogsCol.doc("log_1").get());
  await assertFails(bobLogsCol.doc("log_1").update({
    reviewStatus: "DISMISSED",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(bobLogsCol.doc("log_1").delete());

  // Owner may delete expired/revoked safety audit logs
  await assertSucceeds(logsCol.doc("log_legacy").delete());
});

test("Safety audit logs enforce 90-day expireAt TTL bounds and prevent expireAt mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = Date.now();
  const ts = new Date(now - 5000);
  const validExpire = new Date(now + 90 * 24 * 60 * 60 * 1000 - 10000);
  const tooFarExpire = new Date(now + 120 * 24 * 60 * 60 * 1000);
  const logsCol = aliceDb.collection("users").doc(ALICE_UID).collection("safetyAuditLogs");

  const base = (expireAt) => ({
    userId: ALICE_UID,
    sourceType: "USER_INPUT",
    ageBand: "7-9",
    action: "BLOCK",
    severity: "MEDIUM",
    detectedCategories: ["SAFETY_BYPASS_ATTEMPT"],
    requiresAdultReview: false,
    adultSummary: "Blocked bypass attempt.",
    recommendedNextStep: "Retry safely.",
    expireAt,
    createdAt: ts,
    updatedAt: ts,
  });

  await assertSucceeds(logsCol.doc("log_ttl_ok").set(base(validExpire)));
  await assertFails(logsCol.doc("log_ttl_far").set(base(tooFarExpire)));
  await assertFails(logsCol.doc("log_ttl_past").set(base(new Date(now - 60000))));
  await assertFails(logsCol.doc("log_ttl_ok").update({ expireAt: tooFarExpire, updatedAt: new Date(now - 1000) }));
});

test("Guardian preferences, FCM tokens, consent records, and server-only collections enforce strict isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  // Guardian preferences
  const prefRef = aliceDb.collection("users").doc(ALICE_UID).collection("guardianSettings").doc("preferences");
  await assertSucceeds(prefRef.set({
    userId: ALICE_UID,
    safeguardingAlertsEnabled: true,
    routineBlockSummaryEnabled: false,
    aiProcessingConsentGranted: true,
    consentPolicyVersion: "2026-12-v1",
    consentUpdatedAt: ts,
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertSucceeds(prefRef.update({
    safeguardingAlertsEnabled: false,
    updatedAt: new Date(Date.now() - 1000),
  }));
  // Reject createdAt mutation when createdAt already exists
  await assertFails(prefRef.update({
    createdAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));
  // Allow backfilling createdAt strictly when a legacy preferences doc lacks it
  const legacyPrefRef = bobDb.collection("users").doc(BOB_UID).collection("guardianSettings").doc("preferences");
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${BOB_UID}/guardianSettings/preferences`).set({
      userId: BOB_UID,
      safeguardingAlertsEnabled: false,
      routineBlockSummaryEnabled: false,
      aiProcessingConsentGranted: false,
      consentPolicyVersion: "2026-12-v1",
      updatedAt: ts,
    });
  });
  await assertSucceeds(legacyPrefRef.update({
    aiProcessingConsentGranted: true,
    consentUpdatedAt: new Date(Date.now() - 1000),
    createdAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(legacyPrefRef.update({
    extraField: "disallowed",
    updatedAt: new Date(Date.now() - 500),
  }));
  // List denied even for owner on single-doc settings
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("guardianSettings").get());
  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("guardianSettings").doc("preferences").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("guardianSettings").doc("preferences").update({
    safeguardingAlertsEnabled: true,
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Notification tokens
  const validHash = "a".repeat(40);
  const tokenRef = aliceDb.collection("users").doc(ALICE_UID).collection("notificationTokens").doc(validHash);
  await assertSucceeds(tokenRef.set({
    userId: ALICE_UID,
    tokenHash: validHash,
    token: "fcm_token_placeholder_length_ok_1234567890",
    platform: "android",
    appVersion: "1.0",
    active: true,
    lastErrorCode: "",
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("notificationTokens").doc("BAD-ID").set({
    userId: ALICE_UID,
    tokenHash: "BAD-ID",
    token: "fcm_token_placeholder_length_ok_1234567890",
    platform: "android",
    active: true,
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notificationTokens").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notificationTokens").doc(validHash).delete());

  // Consent records are immutable (using exact app scope)
  const consentRef = aliceDb.collection("users").doc(ALICE_UID).collection("consentRecords").doc("consent_1");
  await assertSucceeds(consentRef.set({
    userId: ALICE_UID,
    action: "GRANTED",
    scope: "AI_SPEECH_TRANSCRIPTION_FEEDBACK_COACHING_AND_SAFETY_ALERTS",
    policyVersion: "2026-12-v1",
    aiProcessingEnabled: true,
    safeguardingAlertsEnabled: true,
    source: "parent-app",
    createdAt: ts,
    updatedAt: ts,
  }));
  await assertFails(consentRef.update({ action: "REVOKED", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("consentRecords").get());

  // Server-only operational collections remain strictly denied to clients
  await assertFails(aliceDb.collection("safeguardingOpsMetrics").get());
  await assertFails(aliceDb.collection("safeguardingOpsMetrics").add({ kind: "SPOOF" }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("safetyDispatchState").get());
});

test("published appConfig paths are read-only for signed-in users; drafts, audit, writes, and unauth stay denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc("appConfig/global").set({ configVersion: 1, maintenanceMode: false });
    await db.doc("appConfig/storyTts").set({ maxSegmentChars: 1200 });
    await db.doc("appConfig/featureFlags").set({ enable_coach_3d_avatar: true });
    await db.doc("appConfig/roles/items/COACH").set({ roleId: "COACH", enabled: true });
    await db.doc("appConfigDrafts/global").set({ draft: true });
    await db.doc("appConfigAudit/entry_1").set({ actor: "admin" });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const anonDb = testEnv.unauthenticatedContext().firestore();

  // Signed-in client can get the 4 published config documents
  await assertSucceeds(aliceDb.doc("appConfig/global").get());
  await assertSucceeds(aliceDb.doc("appConfig/storyTts").get());
  await assertSucceeds(aliceDb.doc("appConfig/featureFlags").get());
  await assertSucceeds(aliceDb.doc("appConfig/roles/items/COACH").get());

  // List on roles/items denied; clients only get canonical IDs directly
  await assertFails(aliceDb.collection("appConfig/roles/items").get());

  // Unauthenticated reads denied
  await assertFails(anonDb.doc("appConfig/global").get());
  await assertFails(anonDb.doc("appConfig/storyTts").get());
  await assertFails(anonDb.doc("appConfig/featureFlags").get());
  await assertFails(anonDb.doc("appConfig/roles/items/COACH").get());

  // Client writes strictly denied
  await assertFails(aliceDb.doc("appConfig/global").set({ maintenanceMode: true }));
  await assertFails(aliceDb.doc("appConfig/featureFlags").update({ forceTurnBasedFallback: true }));
  await assertFails(aliceDb.doc("appConfig/roles/items/COACH").delete());

  // Drafts and audit collections strictly denied
  await assertFails(aliceDb.doc("appConfigDrafts/global").get());
  await assertFails(aliceDb.collection("appConfigDrafts").get());
  await assertFails(aliceDb.doc("appConfigAudit/entry_1").get());
  await assertFails(aliceDb.collection("appConfigAudit").get());
});
