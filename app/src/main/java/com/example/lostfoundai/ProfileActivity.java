
package com.example.lostfoundai;

import android.content.Intent;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Bundle;
import android.util.Log;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

public class ProfileActivity extends AppCompatActivity {

    private static final String TAG = "ProfileActivity";
    private View backButton;
    private TextView editProfile;
    private TextView notifications;
    private TextView privacySecurity;
    private TextView profileName;
    private TextView profileEmail;
    private TextView profilePhotoHint;
    private TextView reportsSummary;
    private ImageView profilePhoto;
    private ImageView editProfilePhotoButton;
    private ProgressBar profilePhotoUploadProgress;
    private Button logoutButton;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private CloudinaryMediaUploader mediaUploader;
    private ActivityResultLauncher<String> profilePhotoPicker;
    private String currentName = "";
    private String currentPhone = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        profilePhotoPicker = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                this::uploadProfilePhoto
        );
        setContentView(R.layout.activity_profile);

        // Initialize Firebase
        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        mediaUploader = new CloudinaryMediaUploader(this);

        // Connect Java with XML
        backButton = findViewById(R.id.backButton);
        editProfile = findViewById(R.id.editProfile);
        notifications = findViewById(R.id.notifications);
        privacySecurity = findViewById(R.id.privacySecurity);
        profileName = findViewById(R.id.profileName);
        profileEmail = findViewById(R.id.profileEmail);
        profilePhotoHint = findViewById(R.id.profilePhotoHint);
        profilePhoto = findViewById(R.id.profilePhoto);
        editProfilePhotoButton = findViewById(R.id.editProfilePhotoButton);
        profilePhotoUploadProgress = findViewById(R.id.profilePhotoUploadProgress);
        reportsSummary = findViewById(R.id.profileReportsCount);
        logoutButton = findViewById(R.id.logoutButton);

        findViewById(R.id.profilePhotoContainer).setOnClickListener(
                v -> openProfilePhotoPicker()
        );
        profilePhoto.setOnClickListener(v -> openProfilePhotoPicker());
        editProfilePhotoButton.setOnClickListener(v -> openProfilePhotoPicker());

        // Load the signed-in user's profile
        loadUserProfile();

        // Back
        backButton.setOnClickListener(v -> finish());

        // Edit Profile
        editProfile.setOnClickListener(v -> openEditProfileDialog());

        findViewById(R.id.reportsCard).setOnClickListener(v ->
                startActivity(new Intent(this, MyReportsActivity.class)));

        notifications.setText("🔔   Notifications & Activity Inbox");
        notifications.setOnClickListener(v ->
                startActivity(new Intent(this, NotificationInboxActivity.class)));
        TextView nearbyAlerts = findViewById(R.id.nearbyAlerts);
        if (nearbyAlerts != null) {
            nearbyAlerts.setOnClickListener(v ->
                    startActivity(new Intent(this, NotificationSettingsActivity.class)));
        }
        findViewById(R.id.myClaims).setOnClickListener(v ->
                startActivity(new Intent(this, MyClaimsActivity.class)));

        TextView adminClaimsButton = findViewById(R.id.adminClaimsButton);
        adminClaimsButton.setOnClickListener(v ->
                startActivity(new Intent(this, AdminDashboardActivity.class)));
        FirebaseUser signedInUser = mAuth.getCurrentUser();
        if (signedInUser != null) {
            signedInUser.getIdToken(true)
                    .addOnSuccessListener(result -> {
                        if (Boolean.TRUE.equals(result.getClaims().get("admin"))) {
                            adminClaimsButton.setVisibility(View.VISIBLE);
                        }
                    })
                    .addOnFailureListener(error ->
                            Log.w(TAG, "Could not check administrator access.", error));
        }

        privacySecurity.setOnClickListener(v -> showPrivacyInformation());

        // Logout
        logoutButton.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Sign out?")
                    .setMessage("Are you sure you want to sign out of LostFoundAI?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Sign out", (dialog, which) -> logoutUser())
                    .show();
        });
    }

    private void loadUserProfile() {

        FirebaseUser currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {
            openLoginScreen();
            return;
        }

        // Show email immediately from Firebase Authentication
        if (currentUser.getEmail() != null) {
            profileEmail.setText(currentUser.getEmail());
        }
        Uri accountPhoto = currentUser.getPhotoUrl();
        displayProfilePhoto(accountPhoto == null ? null : accountPhoto.toString());
        if (accountPhoto != null) {
            profilePhotoHint.setText("Google photo shown. Tap to change it");
        }

        // Read the additional profile details from Firestore
        db.collection("users")
                .document(currentUser.getUid())
                .get()
                .addOnSuccessListener(document -> {

                    if (document.exists()) {

                        String name = document.getString("name");
                        String email = document.getString("email");
                        String phone = document.getString("phone");

                        if (name != null && !name.trim().isEmpty()) {
                            currentName = name;
                            profileName.setText(currentName);
                        } else {
                            profileName.setText("User");
                        }

                        if (phone != null) {
                            currentPhone = phone;
                        }

                        if (email != null && !email.trim().isEmpty()) {
                            profileEmail.setText(email);
                        }

                        String savedPhotoUrl = document.getString("photoUrl");
                        if (savedPhotoUrl != null && !savedPhotoUrl.trim().isEmpty()) {
                            displayProfilePhoto(savedPhotoUrl);
                            profilePhotoHint.setText("Tap the photo to change it");
                        }

                    } else {
                        // Fallback if the Firestore profile is missing
                        String displayName = currentUser.getDisplayName();
                        profileName.setText(
                                displayName == null || displayName.trim().isEmpty()
                                        ? "User"
                                        : displayName
                        );
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(
                                ProfileActivity.this,
                                "Could not load profile. Please check your connection.",
                                Toast.LENGTH_LONG
                        ).show()
                );

        reportsSummary.setText("Loading reports…");
        db.collection("reports")
                .whereEqualTo("userId", currentUser.getUid())
                .get()
                .addOnSuccessListener(this::showReportCount)
                .addOnFailureListener(error -> {
                    reportsSummary.setText("View your reports");
                    Toast.makeText(
                            this,
                            "Could not load your report count.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    private void openProfilePhotoPicker() {
        if (profilePhotoUploadProgress.getVisibility() == View.VISIBLE) {
            return;
        }
        profilePhotoPicker.launch("image/*");
    }

    private void uploadProfilePhoto(Uri imageUri) {
        if (imageUri == null) {
            return;
        }
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            openLoginScreen();
            return;
        }

        setProfilePhotoUploading(true);
        mediaUploader.upload(
                imageUri,
                "profile",
                "image",
                new CloudinaryMediaUploader.Listener() {
                    @Override
                    public void onProgress(long uploadedBytes, long totalBytes) {
                        int progress = totalBytes <= 0
                                ? 0
                                : (int) (uploadedBytes * 100 / totalBytes);
                        runOnUiThread(() -> profilePhotoHint.setText(
                                "Uploading profile photo " + progress + "%"
                        ));
                    }

                    @Override
                    public void onSuccess(
                            CloudinaryMediaUploader.MediaUploadResult result
                    ) {
                        runOnUiThread(() -> saveProfilePhoto(currentUser, result));
                    }

                    @Override
                    public void onFailure(Exception error) {
                        runOnUiThread(() -> {
                            setProfilePhotoUploading(false);
                            Toast.makeText(
                                    ProfileActivity.this,
                                    "Profile photo upload failed: "
                                            + errorMessage(error),
                                    Toast.LENGTH_LONG
                            ).show();
                        });
                    }
                }
        );
    }

    private void saveProfilePhoto(
            FirebaseUser user,
            CloudinaryMediaUploader.MediaUploadResult result
    ) {
        if (getResources().getBoolean(R.bool.use_signed_cloudinary_backend)) {
            onProfilePhotoSaved(result.secureUrl);
            return;
        }

        com.google.firebase.firestore.DocumentReference profile =
                db.collection("users").document(user.getUid());
        profile.get()
                .addOnSuccessListener(snapshot -> {
                    Map<String, Object> photoFields = new HashMap<>();
                    photoFields.put("photoUrl", result.secureUrl);
                    photoFields.put("photoPublicId", result.publicId);

                    if (snapshot.exists()) {
                        photoFields.put("updatedAt", FieldValue.serverTimestamp());
                        profile.update(photoFields)
                                .addOnSuccessListener(unused ->
                                        onProfilePhotoSaved(result.secureUrl))
                                .addOnFailureListener(this::showProfilePhotoSaveError);
                        return;
                    }

                    String email = user.getEmail();
                    if (email == null || email.trim().isEmpty()) {
                        showProfilePhotoSaveError(
                                new IllegalStateException(
                                        "The signed-in account has no email address."
                                )
                        );
                        return;
                    }
                    String name = currentName;
                    if (name.trim().isEmpty()) {
                        name = user.getDisplayName();
                    }
                    if (name == null || name.trim().isEmpty()) {
                        int atIndex = email.indexOf('@');
                        name = atIndex > 0 ? email.substring(0, atIndex) : email;
                    }
                    if (name.length() > 120) {
                        name = name.substring(0, 120);
                    }

                    photoFields.put("name", name);
                    photoFields.put("email", email);
                    photoFields.put(
                            "phone",
                            user.getPhoneNumber() == null ? currentPhone : user.getPhoneNumber()
                    );
                    photoFields.put("createdAt", FieldValue.serverTimestamp());
                    photoFields.put("updatedAt", FieldValue.serverTimestamp());
                    profile.set(photoFields)
                            .addOnSuccessListener(unused ->
                                    onProfilePhotoSaved(result.secureUrl))
                            .addOnFailureListener(this::showProfilePhotoSaveError);
                })
                .addOnFailureListener(this::showProfilePhotoSaveError);
    }

    private void onProfilePhotoSaved(String photoUrl) {
        displayProfilePhoto(photoUrl);
        setProfilePhotoUploading(false);
        profilePhotoHint.setText("Tap the photo to change it");
        Toast.makeText(
                this,
                "Profile photo updated.",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void showProfilePhotoSaveError(Exception error) {
        setProfilePhotoUploading(false);
        Toast.makeText(
                this,
                "The photo uploaded, but your profile could not be updated. "
                        + "The uploaded file may remain in Cloudinary. "
                        + errorMessage(error),
                Toast.LENGTH_LONG
        ).show();
    }

    private void setProfilePhotoUploading(boolean uploading) {
        profilePhotoUploadProgress.setVisibility(
                uploading ? View.VISIBLE : View.GONE
        );
        profilePhoto.setEnabled(!uploading);
        editProfilePhotoButton.setEnabled(!uploading);
        findViewById(R.id.profilePhotoContainer).setEnabled(!uploading);
        if (uploading) {
            profilePhotoHint.setText("Preparing profile photo…");
        }
    }

    private void displayProfilePhoto(String photoUrl) {
        if (photoUrl == null || photoUrl.trim().isEmpty()) {
            profilePhoto.setImageResource(R.drawable.ic_profile_placeholder);
            return;
        }
        Glide.with(this)
                .load(photoUrl)
                .circleCrop()
                .placeholder(R.drawable.ic_profile_placeholder)
                .error(R.drawable.ic_profile_placeholder)
                .into(profilePhoto);
    }

    private String errorMessage(Exception error) {
        String message = error.getLocalizedMessage();
        return message == null || message.trim().isEmpty()
                ? "Please check your connection and try again."
                : message;
    }

    private void showReportCount(QuerySnapshot reports) {
        int count = reports.size();
        reportsSummary.setText(
                count + (count == 1 ? " report" : " reports")
        );
    }

    private void showPrivacyInformation() {
        new AlertDialog.Builder(this)
                .setTitle("Privacy & Security")
                .setMessage(
                        "Your profile is private to your account. Active item reports "
                                + "are visible to signed-in users so the community can help.\n\n"
                                        + "Location is requested only when you tap MY AREA. The app "
                                        + "does not track you in the background. Any place you submit "
                                        + "is part of the report and visible to signed-in users; do not "
                                        + "share a home address or another sensitive location.\n\n"
                                + "Claim verification details are restricted to the "
                                + "claimant and the report owner.\n\n"
                                + "Profile photos and report media use unsigned Cloudinary "
                                + "uploads. Their URLs may be publicly accessible; upload "
                                + "only images you are comfortable sharing.\n\n"
                                + "Report photos and videos are stored by Cloudinary. "
                                + "This demo uses unsigned uploads, so uploaded media URLs "
                                + "may be publicly accessible. Do not upload sensitive "
                                + "documents or private information."
                )
                .setPositiveButton("Got it", null)
                .show();
    }

    private void openEditProfileDialog() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            openLoginScreen();
            return;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int horizontalPadding = dp(24);
        form.setPadding(horizontalPadding, dp(8), horizontalPadding, 0);

        EditText nameInput = new EditText(this);
        nameInput.setHint("Full name");
        nameInput.setSingleLine(true);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameInput.setText(currentName);
        form.addView(nameInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        EditText phoneInput = new EditText(this);
        phoneInput.setHint("Phone number (local or international)");
        phoneInput.setSingleLine(true);
        phoneInput.setInputType(InputType.TYPE_CLASS_PHONE);
        phoneInput.setText(currentPhone);
        LinearLayout.LayoutParams phoneParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        phoneParams.topMargin = dp(8);
        form.addView(phoneInput, phoneParams);

        new AlertDialog.Builder(this)
                .setTitle("Edit Profile")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> saveProfile(
                        currentUser,
                        nameInput.getText().toString().trim(),
                        phoneInput.getText().toString().trim()
                ))
                .show();
    }

    private void saveProfile(FirebaseUser user, String name, String phone) {
        if (name.isEmpty()) {
            Toast.makeText(this, "Please enter your name.", Toast.LENGTH_SHORT).show();
            return;
        }

        db.collection("users")
                .document(user.getUid())
                .get()
                .addOnSuccessListener(existingProfile -> {
                    Map<String, Object> profile = new HashMap<>();
                    profile.put("name", name);
                    profile.put("phone", phone);
                    if (existingProfile.exists()) {
                        profile.put("updatedAt", FieldValue.serverTimestamp());
                        db.collection("users")
                                .document(user.getUid())
                                .update(profile)
                                .addOnSuccessListener(unused ->
                                        onProfileSaved(name, phone))
                                .addOnFailureListener(this::showProfileSaveError);
                    } else {
                        profile.put("email", user.getEmail());
                        profile.put("createdAt", FieldValue.serverTimestamp());
                        db.collection("users")
                                .document(user.getUid())
                                .set(profile, SetOptions.merge())
                                .addOnSuccessListener(unused ->
                                        onProfileSaved(name, phone))
                                .addOnFailureListener(this::showProfileSaveError);
                    }
                })
                .addOnFailureListener(this::showProfileSaveError);
    }

    private void onProfileSaved(String name, String phone) {
        currentName = name;
        currentPhone = phone;
        profileName.setText(name);
        Toast.makeText(
                this,
                "Profile updated successfully.",
                Toast.LENGTH_SHORT
        ).show();
    }

    private void showProfileSaveError(Exception error) {
        Toast.makeText(
                this,
                "Could not update profile: " + error.getLocalizedMessage(),
                Toast.LENGTH_LONG
        ).show();
    }

    private void logoutUser() {

        CredentialManager.create(this).clearCredentialStateAsync(
                new ClearCredentialStateRequest(),
                new CancellationSignal(),
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<Void, ClearCredentialException>() {
                    @Override
                    public void onResult(Void result) {
                    }

                    @Override
                    public void onError(ClearCredentialException error) {
                        Log.w(TAG, "Could not clear the Google credential state.", error);
                    }
                }
        );
        FcmTokenManager.removeCurrentUserToken(this, error -> {
            if (error != null) {
                Log.e(TAG, "Could not remove the device notification token.", error);
            }
            mAuth.signOut();
            Toast.makeText(
                    this,
                    error == null
                            ? "Logged out successfully."
                            : "Logged out, but this device's notification token could not be removed.",
                    Toast.LENGTH_LONG
            ).show();
            openLoginScreen();
        });
    }

    private void openLoginScreen() {

        Intent intent = new Intent(
                ProfileActivity.this,
                LoginActivity.class
        );

        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
        finish();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
