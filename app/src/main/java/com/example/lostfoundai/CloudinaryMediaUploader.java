package com.example.lostfoundai;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.google.firebase.auth.FirebaseAuth;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.functions.FirebaseFunctions;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class CloudinaryMediaUploader {

    interface Listener {
        void onProgress(long uploadedBytes, long totalBytes);

        void onSuccess(MediaUploadResult result);

        void onFailure(Exception error);
    }

    static final class MediaUploadResult {
        final String secureUrl;
        final String publicId;
        final String mediaType;

        MediaUploadResult(String secureUrl, String publicId, String mediaType) {
            this.secureUrl = secureUrl;
            this.publicId = publicId;
            this.mediaType = mediaType;
        }
    }

    private static final String CLOUD_NAME = "dtbcar6yu";
    private static final String IMAGE_PRESET = "lostfoundai-images-unsigned";
    private static final String VIDEO_PRESET = "lostfoundai-videos-unsigned";
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final long MAX_VIDEO_BYTES = 50L * 1024 * 1024;
    private static final ExecutorService UPLOAD_EXECUTOR =
            Executors.newFixedThreadPool(2);

    private final Context appContext;

    CloudinaryMediaUploader(Context context) {
        appContext = context.getApplicationContext();
    }

    void upload(Uri uri, String reportId, String mediaType, Listener listener) {
        UPLOAD_EXECUTOR.execute(
                () -> uploadToCloudinary(uri, reportId, mediaType, listener)
        );
    }

    private void uploadToCloudinary(
            Uri uri,
            String reportId,
            String mediaType,
            Listener listener
    ) {
        try {
            ContentResolver resolver = appContext.getContentResolver();
            long fileSize = getFileSize(resolver, uri);
            long maxBytes = "image".equals(mediaType)
                    ? MAX_IMAGE_BYTES
                    : MAX_VIDEO_BYTES;
            if (fileSize <= 0 || fileSize > maxBytes) {
                throw new IOException("The selected file is empty or exceeds the upload limit.");
            }

            String mimeType = resolver.getType(uri);
            String fileName = getFileName(resolver, uri);
            validateFile(mimeType, fileName, mediaType);

            if (!"image".equals(mediaType) && !"video".equals(mediaType)) {
                throw new IOException("The selected media type is not supported.");
            }
            String uid = FirebaseAuth.getInstance().getUid();
            if (uid == null || !reportId.matches("[A-Za-z0-9_-]{1,128}")) {
                throw new IOException("Sign in before uploading report media.");
            }

            Map<String, String> fields = new HashMap<>();
            String publicId;
            URL endpoint;
            boolean signedBackendEnabled = appContext.getResources().getBoolean(
                    R.bool.use_signed_cloudinary_backend
            );
            if (signedBackendEnabled) {
                SignedUploadAuthorization authorization =
                        requestSignedUploadAuthorization(reportId, mediaType);
                fields.putAll(authorization.fields);
                publicId = authorization.publicId;
                endpoint = authorization.endpoint;
            } else {
                fields.put(
                        "upload_preset",
                        "image".equals(mediaType) ? IMAGE_PRESET : VIDEO_PRESET
                );
                publicId = "lostfoundai/" + uid + "/" + reportId + "/"
                        + UUID.randomUUID().toString().replace("-", "");
                fields.put("public_id", publicId);
                String uploadUrl = "https://api.cloudinary.com/v1_1/"
                        + CLOUD_NAME + "/" + mediaType + "/upload";
                endpoint = new URL(uploadUrl);
            }
            if (!"https".equalsIgnoreCase(endpoint.getProtocol())
                    || !"api.cloudinary.com".equalsIgnoreCase(endpoint.getHost())
                    || !endpoint.getPath().equals(
                            "/v1_1/" + CLOUD_NAME + "/" + mediaType + "/upload"
                    )) {
                throw new IOException("The upload endpoint is not a trusted HTTPS Cloudinary URL.");
            }

            JSONObject uploadResponse = postMultipart(
                    endpoint,
                    uri,
                    fileName,
                    mimeType,
                    fields,
                    fileSize,
                    listener
            );
            String responsePublicId = requireString(
                    uploadResponse.optString("public_id"),
                    "public_id"
            );
            String responseMediaType = requireString(
                    uploadResponse.optString("resource_type"),
                    "resource_type"
            );
            String secureUrl = requireString(
                    uploadResponse.optString("secure_url"),
                    "secure_url"
            );
            long uploadedBytes = uploadResponse.optLong("bytes", -1);
            String uploadedFormat = uploadResponse.optString("format")
                    .toLowerCase(Locale.ROOT);
            URL deliveryUrl = new URL(secureUrl);
            String expectedPath = "/" + CLOUD_NAME + "/" + mediaType + "/upload/";
            if (!publicId.equals(responsePublicId)
                    || !mediaType.equals(responseMediaType)
                    || uploadedBytes <= 0
                    || uploadedBytes > maxBytes
                    || !allowedFormats(mediaType).contains(uploadedFormat)
                    || !"https".equalsIgnoreCase(deliveryUrl.getProtocol())
                    || !"res.cloudinary.com".equalsIgnoreCase(deliveryUrl.getHost())
                    || !deliveryUrl.getPath().startsWith(expectedPath)) {
                throw new IOException("Cloudinary returned an unexpected media asset.");
            }
            if (signedBackendEnabled) {
                finalizeSignedUpload(
                        reportId,
                        publicId,
                        mediaType,
                        secureUrl
                );
            }
            listener.onSuccess(
                    new MediaUploadResult(secureUrl, publicId, mediaType)
            );
        } catch (Exception error) {
            listener.onFailure(error);
        }
    }

    private SignedUploadAuthorization requestSignedUploadAuthorization(
            String reportId,
            String mediaType
    ) throws Exception {
        Map<String, Object> request = new HashMap<>();
        boolean profileUpload = "profile".equals(reportId);
        request.put("scope", profileUpload ? "profile" : "report");
        if (!profileUpload) {
            request.put("reportId", reportId);
        }
        request.put("mediaType", mediaType);
        Object responseData = Tasks.await(
                FirebaseFunctions.getInstance("us-central1")
                        .getHttpsCallable("createCloudinaryUploadSignature")
                        .call(request)
        ).getData();
        if (!(responseData instanceof Map)) {
            throw new IOException("The signed upload service returned an invalid response.");
        }

        Map<?, ?> response = (Map<?, ?>) responseData;
        if (!CLOUD_NAME.equals(response.get("cloudName"))
                || !mediaType.equals(response.get("mediaType"))
                || !(profileUpload ? "profile" : "report").equals(response.get("scope"))) {
            throw new IOException("The signed upload service returned an unexpected destination.");
        }
        String uploadUrl = requireString(response.get("uploadUrl"), "uploadUrl");
        URL endpoint = new URL(uploadUrl);
        Object rawParameters = response.get("parameters");
        if (!(rawParameters instanceof Map)) {
            throw new IOException("The signed upload service omitted upload parameters.");
        }

        Map<String, String> fields = new HashMap<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) rawParameters).entrySet()) {
            if (!(entry.getKey() instanceof String) || entry.getValue() == null) {
                throw new IOException("The signed upload parameters are invalid.");
            }
            fields.put((String) entry.getKey(), String.valueOf(entry.getValue()));
        }
        String publicId = requireString(fields.get("public_id"), "public_id");
        String expectedPrefix = "lostfoundai/"
                + FirebaseAuth.getInstance().getUid() + "/"
                + (profileUpload ? "profile/" : reportId + "/");
        if (!publicId.startsWith(expectedPrefix)) {
            throw new IOException("The signed upload service returned an invalid media ID.");
        }
        fields.put("api_key", requireString(response.get("apiKey"), "apiKey"));
        fields.put("signature", requireString(response.get("signature"), "signature"));
        return new SignedUploadAuthorization(endpoint, publicId, fields);
    }

    private void finalizeSignedUpload(
            String reportId,
            String publicId,
            String mediaType,
            String secureUrl
    ) throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("reportId", reportId);
        request.put("scope", "profile".equals(reportId) ? "profile" : "report");
        if ("profile".equals(reportId)) {
            request.remove("reportId");
        }
        request.put("publicId", publicId);
        request.put("mediaType", mediaType);
        Object responseData = Tasks.await(
                FirebaseFunctions.getInstance("us-central1")
                        .getHttpsCallable("finalizeCloudinaryReportMedia")
                        .call(request)
        ).getData();
        if (!(responseData instanceof Map)) {
            throw new IOException("The media verification service returned an invalid response.");
        }
        Map<?, ?> response = (Map<?, ?>) responseData;
        if (!publicId.equals(response.get("publicId"))
                || !mediaType.equals(response.get("mediaType"))
                || !secureUrl.equals(response.get("secureUrl"))) {
            throw new IOException("The uploaded media did not pass server verification.");
        }
    }

    private static final class SignedUploadAuthorization {
        final URL endpoint;
        final String publicId;
        final Map<String, String> fields;

        SignedUploadAuthorization(
                URL endpoint,
                String publicId,
                Map<String, String> fields
        ) {
            this.endpoint = endpoint;
            this.publicId = publicId;
            this.fields = fields;
        }
    }

    private JSONObject postMultipart(
            URL endpoint,
            Uri uri,
            String fileName,
            String mimeType,
            Map<String, String> fields,
            long fileSize,
            Listener listener
    ) throws IOException, JSONException {
        String boundary = "LostFoundAI-" + UUID.randomUUID();
        byte[] fileHeader = (
                "--" + boundary + "\r\n"
                        + "Content-Disposition: form-data; name=\"file\"; filename=\""
                        + sanitizeFileName(fileName) + "\"\r\n"
                        + "Content-Type: " + mimeType + "\r\n\r\n"
        ).getBytes(StandardCharsets.UTF_8);
        byte[] finalBoundary = ("\r\n--" + boundary + "--\r\n")
                .getBytes(StandardCharsets.UTF_8);

        List<byte[]> fieldParts = new ArrayList<>();
        long contentLength = fileHeader.length + fileSize + finalBoundary.length;
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            byte[] part = (
                    "--" + boundary + "\r\n"
                            + "Content-Disposition: form-data; name=\""
                            + entry.getKey() + "\"\r\n\r\n"
                            + entry.getValue() + "\r\n"
            ).getBytes(StandardCharsets.UTF_8);
            fieldParts.add(part);
            contentLength += part.length;
        }

        HttpURLConnection connection =
                (HttpURLConnection) endpoint.openConnection();
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setUseCaches(false);
        connection.setConnectTimeout(30_000);
        connection.setReadTimeout(120_000);
        connection.setRequestProperty(
                "Content-Type",
                "multipart/form-data; boundary=" + boundary
        );
        connection.setFixedLengthStreamingMode(contentLength);

        try {
            try (OutputStream output = connection.getOutputStream();
                 InputStream input = appContext.getContentResolver().openInputStream(uri)) {
                if (input == null) {
                    throw new IOException("Could not open the selected media file.");
                }
                for (byte[] part : fieldParts) {
                    output.write(part);
                }
                output.write(fileHeader);

                byte[] buffer = new byte[32 * 1024];
                long uploaded = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    uploaded += count;
                    listener.onProgress(uploaded, fileSize);
                }
                if (uploaded != fileSize) {
                    throw new IOException("The selected media file changed during upload.");
                }
                output.write(finalBoundary);
                output.flush();
            }

            int responseCode = connection.getResponseCode();
            InputStream responseStream = responseCode >= 200 && responseCode < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String responseBody = readFully(responseStream);
            if (responseBody.isEmpty()) {
                throw new IOException(
                        "Cloudinary returned an empty response (HTTP "
                                + responseCode + ")."
                );
            }
            JSONObject response = new JSONObject(responseBody);
            if (responseCode < 200 || responseCode >= 300) {
                JSONObject error = response.optJSONObject("error");
                String message = error == null
                        ? "Cloudinary upload failed."
                        : error.optString("message", "Cloudinary upload failed.");
                throw new IOException(message);
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private void validateFile(
            String mimeType,
            String fileName,
            String mediaType
    ) throws IOException {
        if (mimeType == null
                || !("image".equals(mediaType) && mimeType.startsWith("image/"))
                && !("video".equals(mediaType) && mimeType.startsWith("video/"))) {
            throw new IOException("The selected file type does not match the report media type.");
        }

        Map<String, String> mimeExtensions = new HashMap<>();
        mimeExtensions.put("image/jpeg", "jpeg");
        mimeExtensions.put("image/png", "png");
        mimeExtensions.put("image/webp", "webp");
        mimeExtensions.put("video/mp4", "mp4");
        mimeExtensions.put("video/quicktime", "mov");
        if (!mimeExtensions.containsKey(mimeType.toLowerCase(Locale.ROOT))) {
            throw new IOException("This image or video format is not supported.");
        }

        List<String> allowedFormats = allowedFormats(mediaType);
        String expectedFormat = mimeExtensions.get(mimeType.toLowerCase(Locale.ROOT));
        String fileExtension = extension(fileName);
        if (!allowedFormats.contains(expectedFormat)
                && !("jpeg".equals(expectedFormat) && allowedFormats.contains("jpg"))) {
            throw new IOException("This image or video format is not allowed.");
        }
        if (!fileExtension.isEmpty()
                && !allowedFormats.contains(fileExtension)
                && !("jpeg".equals(fileExtension) && allowedFormats.contains("jpg"))) {
            throw new IOException("The selected file extension is not allowed.");
        }

    }

    private List<String> allowedFormats(String mediaType) {
        List<String> formats = new ArrayList<>();
        if ("image".equals(mediaType)) {
            formats.add("jpg");
            formats.add("jpeg");
            formats.add("png");
            formats.add("webp");
        } else {
            formats.add("mp4");
            formats.add("mov");
        }
        return formats;
    }

    private long getFileSize(ContentResolver resolver, Uri uri) throws IOException {
        try (Cursor cursor = resolver.query(
                uri,
                new String[]{OpenableColumns.SIZE},
                null,
                null,
                null
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                    return cursor.getLong(sizeColumn);
                }
            }
        }
        throw new IOException("Could not determine the selected file size.");
    }

    private String getFileName(ContentResolver resolver, Uri uri) {
        try (Cursor cursor = resolver.query(
                uri,
                new String[]{OpenableColumns.DISPLAY_NAME},
                null,
                null,
                null
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameColumn >= 0 && !cursor.isNull(nameColumn)) {
                    return cursor.getString(nameColumn);
                }
            }
        }
        return "upload";
    }

    private String readFully(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        try (InputStream stream = input;
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private String requireString(Object value, String field) throws IOException {
        if (!(value instanceof String) || ((String) value).trim().isEmpty()) {
            throw new IOException("The upload service omitted " + field + ".");
        }
        return (String) value;
    }

    private String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String sanitizeFileName(String fileName) {
        return fileName.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
