package com.example.lostfoundai;

import android.os.CancellationSignal;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public final class GoogleAuthHelper {

    public interface Callback {
        void onSuccess();

        void onFailure(String message);
    }

    private final AppCompatActivity activity;
    private final CredentialManager credentialManager;

    public GoogleAuthHelper(AppCompatActivity activity) {
        this.activity = activity;
        this.credentialManager = CredentialManager.create(activity);
    }

    public void signIn(Callback callback) {
        int resourceId = activity.getResources().getIdentifier(
                "default_web_client_id",
                "string",
                activity.getPackageName()
        );
        if (resourceId == 0) {
            callback.onFailure(
                    "Google sign-in is not configured yet. Enable Google in Firebase "
                            + "Authentication, add this app's SHA fingerprints, and "
                            + "replace app/google-services.json with the updated file."
            );
            return;
        }

        String webClientId = activity.getString(resourceId);
        if (webClientId.trim().isEmpty()) {
            callback.onFailure(
                    "Firebase did not provide a Google web client ID. Download the "
                            + "updated google-services.json after enabling Google sign-in."
            );
            return;
        }

        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        credentialManager.getCredentialAsync(
                activity,
                request,
                new CancellationSignal(),
                ContextCompat.getMainExecutor(activity),
                new androidx.credentials.CredentialManagerCallback<
                        GetCredentialResponse,
                        GetCredentialException
                        >() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        handleCredential(result.getCredential(), callback);
                    }

                    @Override
                    public void onError(GetCredentialException error) {
                        callback.onFailure(getCredentialError(error));
                    }
                }
        );
    }

    private void handleCredential(Credential credential, Callback callback) {
        if (!(credential instanceof CustomCredential)
                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                .equals(credential.getType())) {
            callback.onFailure(
                    "Google sign-in returned an unsupported credential. Please try again."
            );
            return;
        }

        try {
            GoogleIdTokenCredential googleCredential =
                    GoogleIdTokenCredential.createFrom(credential.getData());
            AuthCredential firebaseCredential = GoogleAuthProvider.getCredential(
                    googleCredential.getIdToken(),
                    null
            );
            FirebaseAuth.getInstance()
                    .signInWithCredential(firebaseCredential)
                    .addOnCompleteListener(activity, task -> {
                        if (!task.isSuccessful()
                                || task.getResult() == null
                                || task.getResult().getUser() == null) {
                            Exception error = task.getException();
                            callback.onFailure(
                                    error == null
                                            ? "Firebase could not complete Google sign-in."
                                            : "Google sign-in failed: "
                                            + exceptionMessage(
                                            error,
                                            "Check that Google sign-in is enabled in Firebase."
                                    )
                            );
                            return;
                        }
                        ensureUserProfile(task.getResult().getUser(), callback);
                    });
        } catch (IllegalArgumentException error) {
            callback.onFailure(
                    "Google returned an invalid sign-in token. Please try again."
            );
        }
    }

    private void ensureUserProfile(FirebaseUser user, Callback callback) {
        String email = user.getEmail();
        if (email == null || email.trim().isEmpty()) {
            callback.onFailure(
                    "Your Google account did not provide an email address. "
                            + "Use another account or sign in with email."
            );
            return;
        }

        DocumentReference profile = FirebaseFirestore.getInstance()
                .collection("users")
                .document(user.getUid());
        profile.get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.exists()) {
                        callback.onSuccess();
                        return;
                    }

                    String name = user.getDisplayName();
                    if (name == null || name.trim().isEmpty()) {
                        int atIndex = email.indexOf('@');
                        name = atIndex > 0 ? email.substring(0, atIndex) : email;
                    }
                    name = name.trim();
                    if (name.isEmpty()) {
                        name = "LostFoundAI user";
                    }
                    if (name.length() > 120) {
                        name = name.substring(0, 120);
                    }

                    Map<String, Object> profileData = new HashMap<>();
                    profileData.put("name", name);
                    profileData.put("email", email);
                    String phone = user.getPhoneNumber();
                    profileData.put("phone", phone == null ? "" : phone);
                    profileData.put("createdAt", FieldValue.serverTimestamp());

                    profile.set(profileData)
                            .addOnSuccessListener(unused -> callback.onSuccess())
                            .addOnFailureListener(error -> callback.onFailure(
                                    "Google sign-in succeeded, but your profile could not "
                                            + "be saved. Check your connection and Firestore "
                                            + "rules, then try again. "
                                            + exceptionMessage(
                                            error,
                                            "Profile write was rejected."
                                    )
                            ));
                })
                .addOnFailureListener(error -> callback.onFailure(
                        "Google sign-in succeeded, but your profile could not be checked. "
                                + "Check your connection and Firestore rules, then try again. "
                                + exceptionMessage(
                                error,
                                "Profile lookup failed."
                        )
                ));
    }

    private String exceptionMessage(Exception error, String fallback) {
        String message = error.getLocalizedMessage();
        return message == null || message.trim().isEmpty() ? fallback : message;
    }

    private String getCredentialError(GetCredentialException error) {
        if (error instanceof GetCredentialCancellationException) {
            return "Google sign-in was cancelled.";
        }
        if (error instanceof NoCredentialException) {
            return "No Google account is available on this device. Add a Google account "
                    + "or use email sign-in.";
        }
        String message = error.getLocalizedMessage();
        return message == null || message.trim().isEmpty()
                ? "Google sign-in could not be completed. Check your Firebase Google "
                + "provider setup and try again."
                : "Google sign-in could not be completed: " + message;
    }
}
