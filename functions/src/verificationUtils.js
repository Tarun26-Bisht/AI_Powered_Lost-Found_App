const { createHmac, randomBytes, timingSafeEqual } = require("node:crypto");

const SERVER_VERIFICATION_PEPPER = process.env.VERIFICATION_SECRET || "lostfoundai-ownership-secret-salt-2026";

/**
 * Normalizes an answer string for robust comparison:
 * - lowercase
 * - remove diacritics / accents
 * - replace punctuation with single spaces
 * - collapse whitespace
 * - trim
 */
function normalizeAnswer(text) {
  if (typeof text !== "string") {
    return "";
  }
  return text
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
}

/**
 * Generates a random cryptographic salt.
 */
function generateSalt(length = 16) {
  return randomBytes(length).toString("hex");
}

/**
 * Computes a secure HMAC-SHA256 hash of the normalized answer.
 */
function hashAnswer(normalizedAnswer, salt) {
  const hmac = createHmac("sha256", SERVER_VERIFICATION_PEPPER);
  hmac.update(`${salt}:${normalizedAnswer}`);
  return hmac.digest("hex");
}

/**
 * Compares an answer attempt with the stored answer hash in constant time.
 */
function verifyAnswer(attemptAnswer, storedHash, salt) {
  if (!attemptAnswer || !storedHash || !salt) {
    return false;
  }
  const normalized = normalizeAnswer(attemptAnswer);
  if (!normalized) {
    return false;
  }
  const calculatedHash = hashAnswer(normalized, salt);
  const storedBuf = Buffer.from(storedHash, "hex");
  const calcBuf = Buffer.from(calculatedHash, "hex");
  if (storedBuf.length !== calcBuf.length) {
    return false;
  }
  return timingSafeEqual(storedBuf, calcBuf);
}

module.exports = {
  normalizeAnswer,
  generateSalt,
  hashAnswer,
  verifyAnswer
};
