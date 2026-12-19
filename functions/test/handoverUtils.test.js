const test = require("node:test");
const assert = require("node:assert/strict");
const {
  TOKEN_EXPIRY_MS,
  generateOpaqueToken,
  formatQrPayload,
  parseQrPayload,
  isExpired
} = require("../src/handoverUtils");

test("generateOpaqueToken creates random, unique, high-entropy tokens", () => {
  const token1 = generateOpaqueToken(32);
  const token2 = generateOpaqueToken(32);
  assert.equal(token1.length, 64); // 32 bytes hex = 64 chars
  assert.equal(token2.length, 64);
  assert.notEqual(token1, token2);
});

test("formatQrPayload and parseQrPayload work bidirectionally without exposing personal information", () => {
  const claimId = "claim-abc-123";
  const token = generateOpaqueToken(32);
  const payload = formatQrPayload(claimId, token);

  // Contains no email, name, phone, etc.
  assert.ok(!payload.includes("@"));
  assert.ok(!payload.includes("email"));

  const parsed = parseQrPayload(payload);
  assert.ok(parsed);
  assert.equal(parsed.claimId, claimId);
  assert.equal(parsed.token, token);

  // Colon-separated fallback
  const colonParsed = parseQrPayload(`${claimId}:${token}`);
  assert.ok(colonParsed);
  assert.equal(colonParsed.claimId, claimId);
  assert.equal(colonParsed.token, token);

  // Invalid payload handling
  assert.equal(parseQrPayload(""), null);
  assert.equal(parseQrPayload("invalid json"), null);
});

test("isExpired correctly validates token expiration times", () => {
  const now = Date.now();
  const futureExpiry = now + 10 * 60 * 1000; // 10 minutes in future
  const pastExpiry = now - 1000; // 1 second in past

  assert.ok(!isExpired(futureExpiry, now));
  assert.ok(isExpired(pastExpiry, now));
  assert.ok(isExpired(null));
});
