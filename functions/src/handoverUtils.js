const { randomBytes } = require("node:crypto");

const TOKEN_EXPIRY_MS = 15 * 60 * 1000; // 15 minutes

/**
 * Generates an unpredictable cryptographic token for QR handover.
 */
function generateOpaqueToken(byteCount = 32) {
  return randomBytes(byteCount).toString("hex");
}

/**
 * Creates QR payload encoding.
 */
function formatQrPayload(claimId, token) {
  return JSON.stringify({
    app: "LostFoundAI",
    claimId: String(claimId),
    token: String(token)
  });
}

/**
 * Parses and validates a QR payload.
 */
function parseQrPayload(payloadString) {
  if (typeof payloadString !== "string" || !payloadString.trim()) {
    return null;
  }
  try {
    const data = JSON.parse(payloadString.trim());
    if (data && data.claimId && data.token) {
      return {
        claimId: String(data.claimId),
        token: String(data.token)
      };
    }
  } catch (ignored) {
    // If not JSON, check if token directly or formatted as claimId:token
    if (payloadString.includes(":")) {
      const parts = payloadString.split(":");
      if (parts.length === 2 && parts[0] && parts[1]) {
        return { claimId: parts[0].trim(), token: parts[1].trim() };
      }
    }
  }
  return null;
}

/**
 * Checks whether a token has expired.
 */
function isExpired(expiresAtTimestamp, currentTimestamp = Date.now()) {
  if (!expiresAtTimestamp) {
    return true;
  }
  const expiryTime = typeof expiresAtTimestamp === "number"
    ? expiresAtTimestamp
    : typeof expiresAtTimestamp.toMillis === "function"
      ? expiresAtTimestamp.toMillis()
      : typeof expiresAtTimestamp.getTime === "function"
        ? expiresAtTimestamp.getTime()
        : Number(expiresAtTimestamp);

  return currentTimestamp > expiryTime;
}

module.exports = {
  TOKEN_EXPIRY_MS,
  generateOpaqueToken,
  formatQrPayload,
  parseQrPayload,
  isExpired
};
