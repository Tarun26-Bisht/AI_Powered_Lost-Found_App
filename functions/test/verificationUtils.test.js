const test = require("node:test");
const assert = require("node:assert/strict");
const {
  normalizeAnswer,
  generateSalt,
  hashAnswer,
  verifyAnswer
} = require("../src/verificationUtils");

test("normalizeAnswer handles capitalization, punctuation, and extra whitespace", () => {
  assert.equal(
    normalizeAnswer("  GitHub Octocat Sticker!!  "),
    "github octocat sticker"
  );
  assert.equal(
    normalizeAnswer("Blue/Yellow-Stripe#42"),
    "blue yellow stripe 42"
  );
  assert.equal(
    normalizeAnswer("Café Résumé"),
    "cafe resume"
  );
  assert.equal(normalizeAnswer(""), "");
  assert.equal(normalizeAnswer(null), "");
});

test("verifyAnswer succeeds with exact and relaxed matching", () => {
  const secretAnswer = "Silver Engraved Apple Logo";
  const salt = generateSalt(16);
  const normalized = normalizeAnswer(secretAnswer);
  const storedHash = hashAnswer(normalized, salt);

  // Exact match
  assert.ok(verifyAnswer("Silver Engraved Apple Logo", storedHash, salt));

  // Case insensitive & whitespace variation
  assert.ok(verifyAnswer("  silver  engraved apple   logo  ", storedHash, salt));

  // With punctuation
  assert.ok(verifyAnswer("Silver-Engraved, Apple Logo!", storedHash, salt));

  // Incorrect answers fail
  assert.ok(!verifyAnswer("Gold Engraved Apple Logo", storedHash, salt));
  assert.ok(!verifyAnswer("Silver Apple", storedHash, salt));
  assert.ok(!verifyAnswer("", storedHash, salt));
  assert.ok(!verifyAnswer(null, storedHash, salt));
});

test("different salts generate different hashes for same answer", () => {
  const answer = "super secret key";
  const salt1 = generateSalt(16);
  const salt2 = generateSalt(16);
  assert.notEqual(salt1, salt2);

  const hash1 = hashAnswer(normalizeAnswer(answer), salt1);
  const hash2 = hashAnswer(normalizeAnswer(answer), salt2);
  assert.notEqual(hash1, hash2);
});
