"use strict";

const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const admin = require("firebase-admin");
const {
  RETENTION_DAYS,
  DAY_MS,
  processSafeguardingEvent,
  purgeExpiredSafetyLogs,
  cascadeDeleteAccountData,
} = require("./safeguardingCore");
const {
  MAX_REQUESTS_PER_MINUTE,
  MAX_CHARS_PER_DAY,
  handleStoryTtsRequest,
} = require("./storyTtsProxy");

const GEMINI_API_KEY = defineSecret("GEMINI_API_KEY");
const SARVAM_API_KEY = defineSecret("SARVAM_API_KEY");
const ELEVENLABS_API_KEY = defineSecret("ELEVENLABS_API_KEY");

admin.initializeApp();

const DATABASE_ID =
  process.env.MEEBA_FIRESTORE_DATABASE_ID ||
  "ai-studio-android-meebaspe-a5993592-9f9d-434f-b048-621aa73c7609";

function getDb() {
  const { getFirestore } = require("firebase-admin/firestore");
  return getFirestore(admin.app(), DATABASE_ID);
}

function createFirestoreAdapter(firestore) {
  return {
    async hasDispatchedFingerprint(userId, fingerprint) {
      const snap = await firestore
        .collection("users")
        .doc(userId)
        .collection("safetyDispatchState")
        .doc(fingerprint)
        .get();
      return snap.exists;
    },
    async markFingerprintDispatched(userId, fingerprint, nowMillis) {
      await firestore
        .collection("users")
        .doc(userId)
        .collection("safetyDispatchState")
        .doc(fingerprint)
        .set({
          dispatchedAt: admin.firestore.Timestamp.fromMillis(nowMillis),
          expireAt: admin.firestore.Timestamp.fromMillis(nowMillis + RETENTION_DAYS * DAY_MS),
        });
    },
    async getGuardianPreferences(userId) {
      const snap = await firestore
        .collection("users")
        .doc(userId)
        .collection("guardianSettings")
        .doc("preferences")
        .get();
      return snap.exists
        ? snap.data()
        : { safeguardingAlertsEnabled: false, aiProcessingConsentGranted: false };
    },
    async getActiveNotificationTokens(userId) {
      const snap = await firestore
        .collection("users")
        .doc(userId)
        .collection("notificationTokens")
        .where("active", "==", true)
        .get();
      return snap.docs.map((d) => ({ id: d.id, ...d.data() })).filter((r) => Boolean(r.token));
    },
    async deactivateNotificationToken(userId, tokenDocId, errorCode) {
      await firestore
        .collection("users")
        .doc(userId)
        .collection("notificationTokens")
        .doc(tokenDocId)
        .update({
          active: false,
          lastErrorCode: String(errorCode).slice(0, 80),
          updatedAt: admin.firestore.FieldValue.serverTimestamp(),
        });
    },
    async updateLogServerMetadata(userId, logId, patch) {
      await firestore
        .collection("users")
        .doc(userId)
        .collection("safetyAuditLogs")
        .doc(logId)
        .set(
          {
            eventKind: patch.eventKind,
            notificationStatus: patch.notificationStatus,
            reviewStatus: patch.reviewStatus,
            updatedAt: admin.firestore.FieldValue.serverTimestamp(),
          },
          { merge: true }
        );
    },
    async recordOpsMetric(metric) {
      await firestore.collection("safeguardingOpsMetrics").add({
        ...metric,
        createdAt: admin.firestore.FieldValue.serverTimestamp(),
        expireAt: admin.firestore.Timestamp.fromMillis(Date.now() + RETENTION_DAYS * DAY_MS),
      });
    },
    async findExpiredSafetyLogs(cutoffMs, limit) {
      const cutoffTs = admin.firestore.Timestamp.fromMillis(cutoffMs);
      const snap = await firestore
        .collectionGroup("safetyAuditLogs")
        .where("expireAt", "<=", cutoffTs)
        .limit(limit)
        .get();
      return snap.docs.map((d) => d.ref);
    },
    async listAllUserRecordRefs(userId) {
      const refs = [];
      const userRef = firestore.collection("users").doc(userId);
      const learners = await userRef.collection("learners").get();
      const subNames = ["evidence", "reports", "missions", "evaluations", "coachSessions", "progressReports"];
      for (const learner of learners.docs) {
        for (const sub of subNames) {
          const snap = await learner.ref.collection(sub).get();
          snap.docs.forEach((d) => refs.push(d.ref));
        }
        refs.push(learner.ref);
      }
      const rootSubs = ["safetyAuditLogs", "notificationTokens", "safetyDispatchState", "guardianSettings"];
      for (const sub of rootSubs) {
        const snap = await userRef.collection(sub).get();
        snap.docs.forEach((d) => refs.push(d.ref));
      }
      return refs;
    },
    async deleteDoc(ref) {
      await ref.delete();
    },
  };
}

/**
 * Triggered when a privacy-first safety audit log is created for a guardian account.
 * Verifies ownership, classifies eventKind, deduplicates, checks guardian consent/prefs,
 * and sends a strictly generic privacy-safe FCM notification.
 */
exports.onSafetyAuditLogCreated = onDocumentCreated(
  {
    database: DATABASE_ID,
    document: "users/{userId}/safetyAuditLogs/{logId}",
    retry: true,
  },
  async (event) => {
    const data = event.data && event.data.data();
    const { userId, logId } = event.params;
    const db = createFirestoreAdapter(getDb());
    return processSafeguardingEvent({
      db,
      messaging: admin.messaging(),
      userId,
      logId,
      event: data,
    });
  }
);

/**
 * Scheduled server-side 90-day cleanup complementing Firestore TTL (safetyAuditLogs.expireAt).
 */
exports.purgeExpiredSafetyLogsScheduled = onSchedule(
  {
    schedule: "every 24 hours",
    timeZone: "UTC",
    retryCount: 2,
  },
  async () => {
    const db = createFirestoreAdapter(getDb());
    return purgeExpiredSafetyLogs({ db });
  }
);

/**
 * Authenticated immediate cascading deletion callable for consent revocation / right-to-erasure.
 */
exports.deleteMyAccountData = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Guardian authentication is required.");
  }
  const db = createFirestoreAdapter(getDb());
  return cascadeDeleteAccountData({ db, userId: request.auth.uid });
});

/**
 * Authenticated server-side expressive storytelling TTS proxy.
 * - Credentials stored exclusively in Firebase Secret Manager.
 * - Verifies Firebase ID token from Authorization: Bearer <token>.
 * - Enforces fail-closed guardian AI consent (missing doc or false -> 403).
 * - Enforces per-minute rate limit and daily character budget in Firestore.
 * - Additive only: does NOT alter existing safeguarding triggers or rules.
 */
exports.synthesizeStoryTts = onRequest(
  {
    cors: false,
    timeoutSeconds: 30,
    maxInstances: 10,
    secrets: [GEMINI_API_KEY, SARVAM_API_KEY, ELEVENLABS_API_KEY],
  },
  async (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ error: "POST required." });
      return;
    }

    const authHeader = String(req.headers.authorization || "");
    const idToken = authHeader.startsWith("Bearer ") ? authHeader.slice(7).trim() : "";
    if (!idToken) {
      res.status(401).json({ error: "Bearer authentication token required." });
      return;
    }

    let decodedAuth = null;
    try {
      decodedAuth = await admin.auth().verifyIdToken(idToken);
    } catch {
      res.status(401).json({ error: "Invalid or expired authentication token." });
      return;
    }

    const firestore = getDb();
    const result = await handleStoryTtsRequest({
      payload: req.body,
      auth: { uid: decodedAuth.uid },
      verifyGuardianChildLink: async (uid, learnerId) => {
        const learnerSnap = await firestore
          .collection("users")
          .doc(uid)
          .collection("learners")
          .doc(learnerId)
          .get();
        return learnerSnap.exists;
      },
      getGuardianAiConsent: async (uid) => {
        // Strictly fail-closed: missing preferences document MUST return false.
        const snap = await firestore
          .collection("users")
          .doc(uid)
          .collection("guardianSettings")
          .doc("preferences")
          .get();
        return snap.exists && snap.data().aiProcessingConsentGranted === true;
      },
      checkAndConsumeQuota: async (uid, charCount, learnerId) => {
        const nowMs = Date.now();
        const minuteBucket = Math.floor(nowMs / 60000);
        const dayKey = new Date(nowMs).toISOString().slice(0, 10);
        const quotaDocId = learnerId ? `${dayKey}_${learnerId}` : dayKey;
        const ref = firestore
          .collection("users")
          .doc(uid)
          .collection("ttsUsageQuota")
          .doc(dayKey);
        const childRef = learnerId
          ? firestore.collection("users").doc(uid).collection("ttsUsageQuota").doc(quotaDocId)
          : null;
        return firestore.runTransaction(async (tx) => {
          const snap = await tx.get(ref);
          const data = snap.exists ? snap.data() : {};
          const charsUsed = Number(data.charsUsed || 0);
          const prevMinute = Number(data.minuteBucket || 0);
          const minuteCount = prevMinute === minuteBucket ? Number(data.minuteCount || 0) : 0;
          if (minuteCount >= MAX_REQUESTS_PER_MINUTE) {
            return { allowed: false, reason: "Too many narration requests per minute." };
          }
          if (charsUsed + charCount > MAX_CHARS_PER_DAY) {
            return { allowed: false, reason: "Daily cloud narration character limit reached." };
          }
          let childChars = 0;
          let childMinuteCount = 0;
          if (childRef) {
            const cSnap = await tx.get(childRef);
            const cData = cSnap.exists ? cSnap.data() : {};
            childChars = Number(cData.charsUsed || 0);
            childMinuteCount = Number(cData.minuteBucket || 0) === minuteBucket ? Number(cData.minuteCount || 0) : 0;
            if (childMinuteCount >= MAX_REQUESTS_PER_MINUTE) {
              return { allowed: false, reason: "Too many narration requests for this learner profile." };
            }
          }
          tx.set(
            ref,
            {
              charsUsed: charsUsed + charCount,
              minuteBucket,
              minuteCount: minuteCount + 1,
              updatedAt: admin.firestore.FieldValue.serverTimestamp(),
              expireAt: admin.firestore.Timestamp.fromMillis(nowMs + 7 * DAY_MS),
            },
            { merge: true }
          );
          if (childRef) {
            tx.set(
              childRef,
              {
                learnerId,
                charsUsed: childChars + charCount,
                minuteBucket,
                minuteCount: childMinuteCount + 1,
                updatedAt: admin.firestore.FieldValue.serverTimestamp(),
                expireAt: admin.firestore.Timestamp.fromMillis(nowMs + 7 * DAY_MS),
              },
              { merge: true }
            );
          }
          return { allowed: true };
        });
      },
      secrets: {
        geminiApiKey: GEMINI_API_KEY.value(),
        sarvamApiKey: SARVAM_API_KEY.value(),
        elevenLabsApiKey: ELEVENLABS_API_KEY.value(),
        elevenLabsVoiceId: process.env.ELEVENLABS_VOICE_ID || "",
      },
    });

    if (!result.ok) {
      res.status(result.status || 502).json({ error: result.error || "Synthesis unavailable." });
      return;
    }
    res.status(200).json(result);
  }
);
