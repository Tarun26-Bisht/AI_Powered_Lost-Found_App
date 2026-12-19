const test = require("node:test");
const assert = require("node:assert/strict");
const {
  createUploadParameters,
  getMediaSettings,
  isOwnedPublicId,
  isOwnedProfilePublicId,
  isValidReportId,
  validateCloudinaryResource
} = require("../src/mediaConfig");

test("supports only the configured image and video types", () => {
  assert.deepEqual(getMediaSettings("image").allowedFormats, [
    "jpg", "jpeg", "png", "webp"
  ]);
  assert.deepEqual(getMediaSettings("video").allowedFormats, ["mp4", "mov"]);
  assert.throws(() => getMediaSettings("raw"), /Unsupported media type/);
});

test("upload signatures are bound to an owner's report and signed preset", () => {
  const parameters = createUploadParameters(
    "user-1",
    "report_1",
    "image",
    "restricted-images",
    1763380000,
    "lostfoundai/user-1/report_1/asset-id"
  );
  assert.deepEqual(parameters, {
    public_id: "lostfoundai/user-1/report_1/asset-id",
    timestamp: 1763380000,
    upload_preset: "restricted-images"
  });
});

test("rejects unsafe IDs, missing presets, and cross-user public IDs", () => {
  assert.equal(isValidReportId("../other-user"), false);
  assert.throws(
    () => createUploadParameters(
      "user-1",
      "report_1",
      "video",
      "",
      1763380000,
      "lostfoundai/user-1/report_1/asset-id"
    ),
    /preset is required/
  );
  assert.equal(
    isOwnedPublicId("user-1", "report_1", "lostfoundai/user-2/report_1/asset"),
    false
  );
  assert.equal(
    isOwnedProfilePublicId("user-1", `lostfoundai/user-1/profile/${"a".repeat(32)}`),
    true
  );
  assert.equal(
    isOwnedProfilePublicId("user-1", `lostfoundai/user-2/profile/${"a".repeat(32)}`),
    false
  );
});

test("validates Cloudinary's canonical URL, resource type, format, and size", () => {
  const verified = validateCloudinaryResource("image", {
    resource_type: "image",
    format: "webp",
    bytes: 1200,
    secure_url: "https://res.cloudinary.com/dtbcar6yu/image/upload/item.webp"
  }, "dtbcar6yu");

  assert.equal(verified.secureUrl, "https://res.cloudinary.com/dtbcar6yu/image/upload/item.webp");
  assert.throws(() => validateCloudinaryResource("video", {
    resource_type: "video",
    format: "webm",
    bytes: 1200,
    secure_url: "https://res.cloudinary.com/dtbcar6yu/video/upload/item.webm"
  }, "dtbcar6yu"), /media restrictions/);
  assert.throws(() => validateCloudinaryResource("image", {
    resource_type: "image",
    format: "jpg",
    bytes: 10 * 1024 * 1024 + 1,
    secure_url: "https://res.cloudinary.com/dtbcar6yu/image/upload/item.jpg"
  }, "dtbcar6yu"), /media restrictions/);
  assert.throws(() => validateCloudinaryResource("image", {
    resource_type: "image",
    format: "jpg",
    bytes: 1200,
    secure_url: "https://example.test/item.jpg"
  }, "dtbcar6yu"), /unexpected media URL/);
});
