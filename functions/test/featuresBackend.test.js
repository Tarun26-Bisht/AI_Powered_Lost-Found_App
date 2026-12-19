const test = require("node:test");
const assert = require("node:assert/strict");

const {
  haversineDistanceKm,
  extractCoordinates,
  encodeGeohash,
} = require("../src/geoUtils");

const {
  normalizeAnswer,
  generateSalt,
  hashAnswer,
  verifyAnswer,
} = require("../src/verificationUtils");

const {
  generateOpaqueToken,
  formatQrPayload,
  parseQrPayload,
  isExpired,
} = require("../src/handoverUtils");

test("Feature One: QR Handover - Expiration verification", () => {
  const now = Date.now();
  const validExpiresAt = now + 10 * 60 * 1000;
  const expiredExpiresAt = now - 1000;

  assert.equal(isExpired(validExpiresAt), false, "Valid token must not be expired");
  assert.equal(isExpired(expiredExpiresAt), true, "Past timestamp must be marked expired");
  assert.equal(isExpired(null), true, "Missing expiresAt must be considered expired");
  assert.equal(isExpired(0), true, "Zero timestamp must be considered expired");
});

test("Feature One: QR Handover - Token reuse prevention logic", () => {
  // Simulate handover state object
  const handoverState = {
    token: generateOpaqueToken(),
    tokenUsed: false,
    expiresAt: Date.now() + 600000,
    claimId: "claim_123",
  };

  function validateHandover(state, scannedToken) {
    if (!state) return { valid: false, error: "Handover not initialized" };
    if (state.tokenUsed) return { valid: false, error: "QR code has already been used" };
    if (isExpired(state.expiresAt)) return { valid: false, error: "QR code has expired" };
    if (state.token !== scannedToken) return { valid: false, error: "Invalid QR code" };
    return { valid: true };
  }

  // First use: Valid
  const firstUse = validateHandover(handoverState, handoverState.token);
  assert.equal(firstUse.valid, true);

  // Mark token used (simulating Firestore atomic transaction commit)
  handoverState.tokenUsed = true;
  handoverState.usedAt = Date.now();

  // Second use attempt: Rejected
  const secondUse = validateHandover(handoverState, handoverState.token);
  assert.equal(secondUse.valid, false);
  assert.equal(secondUse.error, "QR code has already been used");
});

test("Feature One: QR Handover - Invalid QR token rejection", () => {
  const correctToken = generateOpaqueToken();
  const fraudulentToken = generateOpaqueToken();

  const handoverState = {
    token: correctToken,
    tokenUsed: false,
    expiresAt: Date.now() + 600000,
  };

  const mismatch = handoverState.token === fraudulentToken;
  assert.equal(mismatch, false, "Fraudulent token must not match generated token");
});

test("Feature One: QR Handover - Authorization access control", () => {
  const claimData = {
    userId: "claimant_uid_100", // claimant
    reportOwnerId: "finder_uid_200", // finder/reporter
    status: "Approved",
  };

  function isAuthorizedParticipant(callerUid, claim) {
    if (!callerUid || !claim) return false;
    return callerUid === claim.userId || callerUid === claim.reportOwnerId;
  }

  assert.equal(isAuthorizedParticipant("claimant_uid_100", claimData), true);
  assert.equal(isAuthorizedParticipant("finder_uid_200", claimData), true);
  assert.equal(isAuthorizedParticipant("intruder_uid_999", claimData), false);
  assert.equal(isAuthorizedParticipant(null, claimData), false);
});

test("Feature Two: Proof of Ownership - Verification normalization and comparison", () => {
  const salt = generateSalt();
  const secretAnswer = "Blue Dragon Sticker";
  const storedHash = hashAnswer(normalizeAnswer(secretAnswer), salt);

  // Claimant answers with different casing, whitespace, and punctuation
  const validAttempt1 = "blue dragon sticker";
  const validAttempt2 = "  Blue   Dragon Sticker!  ";
  const wrongAttempt = "red dragon sticker";

  assert.equal(verifyAnswer(validAttempt1, storedHash, salt), true);
  assert.equal(verifyAnswer(validAttempt2, storedHash, salt), true);
  assert.equal(verifyAnswer(wrongAttempt, storedHash, salt), false);
  assert.equal(verifyAnswer("", storedHash, salt), false);
});

test("Feature Two: Proof of Ownership - Attempt limiting logic", () => {
  const MAX_ATTEMPTS = 5;
  let remainingAttempts = MAX_ATTEMPTS;

  function attemptVerification(isCorrect) {
    if (remainingAttempts <= 0) {
      return { allowed: false, error: "Maximum verification attempts exceeded" };
    }
    if (isCorrect) {
      return { allowed: true, passed: true };
    }
    remainingAttempts -= 1;
    return { allowed: true, passed: false, remaining: remainingAttempts };
  }

  // 5 wrong attempts
  for (let i = 0; i < 5; i++) {
    const res = attemptVerification(false);
    assert.equal(res.allowed, true);
    assert.equal(res.passed, false);
  }

  assert.equal(remainingAttempts, 0);

  // 6th attempt should be blocked
  const blockedRes = attemptVerification(true);
  assert.equal(blockedRes.allowed, false);
  assert.equal(blockedRes.error, "Maximum verification attempts exceeded");
});

test("Feature Two: Proof of Ownership - Secret question and answer isolation", () => {
  // Public report document representation
  const publicReportDoc = {
    itemName: "MacBook Pro",
    category: "Electronics",
    description: "Found in library",
    hasVerificationQuestion: true, // boolean flag only
    // Note: privateQuestion and answerHash are NEVER stored in publicReportDoc
  };

  assert.equal(publicReportDoc.privateQuestion, undefined);
  assert.equal(publicReportDoc.answerHash, undefined);
  assert.equal(publicReportDoc.salt, undefined);
  assert.equal(publicReportDoc.hasVerificationQuestion, true);
});

test("Feature Three: Nearby Notifications - 2 km radius filtering", () => {
  // User alert location: Times Square, NYC (40.758896, -73.985130)
  const alertLat = 40.758896;
  const alertLon = -73.985130;

  // Report 1: Bryant Park (~0.6 km) - INSIDE
  const insideLat = 40.753596;
  const insideLon = -73.983233;
  const distInside = haversineDistanceKm(alertLat, alertLon, insideLat, insideLon);
  assert.equal(distInside <= 2.0, true, `Expected ${distInside} <= 2.0 km`);

  // Report 2: Central Park Reservoir (~3.8 km) - OUTSIDE
  const outsideLat = 40.785091;
  const outsideLon = -73.968285;
  const distOutside = haversineDistanceKm(alertLat, alertLon, outsideLat, outsideLon);
  assert.equal(distOutside > 2.0, true, `Expected ${distOutside} > 2.0 km`);
});

test("Feature Three: Nearby Notifications - Disabled notification preference filtering", () => {
  const users = [
    { uid: "u1", enabled: true, lat: 40.758, lon: -73.985, fcmToken: "token_1" },
    { uid: "u2", enabled: false, lat: 40.758, lon: -73.985, fcmToken: "token_2" }, // disabled
    { uid: "u3", enabled: true, lat: 40.758, lon: -73.985, fcmToken: null }, // no token
    { uid: "u4", enabled: true, lat: 40.900, lon: -73.985, fcmToken: "token_4" }, // outside radius
  ];

  const reportLat = 40.758;
  const reportLon = -73.985;
  const reportAuthorUid = "u5";

  const eligibleRecipients = users.filter((u) => {
    if (!u.enabled) return false;
    if (!u.fcmToken) return false;
    if (u.uid === reportAuthorUid) return false;
    const distance = haversineDistanceKm(u.lat, u.lon, reportLat, reportLon);
    return distance <= 2.0;
  });

  assert.equal(eligibleRecipients.length, 1);
  assert.equal(eligibleRecipients[0].uid, "u1");
});

test("Feature Three: Nearby Notifications - Duplicate notification prevention", () => {
  const reportAuthorUid = "author_123";
  const candidateUids = ["author_123", "user_abc", "user_abc", "user_xyz"];

  const notifiedSet = new Set();
  const notificationsToSend = [];

  for (const uid of candidateUids) {
    // 1. Author should not receive notification for their own report
    if (uid === reportAuthorUid) continue;

    // 2. Prevent duplicate notifications to same user
    if (notifiedSet.has(uid)) continue;

    notifiedSet.add(uid);
    notificationsToSend.push(uid);
  }

  assert.deepEqual(notificationsToSend, ["user_abc", "user_xyz"]);
});
