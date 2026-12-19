function buildInboxNotification(userId, type, title, body, reference) {
  const references = typeof reference === "string"
    ? { claimId: reference }
    : reference || {};
  const hasReference = ["claimId", "matchId", "reportId"].some((key) =>
    typeof references[key] === "string" && references[key].trim().length > 0
  );
  if (typeof userId !== "string" || userId.trim().length === 0
      || typeof type !== "string" || typeof title !== "string"
      || typeof body !== "string" || !hasReference) {
    throw new Error("Notification fields are invalid.");
  }
  const notification = {
    userId,
    type,
    title: title.slice(0, 120),
    body: body.slice(0, 500),
    read: false
  };
  for (const key of ["claimId", "matchId", "reportId"]) {
    if (typeof references[key] === "string" && references[key].trim().length > 0) {
      notification[key] = references[key];
    }
  }
  return notification;
}

function buildFcmData(notificationId, notification) {
  const data = {
    notificationId,
    type: notification.type,
    title: notification.title,
    body: notification.body
  };
  for (const key of ["claimId", "matchId", "reportId"]) {
    if (typeof notification[key] === "string") {
      data[key] = notification[key];
    }
  }
  return data;
}

module.exports = {
  buildFcmData,
  buildInboxNotification
};
