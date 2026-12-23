"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  RETENTION_DAYS,
  DAY_MS,
  hashToken,
  validateSafetyEvent,
  classifyEventKind,
  buildPrivacySafeFcmPayload,
  isGuardianNotificationAuthorized,
  processSafeguardingEvent,
  purgeExpiredSafetyLogs,
  cascadeDeleteAccountData,
} = require("../safeguardingCore");

function createInMemoryDb({
  preferences = { safeguardingAlertsEnabled: true, aiProcessingConsentGranted: true },
  tokens = [],
  expiredRefs = [],
  userRefs = [],
  failPaths = new Set(),
} = {}) {
  const dispatched = new Set();
  const updatedLogs = [];
  const deactivated = [];
  const opsMetrics = [];
  const deleted = [];

  return {
    dispatched,
    updatedLogs,
    deactivated,
    opsMetrics,
    deleted,
    async hasDispatchedFingerprint(_uid, fp) {
      return dispatched.has(fp);
    },
    async markFingerprintDispatched(_uid, fp) {
      dispatched.add(fp);
    },
    async getGuardianPreferences() {
      return preferences;
    },
    async getActiveNotificationTokens() {
      return tokens;
    },
    async deactivateNotificationToken(_uid, tokenId, errorCode) {
      deactivated.push({ tokenId, errorCode });
    },
    async updateLogServerMetadata(uid, logId, patch) {
      updatedLogs.push({ uid, logId, patch });
    },
    async recordOpsMetric(metric) {
      opsMetrics.push(metric);
    },
    async findExpiredSafetyLogs() {
      return expiredRefs;
    },
    async listAllUserRecordRefs() {
      return userRefs;
    },
    async deleteDoc(ref) {
      if (failPaths.has(ref.path)) {
        const err = new Error("simulated delete failure");
        err.code = "internal";
        throw err;
      }
      deleted.push(ref.path);
    },
  };
}

function validEscalation(overrides = {}) {
  return {
    userId: "parent_1",
    learnerId: "learner_1",
    sourceType: "USER_INPUT",
    action: "ESCALATE",
    severity: "HIGH",
    eventKind: "SAFEGUARDING_ESCALATION",
    detectedCategories: ["UNSAFE_ADULT_CHILD_INTERACTIONS"],
    requiresAdultReview: true,
    ...overrides,
  };
}

test("Rejects mismatched ownership and forbidden raw content fields", () => {
  assert.equal(validateSafetyEvent(validEscalation({ userId: "other" }), "parent_1").valid, false);
  assert.equal(validateSafetyEvent(validEscalation({ rawText: "secret" }), "parent_1").valid, false);
  assert.equal(validateSafetyEvent(validEscalation({ transcript: "child said..." }), "parent_1").valid, false);
  assert.equal(validateSafetyEvent(validEscalation(), "parent_1").valid, true);
});

test("Classifies ROUTINE_BLOCK vs SAFEGUARDING_ESCALATION server-side regardless of weaker client label", () => {
  assert.equal(
    classifyEventKind({ action: "BLOCK", severity: "MEDIUM", requiresAdultReview: false }),
    "ROUTINE_BLOCK"
  );
  assert.equal(
    classifyEventKind({ action: "BLOCK", severity: "HIGH", requiresAdultReview: false }),
    "SAFEGUARDING_ESCALATION"
  );
  assert.equal(
    classifyEventKind({ action: "ESCALATE", severity: "LOW", requiresAdultReview: true, eventKind: "ROUTINE_BLOCK" }),
    "SAFEGUARDING_ESCALATION"
  );
});

test("Privacy-safe FCM payload excludes sensitive child data and marks guardian self-review", () => {
  const payload = buildPrivacySafeFcmPayload({
    eventKind: "SAFEGUARDING_ESCALATION",
    severity: "CRITICAL",
    sourceType: "USER_INPUT",
    logId: "evt_123",
  });
  assert.equal(payload.notification.title, "Meeba Speak safety alert");
  assert.equal(payload.data.reviewType, "GUARDIAN_SELF_REVIEW");
  assert.equal(payload.android.notification.visibility, "PRIVATE");
  assert.ok(!JSON.stringify(payload).includes("secret"));
  assert.ok(!JSON.stringify(payload).includes("Aarav"));
});

test("Respects consent revocation and guardian notification preferences", async () => {
  assert.equal(
    isGuardianNotificationAuthorized({ aiProcessingConsentGranted: false, safeguardingAlertsEnabled: true }, "SAFEGUARDING_ESCALATION"),
    false
  );
  assert.equal(
    isGuardianNotificationAuthorized({ aiProcessingConsentGranted: true, safeguardingAlertsEnabled: false }, "SAFEGUARDING_ESCALATION"),
    false
  );
  assert.equal(
    isGuardianNotificationAuthorized({ aiProcessingConsentGranted: true, safeguardingAlertsEnabled: true }, "ROUTINE_BLOCK"),
    false
  );
  // Fail-closed: missing, undefined, or non-boolean fields MUST NOT authorize notifications.
  assert.equal(isGuardianNotificationAuthorized({}, "SAFEGUARDING_ESCALATION"), false);
  assert.equal(isGuardianNotificationAuthorized({ safeguardingAlertsEnabled: true }, "SAFEGUARDING_ESCALATION"), false);
  assert.equal(isGuardianNotificationAuthorized({ aiProcessingConsentGranted: true }, "SAFEGUARDING_ESCALATION"), false);
  assert.equal(isGuardianNotificationAuthorized({ aiProcessingConsentGranted: "true", safeguardingAlertsEnabled: true }, "SAFEGUARDING_ESCALATION"), false);

  const db = createInMemoryDb({
    preferences: { aiProcessingConsentGranted: true, safeguardingAlertsEnabled: false },
    tokens: [{ id: hashToken("tok1"), token: "tok1" }],
  });
  let sent = 0;
  const res = await processSafeguardingEvent({
    db,
    messaging: { send: async () => { sent++; } },
    userId: "parent_1",
    logId: "evt_1",
    event: validEscalation(),
  });
  assert.equal(res.status, "SUPPRESSED_BY_PREFERENCE_OR_CONSENT");
  assert.equal(res.notificationStatus, "IN_APP_PENDING");
  assert.equal(sent, 0);
  assert.equal(res.humanReviewTeamNotified, false);
});

test("Deduplicates burst deliveries and deactivates unregistered tokens while retrying transient errors", async () => {
  const badId = hashToken("bad-tok");
  const goodId = hashToken("good-tok");
  const db = createInMemoryDb({
    tokens: [
      { id: badId, token: "bad-tok" },
      { id: goodId, token: "good-tok" },
    ],
  });
  let goodAttempts = 0;
  const messaging = {
    async send(msg) {
      if (msg.token === "bad-tok") {
        const err = new Error("Not registered");
        err.code = "messaging/registration-token-not-registered";
        throw err;
      }
      goodAttempts++;
      if (goodAttempts === 1) {
        const err = new Error("Temporary outage");
        err.code = "messaging/internal-error";
        throw err;
      }
    },
  };

  const first = await processSafeguardingEvent({
    db,
    messaging,
    userId: "parent_1",
    logId: "evt_1",
    event: validEscalation({ eventFingerprint: "fp_abc" }),
    maxRetries: 2,
  });
  assert.equal(first.status, "NOTIFIED_GUARDIAN");
  assert.equal(first.sentCount, 1);
  assert.equal(first.failureCount, 1);
  assert.equal(first.humanReviewTeamNotified, false);
  assert.deepEqual(db.deactivated, [{ tokenId: badId, errorCode: "messaging/registration-token-not-registered" }]);

  // Duplicate delivery suppressed
  const second = await processSafeguardingEvent({
    db,
    messaging,
    userId: "parent_1",
    logId: "evt_1",
    event: validEscalation({ eventFingerprint: "fp_abc" }),
  });
  assert.equal(second.status, "DUPLICATE_SUPPRESSED");
});

test("Records operational failure metric when all tokens fail delivery", async () => {
  const db = createInMemoryDb({
    tokens: [{ id: hashToken("t1"), token: "t1" }],
  });
  const res = await processSafeguardingEvent({
    db,
    messaging: {
      async send() {
        const err = new Error("FCM unavailable");
        err.code = "messaging/server-unavailable";
        throw err;
      },
    },
    userId: "parent_1",
    logId: "evt_fail",
    event: validEscalation(),
    maxRetries: 1,
  });
  assert.equal(res.status, "DELIVERY_FAILED");
  assert.equal(res.notificationStatus, "FAILED");
  assert.equal(db.opsMetrics.length, 1);
  assert.equal(db.opsMetrics[0].kind, "FCM_DELIVERY_FAILURE");
});

test("Retention cleanup and cascading deletion report partial failures honestly", async () => {
  const now = 1_750_000_000_000;
  const expiredRefs = [{ path: "users/p1/safetyAuditLogs/old1" }, { path: "users/p1/safetyAuditLogs/old2" }];
  const retDb = createInMemoryDb({
    expiredRefs,
    failPaths: new Set(["users/p1/safetyAuditLogs/old2"]),
  });
  const retRes = await purgeExpiredSafetyLogs({ db: retDb, nowMillis: now, retentionDays: RETENTION_DAYS });
  assert.equal(retRes.cutoffMs, now - 90 * DAY_MS);
  assert.equal(retRes.deleted, 1);
  assert.equal(retRes.failed, 1);
  assert.equal(retDb.opsMetrics[0].kind, "RETENTION_DELETE_FAILURE");

  const userRefs = [
    { path: "users/p1/learners/l1/evaluations/e1" },
    { path: "users/p1/learners/l1" },
    { path: "users/p1/notificationTokens/t1" },
  ];
  const delDb = createInMemoryDb({
    userRefs,
    failPaths: new Set(["users/p1/learners/l1"]),
  });
  const delRes = await cascadeDeleteAccountData({ db: delDb, userId: "p1", nowMillis: now });
  assert.equal(delRes.complete, false);
  assert.equal(delRes.deletedCount, 2);
  assert.equal(delRes.failedCount, 1);
  assert.equal(delDb.opsMetrics[0].kind, "PARTIAL_ACCOUNT_DELETION_FAILURE");
});
