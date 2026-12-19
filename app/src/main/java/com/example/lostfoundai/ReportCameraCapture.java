package com.example.lostfoundai;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;

final class ReportCameraCapture {

    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    private static final String DIRECTORY_NAME = "camera";
    private static final String FILE_PREFIX = "report_capture_";
    private static final String FILE_AUTHORITY_SUFFIX = ".fileprovider";
    private static final String TAG = "ReportCameraCapture";

    private ReportCameraCapture() {
    }

    static Uri createOutputUri(Context context) throws IOException {
        File directory = new File(context.getCacheDir(), DIRECTORY_NAME);
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Could not prepare secure storage for the camera photo.");
        }
        File photo = File.createTempFile(FILE_PREFIX, ".jpg", directory);
        return FileProvider.getUriForFile(
                context,
                context.getPackageName() + FILE_AUTHORITY_SUFFIX,
                photo
        );
    }

    static long getSizeBytes(Context context, Uri uri) throws IOException {
        File photo = getCaptureFile(context, uri);
        return photo.isFile() ? photo.length() : 0;
    }

    static void delete(Context context, Uri uri) {
        if (uri == null) {
            return;
        }
        try {
            File photo = getCaptureFile(context, uri);
            if (photo.exists() && !photo.delete()) {
                Log.w(TAG, "Could not delete a temporary camera capture.");
            }
        } catch (IOException error) {
            Log.w(TAG, "Could not resolve a temporary camera capture for cleanup.", error);
        }
    }

    private static File getCaptureFile(Context context, Uri uri) throws IOException {
        String expectedAuthority = context.getPackageName() + FILE_AUTHORITY_SUFFIX;
        String fileName = uri == null ? null : uri.getLastPathSegment();
        if (uri == null
                || !"content".equals(uri.getScheme())
                || !expectedAuthority.equals(uri.getAuthority())
                || fileName == null
                || !fileName.startsWith(FILE_PREFIX)
                || !fileName.endsWith(".jpg")) {
            throw new IOException("The camera returned an unexpected photo location.");
        }
        return new File(
                new File(context.getCacheDir(), DIRECTORY_NAME),
                fileName
        );
    }
}
