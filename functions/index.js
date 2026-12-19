const { randomUUID } = require("node:crypto");
const admin = require("firebase-admin");
const cloudinary = require("cloudinary").v2;
const { defineSecret, defineString } = require("firebase-functions/params");
const { HttpsError, onCall } = require("firebase-functions/v2/https");
const {
  onDocumentCreated,
  onDocumentUpdated,
  onDocumentWritten
} = require("firebase-functions/v2/firestore");
const { logger } = require("firebase-functions");
const { buildMatchRecords } = require("./src/reportMatching");
const {
  buildFcmData,
  buildInboxNotification
} = require("./src/notificationMessages");

const {
  createUploadParameters,
  getMediaSettings,
  isOwnedPublicId,
  isOwnedProfilePublicId,
  isValidReportId,
  validateCloudinaryResource
} = require("./src/mediaConfig");
const {
  haversineDistanceKm,
  encodeGeohash,
  extractCoordinates
} = require("./src/geoUtils");
const {
  normalizeAnswer,
  generateSalt,
  hashAnswer,
  verifyAnswer
} = require("./src/verificationUtils");
const {
  TOKEN_EXPIRY_MS,
  generateOpaqueToken,
  formatQrPayload,
  parseQrPayload,
  isExpired
} = require("./src/handoverUtils");

admin.initializeApp();

const cloudName = defineString("CLOUDINARY_CLOUD_NAME", {
  default: "dtbcar6yu",
  description: "Cloudinary product environment cloud name"
});
const apiKey = defineString("CLOUDINARY_API_KEY", {
  description: "Cloudinary API key (not the API secret)"
});
const imageUploadPreset = defineString("CLOUDINARY_IMAGE_UPLOAD_PRESET", {
  description: "Restricted signed preset for image uploads"
});
const videoUploadPreset = defineString("CLOUDINARY_VIDEO_UPLOAD_PRESET", {
  description: "Restricted signed preset for video uploads"
});
const apiSecret = defineSecret("CLOUDINARY_API_SECRET");

exports.rebuildReportMatches = onDocumentWritten(
  "reports/{reportId}",
  async (event) => {
    const reportId = event.params.reportId;
    const reportAfter = event.data && event.data.after;
    const isActive = reportAfter
      && reportAfter.exists
      && reportAfter.get("status") === "active";
    const report = isActive ? reportAfter.data() : null;
    const reportType = report && report.type;
    const desiredMatches = new Map();

    if (report
        && (reportType === "lost" || reportType === "found")) {
      const oppositeType = reportType === "lost" ? "found" : "lost";
      const candidates = await admin.firestore()
        .collection("reports")
        .where("status", "==", "active")
        .where("type", "==", oppositeType)
        .get();
      const generatedMatches = buildMatchRecords(
        reportId,
        report,
        candidates.docs.map((candidate) => ({
          id: candidate.id,
          data: candidate.data()
        }))
      );
      for (const match of generatedMatches) {
        desiredMatches.set(match.id, match.data);
      }
    }

    const matches = admin.firestore().collection("matches");
    const [lostSide, foundSide] = await Promise.all([
      matches.where("lostReportId", "==", reportId).get(),
      matches.where("foundReportId", "==", reportId).get()
    ]);
    const operations = [];
    const existingMatches = new Map(
      [...lostSide.docs, ...foundSide.docs].map((match) => [match.id, match])
    );
    for (const [matchId, data] of desiredMatches) {
      operations.push({
        type: "set",
        ref: matches.doc(matchId),
        data: {
          ...data,
          updatedAt: admin.firestore.FieldValue.serverTimestamp()
        }
      });
    }
    for (const match of existingMatches.values()) {
      if (!desiredMatches.has(match.id)) {
        operations.push({ type: "delete", ref: match.ref });
      }
    }

    for (let offset = 0; offset < operations.length; offset += 450) {
      const batch = admin.firestore().batch();
      const page = operations.slice(offset, offset + 450);
      for (const operation of page) {
        if (operation.type === "set") {
          batch.set(operation.ref, operation.data);
        } else {
          batch.delete(operation.ref);
        }
      }
      await batch.commit();
    }

    const matchesToNotify = Array.from(desiredMatches, ([matchId, data]) => ({
      matchId,
      data
    }));
    if (matchesToNotify.length > 0) {
      const reportReferences = new Map();
      for (const { data } of matchesToNotify) {
        reportReferences.set(
          data.lostReportId,
          admin.firestore().collection("reports").doc(data.lostReportId)
        );
        reportReferences.set(
          data.foundReportId,
          admin.firestore().collection("reports").doc(data.foundReportId)
        );
      }
      const reportSnapshots = await admin.firestore().getAll(
        ...reportReferences.values()
      );
      const reportsById = new Map(
        reportSnapshots.map((snapshot) => [snapshot.id, snapshot])
      );
      const notificationTasks = [];
      for (const { matchId, data } of matchesToNotify) {
        const lostReport = reportsById.get(data.lostReportId);
        const foundReport = reportsById.get(data.foundReportId);
        if (!lostReport || !foundReport
            || !lostReport.exists || !foundReport.exists
            || lostReport.get("status") !== "active"
            || foundReport.get("status") !== "active") {
          continue;
        }
        const recipients = [
          [lostReport.get("userId"), data.lostReportId],
          [foundReport.get("userId"), data.foundReportId]
        ];
        for (const [userId, recipientReportId] of recipients) {
          if (typeof userId !== "string" || userId.trim().length === 0) {
            continue;
          }
          notificationTasks.push(sendUserNotification(
            userId,
            `match-${matchId}-${userId}`,
            buildInboxNotification(
              userId,
              "match",
              "Potential item match",
              "A potential match may be relevant to one of your reports. Review the details.",
              { matchId, reportId: recipientReportId }
            )
          ));
        }
      }
      await Promise.all(notificationTasks);
    }
  }
);

function requireAuthenticatedUid(request) {
  if (!request.auth) {
    throw new HttpsError("unauthenticated", "Sign in before uploading media.");
  }
  return request.auth.uid;
}

async function getOwnedDraftReport(uid, reportId) {
  if (!isValidReportId(reportId)) {
    throw new HttpsError("invalid-argument", "Invalid report ID.");
  }

  const report = await admin.firestore()
    .collection("reports")
    .doc(reportId)
    .get();

  if (!report.exists
      || report.get("userId") !== uid
      || report.get("status") !== "draft") {
    throw new HttpsError(
      "permission-denied",
      "Uploads are allowed only for your own draft report."
    );
  }

  return report;
}

function configureCloudinary() {
  cloudinary.config({
    cloud_name: cloudName.value(),
    api_key: apiKey.value(),
    api_secret: apiSecret.value(),
    secure: true
  });
}

exports.createCloudinaryUploadSignature = onCall(
  { secrets: [apiSecret] },
  async (request) => {
    const uid = requireAuthenticatedUid(request);
    const scope = request.data && request.data.scope === "profile"
      ? "profile"
      : "report";
    const reportId = request.data && request.data.reportId;
    const mediaType = request.data && request.data.mediaType;
    if (scope === "profile") {
      if (mediaType !== "image") {
        throw new HttpsError(
          "invalid-argument",
          "Profile photos must be images."
        );
      }
    } else {
      await getOwnedDraftReport(uid, reportId);
    }

    let mediaSettings;
    try {
      mediaSettings = getMediaSettings(mediaType);
    } catch (error) {
      throw new HttpsError("invalid-argument", error.message);
    }

    const preset = mediaType === "image"
      ? imageUploadPreset.value()
      : videoUploadPreset.value();
    const timestamp = Math.floor(Date.now() / 1000);
    const publicId = scope === "profile"
      ? `lostfoundai/${uid}/profile/${randomUUID().replace(/-/g, "")}`
      : `lostfoundai/${uid}/${reportId}/${randomUUID()}`;

    let parameters;
    try {
      parameters = scope === "profile"
        ? {
          public_id: publicId,
          timestamp,
          upload_preset: preset
        }
        : createUploadParameters(
          uid,
          reportId,
          mediaType,
          preset,
          timestamp,
          publicId
        );
    } catch (error) {
      throw new HttpsError("failed-precondition", error.message);
    }

    configureCloudinary();
    const signature = cloudinary.utils.api_sign_request(
      parameters,
      apiSecret.value()
    );

    return {
      cloudName: cloudName.value(),
      apiKey: apiKey.value(),
      scope,
      mediaType,
      uploadUrl: `https://api.cloudinary.com/v1_1/${cloudName.value()}/${mediaType}/upload`,
      parameters,
      signature,
      maxBytes: mediaSettings.maxBytes,
      allowedFormats: mediaSettings.allowedFormats
    };
  }
);

exports.finalizeCloudinaryReportMedia = onCall(
  { secrets: [apiSecret] },
  async (request) => {
    const uid = requireAuthenticatedUid(request);
    const scope = request.data && request.data.scope === "profile"
      ? "profile"
      : "report";
    const reportId = request.data && request.data.reportId;
    const publicId = request.data && request.data.publicId;
    const mediaType = request.data && request.data.mediaType;

    if (scope === "profile") {
      return finalizeCloudinaryProfilePhoto(
        uid,
        publicId,
        mediaType,
        request.auth.token
      );
    }

    if (!isOwnedPublicId(uid, reportId, publicId)) {
      throw new HttpsError("invalid-argument", "Invalid media reference.");
    }

    const report = await getOwnedDraftReport(uid, reportId);

    try {
      getMediaSettings(mediaType);
    } catch (error) {
      throw new HttpsError("invalid-argument", error.message);
    }
    configureCloudinary();

    let resource;
    try {
      resource = await cloudinary.api.resource(publicId, {
        resource_type: mediaType,
        type: "upload"
      });
    } catch (error) {
      logger.warn("Cloudinary asset verification failed.", {
        uid,
        reportId,
        publicId,
        error
      });
      throw new HttpsError(
        "failed-precondition",
        "The uploaded asset could not be verified."
      );
    }

    let verifiedResource;
    try {
      verifiedResource = validateCloudinaryResource(
        mediaType,
        resource,
        cloudName.value()
      );
    } catch (error) {
      throw new HttpsError("failed-precondition", error.message);
    }
    if (resource.public_id !== publicId) {
      throw new HttpsError("failed-precondition", "Unexpected Cloudinary asset.");
    }

    let mediaItem;
    await admin.firestore().runTransaction(async (transaction) => {
      const currentReport = await transaction.get(report.ref);
      if (!currentReport.exists
          || currentReport.get("userId") !== uid
          || currentReport.get("status") !== "draft") {
        throw new HttpsError(
          "permission-denied",
          "Uploads are allowed only for your own draft report."
        );
      }

      const currentMedia = currentReport.get("media");
      const media = Array.isArray(currentMedia) ? currentMedia : [];
      const existing = media.find((entry) => entry && entry.publicId === publicId);
      if (existing) {
        if (existing.secureUrl !== verifiedResource.secureUrl
            || existing.mediaType !== mediaType) {
          throw new HttpsError(
            "failed-precondition",
            "The media reference does not match the verified asset."
          );
        }
        mediaItem = existing;
        return;
      }
      if (media.length >= 8) {
        throw new HttpsError(
          "failed-precondition",
          "A report can contain at most eight media items."
        );
      }

      mediaItem = {
        secureUrl: verifiedResource.secureUrl,
        publicId,
        mediaType,
        uploadedAt: admin.firestore.Timestamp.now()
      };
      transaction.update(report.ref, {
        media: [...media, mediaItem],
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      });
    });

    return {
      secureUrl: mediaItem.secureUrl,
      publicId: mediaItem.publicId,
      mediaType: mediaItem.mediaType
    };
  }
);

async function finalizeCloudinaryProfilePhoto(uid, publicId, mediaType, authToken) {
  if (mediaType !== "image" || !isOwnedProfilePublicId(uid, publicId)) {
    throw new HttpsError("invalid-argument", "Invalid profile photo reference.");
  }
  try {
    getMediaSettings(mediaType);
  } catch (error) {
    throw new HttpsError("invalid-argument", error.message);
  }

  configureCloudinary();
  let resource;
  try {
    resource = await cloudinary.api.resource(publicId, {
      resource_type: "image",
      type: "upload"
    });
  } catch (error) {
    logger.warn("Cloudinary profile asset verification failed.", {
      uid,
      publicId,
      error
    });
    throw new HttpsError(
      "failed-precondition",
      "The uploaded profile photo could not be verified."
    );
  }

  let verifiedResource;
  try {
    verifiedResource = validateCloudinaryResource(
      "image",
      resource,
      cloudName.value()
    );
  } catch (error) {
    throw new HttpsError("failed-precondition", error.message);
  }
  if (resource.public_id !== publicId) {
    throw new HttpsError("failed-precondition", "Unexpected Cloudinary asset.");
  }

  const email = authToken.email;
  if (typeof email !== "string" || email.trim().length === 0) {
    throw new HttpsError(
      "failed-precondition",
      "A verified account email is required to save a profile photo."
    );
  }

  const profileReference = admin.firestore().collection("users").doc(uid);
  let previousPublicId;
  await admin.firestore().runTransaction(async (transaction) => {
    const profile = await transaction.get(profileReference);
    previousPublicId = profile.get("photoPublicId");
    const photoFields = {
      photoUrl: verifiedResource.secureUrl,
      photoPublicId: publicId,
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    };
    if (profile.exists) {
      transaction.update(profileReference, photoFields);
      return;
    }

    const displayName = typeof authToken.name === "string"
      && authToken.name.trim().length > 0
      ? authToken.name.trim().slice(0, 120)
      : email.split("@")[0].slice(0, 120);
    transaction.create(profileReference, {
      ...photoFields,
      name: displayName || "User",
      email,
      phone: typeof authToken.phone_number === "string"
        ? authToken.phone_number.slice(0, 40)
        : "",
      createdAt: admin.firestore.FieldValue.serverTimestamp()
    });
  });

  if (isOwnedProfilePublicId(uid, previousPublicId)
      && previousPublicId !== publicId) {
    try {
      await cloudinary.uploader.destroy(previousPublicId, {
        resource_type: "image",
        type: "upload",
        invalidate: true
      });
    } catch (error) {
      logger.warn("The previous Cloudinary profile image could not be removed.", {
        uid,
        publicId: previousPublicId,
        error
      });
    }
  }

  return {
    secureUrl: verifiedResource.secureUrl,
    publicId,
    mediaType: "image"
  };
}

exports.deleteCloudinaryReportMedia = onCall(
  { secrets: [apiSecret] },
  async (request) => {
    const uid = requireAuthenticatedUid(request);
    const reportId = request.data && request.data.reportId;
    const publicId = request.data && request.data.publicId;
    const mediaType = request.data && request.data.mediaType;

    let mediaSettings;
    try {
      mediaSettings = getMediaSettings(mediaType);
    } catch (error) {
      throw new HttpsError("invalid-argument", error.message);
    }
    if (!mediaSettings
        || !isOwnedPublicId(uid, reportId, publicId)) {
      throw new HttpsError("invalid-argument", "Invalid media reference.");
    }

    const report = await admin.firestore()
      .collection("reports")
      .doc(reportId)
      .get();
    if (!report.exists || report.get("userId") !== uid) {
      throw new HttpsError(
        "permission-denied",
        "The report is not owned by the signed-in user."
      );
    }

    const media = report.get("media");
    const asset = Array.isArray(media)
      ? media.find((entry) => entry
          && entry.publicId === publicId
          && entry.mediaType === mediaType)
      : null;

    if (!asset) {
      throw new HttpsError(
        "permission-denied",
        "The media asset is not attached to your report."
      );
    }

    configureCloudinary();
    try {
      await cloudinary.uploader.destroy(publicId, {
        resource_type: mediaType,
        type: "upload",
        invalidate: true
      });
    } catch (error) {
      logger.error("Cloudinary report media deletion failed.", {
        uid,
        reportId,
        publicId,
        error
      });
      throw new HttpsError("internal", "Could not delete the media asset.");
    }

    await report.ref.update({
      media: media.filter((entry) => entry.publicId !== publicId),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });

    return { deleted: true };
  }
);

exports.deleteOwnedReport = onCall(
  { secrets: [apiSecret] },
  async (request) => {
    const uid = requireAuthenticatedUid(request);
    const reportId = request.data && request.data.reportId;
    if (!isValidReportId(reportId)) {
      throw new HttpsError("invalid-argument", "Invalid report ID.");
    }

    const report = await admin.firestore()
      .collection("reports")
      .doc(reportId)
      .get();
    if (!report.exists || report.get("userId") !== uid) {
      throw new HttpsError(
        "permission-denied",
        "The report is not owned by the signed-in user."
      );
    }

    const media = report.get("media");
    if (Array.isArray(media) && media.length > 0) {
      configureCloudinary();
      for (const asset of media) {
        if (!asset
            || !isOwnedPublicId(uid, reportId, asset.publicId)) {
          throw new HttpsError(
            "failed-precondition",
            "The report contains an invalid media reference."
          );
        }
        try {
          getMediaSettings(asset.mediaType);
          await cloudinary.uploader.destroy(asset.publicId, {
            resource_type: asset.mediaType,
            type: "upload",
            invalidate: true
          });
        } catch (error) {
          logger.error("Cloudinary report deletion failed.", {
            uid,
            reportId,
            publicId: asset.publicId,
            error
          });
          throw new HttpsError(
            "internal",
            "Could not delete all report media. The report was not deleted."
          );
        }
      }
    }

    const relatedClaims = await admin.firestore()
      .collection("claims")
      .where("reportId", "==", reportId)
      .get();
    for (const claim of relatedClaims.docs) {
      await admin.firestore().recursiveDelete(claim.ref);
    }

    await report.ref.delete();
    return { deleted: true };
  }
);

async function sendUserNotification(userId, notificationId, notification) {
  const firestore = admin.firestore();
  const notificationReference = firestore
    .collection("notifications")
    .doc(notificationId);
  const record = {
    ...notification,
    createdAt: admin.firestore.FieldValue.serverTimestamp()
  };
  const created = await firestore.runTransaction(async (transaction) => {
    const existing = await transaction.get(notificationReference);
    if (existing.exists) {
      return false;
    }
    transaction.create(notificationReference, record);
    return true;
  });
  if (!created) {
    return;
  }

  const tokenSnapshot = await firestore
    .collection("users")
    .doc(userId)
    .collection("fcmTokens")
    .get();
  if (tokenSnapshot.empty) {
    return;
  }

  const validTokens = tokenSnapshot.docs
    .map((tokenDocument) => ({
      document: tokenDocument,
      token: tokenDocument.get("token")
    }))
    .filter((entry) => typeof entry.token === "string" && entry.token.length > 0);

  for (let offset = 0; offset < validTokens.length; offset += 500) {
    const page = validTokens.slice(offset, offset + 500);
    try {
      const response = await admin.messaging().sendEachForMulticast({
        tokens: page.map((entry) => entry.token),
        data: buildFcmData(notificationId, notification),
        android: { priority: "high" }
      });
      const staleTokens = [];
      response.responses.forEach((result, index) => {
        if (result.success) {
          return;
        }
        const code = result.error && result.error.code;
        if (code === "messaging/registration-token-not-registered"
            || code === "messaging/invalid-registration-token") {
          staleTokens.push(page[index].document.ref.delete());
        } else {
          logger.warn("Could not send an FCM notification.", {
            userId,
            notificationId,
            code
          });
        }
      });
      await Promise.all(staleTokens);
    } catch (error) {
      logger.error("FCM delivery failed; the in-app notification was retained.", {
        userId,
        notificationId,
        error
      });
    }
  }
}

exports.notifyOnClaimCreated = onDocumentCreated(
  "claims/{claimId}",
  async (event) => {
    const claim = event.data && event.data.data();
    if (!claim) {
      return;
    }
    let recipientId = claim.reportOwnerId;
    if (typeof recipientId !== "string" && typeof claim.reportId === "string") {
      const report = await admin.firestore()
        .collection("reports")
        .doc(claim.reportId)
        .get();
      recipientId = report.exists && report.get("userId");
    }
    if (typeof recipientId !== "string") {
      return;
    }
    const reportName = typeof claim.reportName === "string"
      ? claim.reportName
      : "a found item";
    await sendUserNotification(
      recipientId,
      `claim-${event.id}`,
      buildInboxNotification(
        recipientId,
        "claim",
        "New item claim",
        `Someone submitted a claim for ${reportName}.`,
        event.params.claimId
      )
    );
  }
);

exports.notifyOnClaimStatusChanged = onDocumentUpdated(
  "claims/{claimId}",
  async (event) => {
    const before = event.data.before.data();
    const after = event.data.after.data();
    if (!before || !after
        || before.status === after.status
        || typeof after.claimantId !== "string") {
      return;
    }
    const reportName = typeof after.reportName === "string"
      ? after.reportName
      : "your item claim";
    await sendUserNotification(
      after.claimantId,
      `claim-status-${event.id}`,
      buildInboxNotification(
        after.claimantId,
        "claim",
        "Claim status updated",
        `${reportName}: ${after.status || "updated"}.`,
        event.params.claimId
      )
    );
  }
);

exports.notifyOnClaimMessage = onDocumentCreated(
  "claims/{claimId}/messages/{messageId}",
  async (event) => {
    const message = event.data && event.data.data();
    if (!message || typeof message.senderId !== "string") {
      return;
    }
    const claimSnapshot = await admin.firestore()
      .collection("claims")
      .doc(event.params.claimId)
      .get();
    if (!claimSnapshot.exists) {
      return;
    }
    const claim = claimSnapshot.data();
    const status = claim.status;
    if (!["Pending", "Under Review", "Approved", "Returned"].includes(status)) {
      return;
    }
    const recipientId = message.senderId === claim.claimantId
      ? claim.reportOwnerId
      : claim.claimantId;
    if (typeof recipientId !== "string" || recipientId === message.senderId) {
      return;
    }
    await sendUserNotification(
      recipientId,
      `chat-${event.id}`,
      buildInboxNotification(
        recipientId,
        "chat",
        "New item message",
        "A new message is waiting in your item conversation.",
        event.params.claimId
      )
    );
  }
);


/**
 * FEATURE ONE: QR Code-Based Safe Item Handover
 * Generates an opaque, expiring single-use verification token for an approved claim.
 */
exports.generateHandoverToken = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Sign in before generating a handover token.");
  }
  const claimId = request.data && request.data.claimId;
  if (typeof claimId !== "string" || !claimId.trim()) {
    throw new HttpsError("invalid-argument", "A valid claimId must be provided.");
  }

  const claimRef = admin.firestore().collection("claims").doc(claimId.trim());
  const claimDoc = await claimRef.get();
  if (!claimDoc.exists) {
    throw new HttpsError("not-found", "Claim not found.");
  }

  const claim = claimDoc.data();
  if (claim.status !== "Approved") {
    throw new HttpsError("failed-precondition", "Handover is only allowed for approved claims.");
  }

  const callerUid = request.auth.uid;
  const isAdmin = request.auth.token && request.auth.token.admin === true;
  if (!isAdmin && callerUid !== claim.reportOwnerId && callerUid !== claim.claimantId) {
    throw new HttpsError("permission-denied", "Only participants of this claim can generate a handover token.");
  }

  const token = generateOpaqueToken(32);
  const expiresAt = Date.now() + TOKEN_EXPIRY_MS;
  const qrPayload = formatQrPayload(claimId.trim(), token);

  const handoverRef = claimRef.collection("private").doc("handover");
  await handoverRef.set({
    token,
    claimId: claimId.trim(),
    reportId: claim.reportId,
    generatedBy: callerUid,
    status: "active",
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
    expiresAt,
    usedAt: null,
    usedBy: null
  });

  return {
    success: true,
    claimId: claimId.trim(),
    token,
    expiresAt,
    qrPayload
  };
});

/**
 * FEATURE ONE: QR Code-Based Safe Item Handover
 * Verifies QR handover token atomically and updates claim & report status to Returned.
 */
exports.completeHandover = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Sign in before completing a handover.");
  }

  const rawClaimId = request.data && request.data.claimId;
  const rawToken = request.data && request.data.token;
  const qrString = request.data && request.data.qrPayload;

  let claimId = typeof rawClaimId === "string" ? rawClaimId.trim() : null;
  let token = typeof rawToken === "string" ? rawToken.trim() : null;

  if (qrString && (!claimId || !token)) {
    const parsed = parseQrPayload(qrString);
    if (parsed) {
      claimId = parsed.claimId;
      token = parsed.token;
    }
  }

  if (!claimId || !token) {
    throw new HttpsError("invalid-argument", "Valid claimId and token are required for verification.");
  }

  const scannerUid = request.auth.uid;
  const isAdmin = request.auth.token && request.auth.token.admin === true;
  const db = admin.firestore();
  const claimRef = db.collection("claims").doc(claimId);
  const handoverRef = claimRef.collection("private").doc("handover");

  let reportIdToUpdate = null;
  let reportNameToNotify = null;
  let claimantUidToNotify = null;
  let finderUidToNotify = null;

  await db.runTransaction(async (transaction) => {
    const [claimDoc, handoverDoc] = await Promise.all([
      transaction.get(claimRef),
      transaction.get(handoverRef)
    ]);

    if (!claimDoc.exists) {
      throw new HttpsError("not-found", "Claim does not exist.");
    }
    const claim = claimDoc.data();
    if (claim.status !== "Approved") {
      throw new HttpsError("failed-precondition", `Claim cannot be completed because status is "${claim.status}".`);
    }

    if (!isAdmin && scannerUid !== claim.claimantId && scannerUid !== claim.reportOwnerId) {
      throw new HttpsError("permission-denied", "You are not authorized to complete this handover.");
    }

    if (!handoverDoc.exists) {
      throw new HttpsError("not-found", "No handover code has been generated for this claim.");
    }
    const handover = handoverDoc.data();
    if (handover.status === "used" || handover.usedAt != null) {
      throw new HttpsError("failed-precondition", "This handover code has already been used.");
    }
    if (handover.token !== token) {
      throw new HttpsError("invalid-argument", "Invalid handover token provided.");
    }
    if (isExpired(handover.expiresAt)) {
      throw new HttpsError("deadline-exceeded", "This handover code has expired. Please ask the sender to generate a new QR code.");
    }

    // Handover scanner should be the receiving party (different from generator), unless admin
    if (!isAdmin && handover.generatedBy === scannerUid) {
      throw new HttpsError("failed-precondition", "The receiving party must scan the QR code. You cannot verify your own QR code.");
    }

    const reportRef = db.collection("reports").doc(claim.reportId);
    const reportDoc = await transaction.get(reportRef);
    if (!reportDoc.exists) {
      throw new HttpsError("not-found", "Associated report does not exist.");
    }
    const report = reportDoc.data();
    if (report.status !== "active") {
      throw new HttpsError("failed-precondition", `Report cannot be returned because status is "${report.status}".`);
    }

    // Atomic updates
    transaction.update(handoverRef, {
      status: "used",
      usedAt: admin.firestore.FieldValue.serverTimestamp(),
      usedBy: scannerUid
    });

    transaction.update(claimRef, {
      status: "Returned",
      returnedAt: admin.firestore.FieldValue.serverTimestamp(),
      returnedBy: scannerUid,
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });

    transaction.update(reportRef, {
      status: "returned",
      returnedAt: admin.firestore.FieldValue.serverTimestamp(),
      updatedAt: admin.firestore.FieldValue.serverTimestamp()
    });

    const auditRef = db.collection("handover_audit").doc();
    transaction.set(auditRef, {
      claimId,
      reportId: claim.reportId,
      tokenHash: hashAnswer(token, "audit"),
      generatedBy: handover.generatedBy,
      scannedBy: scannerUid,
      completedAt: admin.firestore.FieldValue.serverTimestamp()
    });

    reportIdToUpdate = claim.reportId;
    reportNameToNotify = claim.reportName || report.itemName || "Item";
    claimantUidToNotify = claim.claimantId;
    finderUidToNotify = claim.reportOwnerId;
  });

  // Notify both parties
  try {
    const notifyUids = new Set([claimantUidToNotify, finderUidToNotify].filter(Boolean));
    for (const uid of notifyUids) {
      await sendUserNotification(
        uid,
        `handover-${claimId}-${uid}`,
        buildInboxNotification(
          uid,
          "claim",
          "Item Handover Complete!",
          `Handover for "${reportNameToNotify}" was successfully verified. The item is now marked as Returned.`,
          claimId
        )
      );
    }
  } catch (notifyErr) {
    logger.warn("Could not dispatch handover notifications.", { claimId, notifyErr });
  }

  return {
    success: true,
    claimId,
    reportId: reportIdToUpdate,
    message: "Handover verified and completed successfully! The item has been marked as Returned."
  };
});

/**
 * FEATURE TWO: Proof of Ownership Verification
 * Sets private verification question and securely hashed answer for a report.
 */
exports.setReportVerificationQuestion = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Sign in to configure verification questions.");
  }
  const reportId = request.data && request.data.reportId;
  const question = request.data && request.data.question;
  const answer = request.data && request.data.answer;

  if (typeof reportId !== "string" || !reportId.trim()) {
    throw new HttpsError("invalid-argument", "A valid reportId is required.");
  }
  if (typeof question !== "string" || !question.trim() || question.length > 200) {
    throw new HttpsError("invalid-argument", "Verification question must be 1 to 200 characters.");
  }
  if (typeof answer !== "string" || !answer.trim() || answer.length > 200) {
    throw new HttpsError("invalid-argument", "Verification answer must be 1 to 200 characters.");
  }

  const db = admin.firestore();
  const reportRef = db.collection("reports").doc(reportId.trim());
  const reportDoc = await reportRef.get();
  if (!reportDoc.exists) {
    throw new HttpsError("not-found", "Report not found.");
  }
  const report = reportDoc.data();
  if (report.userId !== request.auth.uid && (!request.auth.token || !request.auth.token.admin)) {
    throw new HttpsError("permission-denied", "Only the report owner can set verification questions.");
  }

  const salt = generateSalt(16);
  const normalized = normalizeAnswer(answer);
  const answerHash = hashAnswer(normalized, salt);

  const verificationRef = reportRef.collection("private").doc("verification");
  await verificationRef.set({
    hasQuestion: true,
    question: question.trim(),
    answerHash,
    salt,
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  });

  await reportRef.update({
    hasVerificationQuestion: true,
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  });

  return { success: true };
});

/**
 * FEATURE TWO: Proof of Ownership Verification
 * Retrieves verification prompt (question only, never answer) for a claimant.
 */
exports.getClaimVerificationPrompt = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Sign in before submitting a claim.");
  }
  const reportId = request.data && request.data.reportId;
  if (typeof reportId !== "string" || !reportId.trim()) {
    throw new HttpsError("invalid-argument", "Valid reportId required.");
  }

  const db = admin.firestore();
  const reportRef = db.collection("reports").doc(reportId.trim());
  const reportDoc = await reportRef.get();
  if (!reportDoc.exists) {
    throw new HttpsError("not-found", "Report not found.");
  }

  const verificationDoc = await reportRef.collection("private").doc("verification").get();
  if (!verificationDoc.exists || !verificationDoc.get("hasQuestion")) {
    return { hasQuestion: false };
  }

  return {
    hasQuestion: true,
    question: verificationDoc.get("question")
  };
});

/**
 * FEATURE TWO: Proof of Ownership Verification
 * Verifies answer, checks attempt limits, records optional proof photo, and creates claim.
 */
exports.verifyAndSubmitClaim = onCall(async (request) => {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Sign in to submit a claim.");
  }

  const claimantId = request.auth.uid;
  const reportId = request.data && request.data.reportId;
  const verificationInfo = request.data && request.data.verificationInfo;
  const answerAttempt = request.data && request.data.answer;
  const proofPhotoUrl = request.data && request.data.proofPhotoUrl;
  const proofPhotoPublicId = request.data && request.data.proofPhotoPublicId;

  if (typeof reportId !== "string" || !reportId.trim()) {
    throw new HttpsError("invalid-argument", "A valid reportId is required.");
  }
  if (typeof verificationInfo !== "string" || !verificationInfo.trim() || verificationInfo.length > 4000) {
    throw new HttpsError("invalid-argument", "Verification details must be between 1 and 4,000 characters.");
  }

  const db = admin.firestore();
  const reportRef = db.collection("reports").doc(reportId.trim());
  const reportDoc = await reportRef.get();
  if (!reportDoc.exists) {
    throw new HttpsError("not-found", "Report not found.");
  }
  const report = reportDoc.data();
  if (report.type !== "found") {
    throw new HttpsError("failed-precondition", "Claims can only be filed against found reports.");
  }
  if (report.status !== "active") {
    throw new HttpsError("failed-precondition", "Claims cannot be filed on inactive or resolved reports.");
  }
  if (report.userId === claimantId) {
    throw new HttpsError("failed-precondition", "You cannot submit a claim on your own report.");
  }

  // Rate limiting / brute-force protection: Max 3 claims per claimant per report
  const existingClaims = await db.collection("claims")
    .where("reportId", "==", reportId.trim())
    .where("claimantId", "==", claimantId)
    .get();

  if (existingClaims.size >= 3) {
    throw new HttpsError("resource-exhausted", "Maximum claim attempts reached for this item. Contact support if you need assistance.");
  }

  // Check if report has a verification question
  const verificationDoc = await reportRef.collection("private").doc("verification").get();
  let verificationStatus = "NOT_CONFIGURED";
  let verificationPassed = null;
  let questionText = null;

  if (verificationDoc.exists && verificationDoc.get("hasQuestion")) {
    questionText = verificationDoc.get("question");
    const storedHash = verificationDoc.get("answerHash");
    const salt = verificationDoc.get("salt");

    if (answerAttempt && typeof answerAttempt === "string" && answerAttempt.trim()) {
      const isCorrect = verifyAnswer(answerAttempt, storedHash, salt);
      verificationPassed = isCorrect;
      verificationStatus = isCorrect ? "PASSED" : "FAILED";
    } else {
      verificationPassed = false;
      verificationStatus = "FAILED";
    }
  }

  const claimRef = db.collection("claims").doc();
  const claimId = claimRef.id;

  const claimData = {
    reportId: reportId.trim(),
    reportName: report.itemName || "Item",
    claimantId,
    reportOwnerId: report.userId,
    status: "Pending",
    hasVerificationQuestion: questionText != null,
    verificationPassed,
    createdAt: admin.firestore.FieldValue.serverTimestamp(),
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  };

  const privateData = {
    verificationInfo: verificationInfo.trim(),
    verificationQuestion: questionText || null,
    verificationStatus,
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  };

  if (proofPhotoUrl && typeof proofPhotoUrl === "string") {
    privateData.proofPhotoUrl = proofPhotoUrl.trim();
    if (proofPhotoPublicId && typeof proofPhotoPublicId === "string") {
      privateData.proofPhotoPublicId = proofPhotoPublicId.trim();
    }
  }

  const batch = db.batch();
  batch.set(claimRef, claimData);
  batch.set(claimRef.collection("private").doc("verification"), privateData);
  await batch.commit();

  return {
    success: true,
    claimId,
    status: "Pending",
    verificationStatus,
    verificationPassed
  };
});

/**
 * FEATURE THREE: Location-Based Notifications with a 2 KM Radius
 * Checks active reports against opted-in users and sends 2 km radius notifications.
 */
exports.notifyNearbyUsersOnReportCreated = onDocumentWritten(
  "reports/{reportId}",
  async (event) => {
    const reportAfter = event.data && event.data.after;
    if (!reportAfter || !reportAfter.exists) {
      return;
    }
    const report = reportAfter.data();
    if (report.status !== "active") {
      return;
    }

    const reportBefore = event.data && event.data.before;
    if (reportBefore && reportBefore.exists && reportBefore.get("status") === "active") {
      // Don't re-notify on non-status updates if already active
      return;
    }

    const reportId = event.params.reportId;
    let coords = null;
    if (typeof report.latitude === "number" && typeof report.longitude === "number") {
      coords = { latitude: report.latitude, longitude: report.longitude };
    } else if (typeof report.geoLat === "number" && typeof report.geoLng === "number") {
      coords = { latitude: report.geoLat, longitude: report.geoLng };
    } else {
      coords = extractCoordinates(report.location) || extractCoordinates(report.currentLocation);
    }

    if (!coords) {
      return;
    }

    const db = admin.firestore();
    // Query users with nearby notifications enabled
    const settingsSnapshot = await db.collectionGroup("settings")
      .where("nearbyEnabled", "==", true)
      .get();

    if (settingsSnapshot.empty) {
      return;
    }

    const notificationsToSend = [];
    for (const doc of settingsSnapshot.docs) {
      const setting = doc.data();
      const targetUserId = setting.userId || (doc.ref.parent && doc.ref.parent.parent && doc.ref.parent.parent.id);
      if (!targetUserId || targetUserId === report.userId) {
        continue; // Do not notify author
      }

      const alertLat = typeof setting.latitude === "number" ? setting.latitude : setting.geoLat;
      const alertLon = typeof setting.longitude === "number" ? setting.longitude : setting.geoLng;
      if (typeof alertLat !== "number" || typeof alertLon !== "number") {
        continue;
      }

      const radiusKm = typeof setting.radiusKm === "number" && setting.radiusKm > 0
        ? setting.radiusKm
        : 2.0;

      const distance = haversineDistanceKm(coords.latitude, coords.longitude, alertLat, alertLon);
      if (distance <= radiusKm) {
        const roundedDist = Math.round(distance * 10) / 10;
        const notificationId = `nearby-${reportId}-${targetUserId}`;
        const itemType = report.type === "lost" ? "lost" : "found";
        const title = `Nearby ${itemType} item reported`;
        const body = `"${report.itemName}" was reported ${roundedDist} km from your alert location.`;

        notificationsToSend.push(
          sendUserNotification(
            targetUserId,
            notificationId,
            buildInboxNotification(
              targetUserId,
              "nearby",
              title,
              body,
              { reportId }
            )
          )
        );
      }
    }

    await Promise.allSettled(notificationsToSend);
  }
);
