const test = require("node:test");
const assert = require("node:assert/strict");
const {
  buildFcmData,
  buildInboxNotification
} = require("../src/notificationMessages");

test("notification records are recipient-bound and bounded", () => {
  const notification = buildInboxNotification(
    "user-1",
    "claim",
    "Claim update",
    "Wallet claim status: Approved",
    "claim-1"
  );
  assert.deepEqual(notification, {
    userId: "user-1",
    type: "claim",
    title: "Claim update",
    body: "Wallet claim status: Approved",
    claimId: "claim-1",
    read: false
  });
  assert.equal(
    buildInboxNotification("user-1", "claim", "x".repeat(150), "body", "claim-1")
      .title.length,
    120
  );
  assert.throws(
    () => buildInboxNotification("", "claim", "title", "body", "claim-1"),
    /fields are invalid/
  );
});

test("FCM payload contains only safe notification metadata", () => {
  const notification = buildInboxNotification(
    "user-1",
    "chat",
    "New message",
    "A new message is waiting in your item conversation.",
    "claim-1"
  );
  const data = buildFcmData("notification-1", notification);
  assert.deepEqual(data, {
    notificationId: "notification-1",
    type: "chat",
    claimId: "claim-1",
    title: "New message",
    body: "A new message is waiting in your item conversation."
  });
  assert.equal(Object.prototype.hasOwnProperty.call(data, "messageText"), false);
  assert.equal(Object.prototype.hasOwnProperty.call(data, "verificationInfo"), false);
});

test("match notifications target only the recipient's own report", () => {
  const notification = buildInboxNotification(
    "user-2",
    "match",
    "Potential item match",
    "A potential match may be relevant to one of your reports. Review the details.",
    { matchId: "match-1", reportId: "lost-report-2" }
  );
  assert.deepEqual(notification, {
    userId: "user-2",
    type: "match",
    title: "Potential item match",
    body: "A potential match may be relevant to one of your reports. Review the details.",
    read: false,
    matchId: "match-1",
    reportId: "lost-report-2"
  });
  assert.deepEqual(buildFcmData("notification-2", notification), {
    notificationId: "notification-2",
    type: "match",
    title: "Potential item match",
    body: "A potential match may be relevant to one of your reports. Review the details.",
    matchId: "match-1",
    reportId: "lost-report-2"
  });
});
