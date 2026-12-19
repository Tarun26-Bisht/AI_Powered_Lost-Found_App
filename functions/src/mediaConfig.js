const MEDIA_TYPES = Object.freeze({
  image: Object.freeze({
    maxBytes: 10 * 1024 * 1024,
    allowedFormats: Object.freeze(["jpg", "jpeg", "png", "webp"])
  }),
  video: Object.freeze({
    maxBytes: 50 * 1024 * 1024,
    allowedFormats: Object.freeze(["mp4", "mov"])
  })
});

function isValidReportId(reportId) {
  return typeof reportId === "string"
    && /^[A-Za-z0-9_-]{1,128}$/.test(reportId);
}

function getMediaSettings(mediaType) {
  const settings = MEDIA_TYPES[mediaType];
  if (!settings) {
    throw new Error("Unsupported media type.");
  }
  return settings;
}

function createUploadParameters(uid, reportId, mediaType, preset, timestamp, publicId) {
  if (typeof uid !== "string" || uid.length === 0 || !isValidReportId(reportId)) {
    throw new Error("Invalid upload owner or report.");
  }
  if (typeof preset !== "string" || preset.trim().length === 0) {
    throw new Error("A restricted signed Cloudinary upload preset is required.");
  }
  if (!Number.isInteger(timestamp) || timestamp <= 0) {
    throw new Error("Invalid upload timestamp.");
  }
  if (typeof publicId !== "string"
      || !publicId.startsWith(`lostfoundai/${uid}/${reportId}/`)) {
    throw new Error("Invalid upload public ID.");
  }

  getMediaSettings(mediaType);
  return {
    public_id: publicId,
    timestamp,
    upload_preset: preset
  };
}

function isOwnedPublicId(uid, reportId, publicId) {
  return typeof uid === "string"
    && isValidReportId(reportId)
    && typeof publicId === "string"
    && publicId.startsWith(`lostfoundai/${uid}/${reportId}/`);
}

function isOwnedProfilePublicId(uid, publicId) {
  return typeof uid === "string"
    && typeof publicId === "string"
    && new RegExp(`^lostfoundai/${escapeRegExp(uid)}/profile/[a-f0-9]{32}$`)
      .test(publicId);
}

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

function validateCloudinaryResource(mediaType, resource, cloudName) {
  const settings = getMediaSettings(mediaType);
  if (!resource
      || resource.resource_type !== mediaType
      || !settings.allowedFormats.includes(
        String(resource.format || "").toLowerCase()
      )
      || !Number.isInteger(resource.bytes)
      || resource.bytes <= 0
      || resource.bytes > settings.maxBytes
      || typeof resource.secure_url !== "string") {
    throw new Error("Uploaded asset does not meet the media restrictions.");
  }

  let url;
  try {
    url = new URL(resource.secure_url);
  } catch (error) {
    throw new Error("Cloudinary returned an invalid secure URL.");
  }
  if (url.protocol !== "https:"
      || url.hostname !== "res.cloudinary.com"
      || !url.pathname.startsWith(`/${cloudName}/`)) {
    throw new Error("Cloudinary returned an unexpected media URL.");
  }

  return {
    secureUrl: url.toString(),
    format: String(resource.format).toLowerCase(),
    bytes: resource.bytes
  };
}

module.exports = {
  createUploadParameters,
  getMediaSettings,
  isOwnedPublicId,
  isOwnedProfilePublicId,
  isValidReportId,
  validateCloudinaryResource
};
