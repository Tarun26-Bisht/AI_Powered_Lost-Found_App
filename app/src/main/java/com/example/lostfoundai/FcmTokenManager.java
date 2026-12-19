package com.example.lostfoundai;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

final class FcmTokenManager {

    private static final String TAG = "FcmTokenManager";
    private static final String PREFERENCES = "notification_registration";
    private static final String TOKEN_KEY = "token";
    private static final String UID_KEY = "uid";

    private FcmTokenManager() {
    }

    static void register(Context context) {
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(token -> saveToken(context, token))
                .addOnFailureListener(error ->
                        Log.e(TAG, "Could not obtain an FCM registration token.", error));
    }

    static void saveToken(Context context, String token) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null || token == null || token.trim().isEmpty()) {
            return;
        }

        SharedPreferences preferences = context.getSharedPreferences(
                PREFERENCES,
                Context.MODE_PRIVATE
        );
        String previousToken = preferences.getString(TOKEN_KEY, null);
        String previousUid = preferences.getString(UID_KEY, null);
        if (uid.equals(previousUid) && token.equals(previousToken)) {
            return;
        }
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        if (uid.equals(previousUid)
                && previousToken != null
                && !previousToken.equals(token)) {
            db.collection("users")
                    .document(uid)
                    .collection("fcmTokens")
                    .document(tokenDocumentId(previousToken))
                    .delete()
                    .addOnFailureListener(error ->
                            Log.w(TAG, "Could not remove the previous FCM token.", error));
        }

        Map<String, Object> registration = new HashMap<>();
        registration.put("token", token);
        registration.put("platform", "android");
        registration.put("updatedAt", FieldValue.serverTimestamp());
        db.collection("users")
                .document(uid)
                .collection("fcmTokens")
                .document(tokenDocumentId(token))
                .set(registration, SetOptions.merge())
                .addOnSuccessListener(unused -> preferences.edit()
                        .putString(TOKEN_KEY, token)
                        .putString(UID_KEY, uid)
                        .apply())
                .addOnFailureListener(error ->
                        Log.e(TAG, "Could not save the FCM token securely.", error));
    }

    static void removeCurrentUserToken(Context context, Completion completion) {
        String uid = FirebaseAuth.getInstance().getUid();
        SharedPreferences preferences = context.getSharedPreferences(
                PREFERENCES,
                Context.MODE_PRIVATE
        );
        String token = preferences.getString(TOKEN_KEY, null);
        String tokenUid = preferences.getString(UID_KEY, null);
        if (uid == null || token == null || !uid.equals(tokenUid)) {
            completion.onComplete(null);
            return;
        }

        FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .collection("fcmTokens")
                .document(tokenDocumentId(token))
                .delete()
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        preferences.edit().remove(TOKEN_KEY).remove(UID_KEY).apply();
                        completion.onComplete(null);
                    } else {
                        completion.onComplete(task.getException());
                    }
                });
    }

    private static String tokenDocumentId(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder id = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                id.append(String.format("%02x", value & 0xff));
            }
            return id.toString();
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable.", error);
        }
    }

    interface Completion {
        void onComplete(Exception error);
    }
}
