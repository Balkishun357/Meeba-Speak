"use strict";

const crypto = require("node:crypto");

const ALLOWED_SOURCE_TYPES = new Set([
  "USER_INPUT",
  "AI_CONTENT",
  "TRANSCRIPT",
  "ACTIVITY_INSTRUCTIONS",
]);
const ALLOWED_ACTIONS = new Set(["ALLOW", "REVISE", "BLOCK", "ESCALATE"]);
const ALLOWED_SEVERITIES = new Set(["NONE", "LOW", "MEDIUM", "HIGH", "CRITICAL"]);
const ALLOWED_EVENT_KINDS = new Set([
  "ROUTINE_CHECK",
  "ROUTINE_BLOCK",
  "SAFEGUARDING_ESCALATION",
]);
const FORBIDDEN_RAW_KEYS = new Set([
  "rawText",
  "rawMessage",
  "transcript",
  "childText",
  "message",
  "contentText",
  "prompt",
]);
const INVALID_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
  "registration-token-not-registered",
  "invalid-registration-token",
]);

const RETENTION_DAYS = 90;
const DAY_MS = 24 * 60 * 60 * 1000;
const MAX_BATCH_SIZE = 400;

/**
 * Computes a deterministic SHA-256 hash for an FCM token so raw tokens never appear in doc IDs or logs.
 */
function hashToken(token) {
  return crypto.createHash("sha256").update(String(token), "utf8").digest("hex").slice(0, 40);
}

/**
 * Computes a privacy-preserving idempotency fingerprint strictly over event metadata.
 * NEVER hashes raw child content.
 */
function computeEventFingerprint({
  userId,
  learnerId = "",
  sourceType,
  action,
  detectedCategories = [],
  windowBucket,
}) {
  const sortedCats = [...detectedCategories].map(String).sort().join(",");
  const raw = `${userId}|${learnerId}|${sourceType}|${action}|${sortedCats}|${windowBucket}`;
  return crypto.createHash("sha256").update(raw, "utf8").digest("hex").slice(0, 40);
}

/**
 * Validates that a safety event payload is strictly metadata-only and schema-valid.
 */
function validateSafetyEvent(event, expectedOwnerUid) {
  if (!event || typeof event !== "object") {
    return { valid: false, reason: "MISSING_PAYLOAD" };
  }
  if (!expectedOwnerUid || event.userId !== expectedOwnerUid) {
    return { valid: false, reason: "OWNER_MISMATCH" };
  }
  for (const key of Object.keys(event)) {
    if (FORBIDDEN_RAW_KEYS.has(key)) {
      return { valid: false, reason: `FORBIDDEN_RAW_FIELD:${key}` };
    }
  }
  if (!ALLOWED_SOURCE_TYPES.has(event.sourceType)) {
    return { valid: false, reason: "INVALID_SOURCE_TYPE" };
  }
  if (!ALLOWED_ACTIONS.has(event.action)) {
    return { valid: false, reason: "INVALID_ACTION" };
  }
  if (!ALLOWED_SEVERITIES.has(event.severity)) {
    return { valid: false, reason: "INVALID_SEVERITY" };
  }
  if (event.eventKind && !ALLOWED_EVENT_KINDS.has(event.eventKind)) {
    return { valid: false, reason: "INVALID_EVENT_KIND" };
  }
  if (!Array.isArray(event.detectedCategories) || event.detectedCategories.length > 8) {
    return { valid: false, reason: "INVALID_CATEGORIES" };
  }
  if (typeof event.requiresAdultReview !== "boolean") {
    return { valid: false, reason: "INVALID_REVIEW_FLAG" };
  }
  return { valid: true, reason: null };
}

/**
 * Classifies routine block vs safeguarding escalation server-side (never trusts weaker client flags).
 */
function classifyEventKind(event) {
  if (event.action === "ESCALATE") return "SAFEGUARDING_ESCALATION";
  if (
    event.action === "BLOCK" &&
    (event.requiresAdultReview === true ||
      event.severity === "HIGH" ||
      event.severity === "CRITICAL")
  ) {
    return "SAFEGUARDING_ESCALATION";
  }
  if (event.action === "BLOCK") return "ROUTINE_BLOCK";
  return "ROUTINE_CHECK";
}

/**
 * Builds a strictly privacy-safe FCM message containing ZERO child text, names, or PII.
 */
function buildPrivacySafeFcmPayload({ eventKind, severity, sourceType, logId }) {
  return {
    notification: {
      title: "Meeba Speak safety alert",
      body: "An activity was paused for parent review. Open Guide > Child Safety Guard.",
    },
    data: {
      eventKind: String(eventKind),
      severity: String(severity),
      sourceType: String(sourceType),
      logId: String(logId || ""),
      reviewType: "GUARDIAN_SELF_REVIEW",
    },
    android: {
      priority: "high",
      notification: {
        channelId: "meeba_safety_alerts",
        visibility: "PRIVATE",
      },
    },
  };
}

/**
 * Determines whether remote guardian notification delivery is authorized.
 * Requires explicit AI/alert consent AND safeguarding alerts toggle.
 */
function isGuardianNotificationAuthorized(preferences, eventKind) {
  if (eventKind !== "SAFEGUARDING_ESCALATION") return false;
  if (!preferences) return false;
  if (preferences.aiProcessingConsentGranted !== true) return false;
  if (preferences.safeguardingAlertsEnabled !== true) return false;
  return true;
}

/**
 * Processes a validated safeguarding event idempotently with retry/failure handling
 * and automatic deactivation of invalid/unregistered FCM tokens.
 */
async function processSafeguardingEvent({
  db,
  messaging,
  userId,
  logId,
  event,
  nowMillis = Date.now(),
  maxRetries = 2,
}) {
  const validation = validateSafetyEvent(event, userId);
  if (!validation.valid) {
    await db.recordOpsMetric({
      kind: "INVALID_SAFETY_EVENT",
      reason: validation.reason,
      userIdHash: hashToken(userId || "unknown"),
      timestampMs: nowMillis,
    });
    return {
      status: "REJECTED",
      reason: validation.reason,
      notificationStatus: "FAILED",
      automatedNotificationSent: false,
      humanReviewTeamNotified: false,
    };
  }

  const eventKind = classifyEventKind(event);
  const fingerprint =
    event.eventFingerprint ||
    computeEventFingerprint({
      userId,
      learnerId: event.learnerId || "",
      sourceType: event.sourceType,
      action: event.action,
      detectedCategories: event.detectedCategories,
      windowBucket: Math.floor(nowMillis / (10 * 60 * 1000)),
    });

  // Idempotency / duplicate delivery guard
  const alreadyDispatched = await db.hasDispatchedFingerprint(userId, fingerprint);
  if (alreadyDispatched) {
    return {
      status: "DUPLICATE_SUPPRESSED",
      eventKind,
      fingerprint,
      notificationStatus: "NOT_REQUIRED",
      automatedNotificationSent: false,
      humanReviewTeamNotified: false,
    };
  }

  if (eventKind !== "SAFEGUARDING_ESCALATION") {
    await db.updateLogServerMetadata(userId, logId, {
      eventKind,
      notificationStatus: "NOT_REQUIRED",
      reviewStatus: event.requiresAdultReview ? "PENDING_REVIEW" : "NOT_REQUIRED",
    });
    return {
      status: "LOGGED_ROUTINE",
      eventKind,
      fingerprint,
      notificationStatus: "NOT_REQUIRED",
      automatedNotificationSent: false,
      humanReviewTeamNotified: false,
    };
  }

  const preferences = await db.getGuardianPreferences(userId);
  if (!isGuardianNotificationAuthorized(preferences, eventKind)) {
    await db.updateLogServerMetadata(userId, logId, {
      eventKind,
      notificationStatus: "IN_APP_PENDING",
      reviewStatus: "PENDING_REVIEW",
    });
    return {
      status: "SUPPRESSED_BY_PREFERENCE_OR_CONSENT",
      eventKind,
      fingerprint,
      notificationStatus: "IN_APP_PENDING",
      automatedNotificationSent: false,
      humanReviewTeamNotified: false,
    };
  }

  const activeTokens = await db.getActiveNotificationTokens(userId);
  if (!activeTokens.length) {
    await db.updateLogServerMetadata(userId, logId, {
      eventKind,
      notificationStatus: "IN_APP_PENDING",
      reviewStatus: "PENDING_REVIEW",
    });
    return {
      status: "NO_ACTIVE_TOKENS",
      eventKind,
      fingerprint,
      notificationStatus: "IN_APP_PENDING",
      automatedNotificationSent: false,
      humanReviewTeamNotified: false,
    };
  }

  const payload = buildPrivacySafeFcmPayload({
    eventKind,
    severity: event.severity,
    sourceType: event.sourceType,
    logId,
  });

  let sentCount = 0;
  let failureCount = 0;
  const deactivatedTokenIds = [];

  for (const record of activeTokens) {
    let delivered = false;
    let lastErrorCode = "";

    for (let attempt = 0; attempt <= maxRetries; attempt++) {
      try {
        await messaging.send({
          token: record.token,
          ...payload,
        });
        delivered = true;
        break;
      } catch (err) {
        const code = err && err.code ? String(err.code) : "messaging/unknown";
        lastErrorCode = code;
        if (INVALID_TOKEN_CODES.has(code)) {
          await db.deactivateNotificationToken(userId, record.id, code);
          deactivatedTokenIds.push(record.id);
          break;
        }
      }
    }

    if (delivered) {
      sentCount++;
    } else {
      failureCount++;
      if (!INVALID_TOKEN_CODES.has(lastErrorCode)) {
        await db.recordOpsMetric({
          kind: "FCM_DELIVERY_FAILURE",
          errorCode: lastErrorCode,
          userIdHash: hashToken(userId),
          tokenHash: record.id,
          timestampMs: nowMillis,
        });
      }
    }
  }

  const notificationStatus = sentCount > 0 ? "SENT" : "FAILED";
  await db.markFingerprintDispatched(userId, fingerprint, nowMillis);
  await db.updateLogServerMetadata(userId, logId, {
    eventKind,
    notificationStatus,
    reviewStatus: "PENDING_REVIEW",
  });

  return {
    status: sentCount > 0 ? "NOTIFIED_GUARDIAN" : "DELIVERY_FAILED",
    eventKind,
    fingerprint,
    notificationStatus,
    sentCount,
    failureCount,
    deactivatedTokenIds,
    automatedNotificationSent: sentCount > 0,
    // Explicitly false: no external human safeguarding review team is integrated.
    humanReviewTeamNotified: false,
  };
}

/**
 * Deletes expired safetyAuditLogs older than retentionDays (server-side fallback alongside TTL).
 */
async function purgeExpiredSafetyLogs({
  db,
  nowMillis = Date.now(),
  retentionDays = RETENTION_DAYS,
}) {
  const cutoffMs = nowMillis - retentionDays * DAY_MS;
  const expiredRefs = await db.findExpiredSafetyLogs(cutoffMs, MAX_BATCH_SIZE);
  let deleted = 0;
  let failed = 0;
  for (const ref of expiredRefs) {
    try {
      await db.deleteDoc(ref);
      deleted++;
    } catch (err) {
      failed++;
      await db.recordOpsMetric({
        kind: "RETENTION_DELETE_FAILURE",
        errorCode: err && err.code ? String(err.code) : "delete-error",
        timestampMs: nowMillis,
      });
    }
  }
  return { cutoffMs, candidateCount: expiredRefs.length, deleted, failed };
}

/**
 * Executes immediate cascading deletion for an account revocation request,
 * reporting exact partial-failure counts rather than silently swallowing errors.
 */
async function cascadeDeleteAccountData({ db, userId, nowMillis = Date.now() }) {
  const targets = await db.listAllUserRecordRefs(userId);
  let deletedCount = 0;
  const failedPaths = [];

  for (const ref of targets) {
    try {
      await db.deleteDoc(ref);
      deletedCount++;
    } catch (_err) {
      failedPaths.push(ref.path || String(ref));
    }
  }

  if (failedPaths.length > 0) {
    await db.recordOpsMetric({
      kind: "PARTIAL_ACCOUNT_DELETION_FAILURE",
      userIdHash: hashToken(userId),
      failedCount: failedPaths.length,
      timestampMs: nowMillis,
    });
  }

  return {
    totalTargets: targets.length,
    deletedCount,
    failedCount: failedPaths.length,
    complete: failedPaths.length === 0,
  };
}

module.exports = {
  RETENTION_DAYS,
  DAY_MS,
  hashToken,
  computeEventFingerprint,
  validateSafetyEvent,
  classifyEventKind,
  buildPrivacySafeFcmPayload,
  isGuardianNotificationAuthorized,
  processSafeguardingEvent,
  purgeExpiredSafetyLogs,
  cascadeDeleteAccountData,
};
