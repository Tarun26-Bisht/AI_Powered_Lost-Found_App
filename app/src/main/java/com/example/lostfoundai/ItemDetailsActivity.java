package com.example.lostfoundai;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.net.Uri;
import android.text.InputType;
import android.text.InputFilter;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.button.MaterialButton;
import com.bumptech.glide.Glide;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.Query;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.auth.FirebaseAuth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ItemDetailsActivity extends AppCompatActivity {

    private static final String EXTRA_OPEN_CLAIM_REVIEW = "openClaimReview";
    private static final Pattern LOCATION_COORDINATES =
            Pattern.compile("(-?\\d{1,2}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)");

    private ImageView itemImage;
    private View backButton;
    private TextView itemName;
    private TextView itemStatus;
    private TextView itemCategory;
    private TextView itemColor;
    private TextView itemLocation;
    private TextView itemDate;
    private TextView itemDescription;
    private TextView aiMatchText;
    private TextView previousMediaButton;
    private TextView nextMediaButton;
    private TextView mediaPosition;
    private ScrollView detailsScrollView;
    private LinearLayout potentialMatchesContainer;
    private PlayerView videoPlayer;
    private Button contactButton;
    private Button openMapButton;
    private MaterialButton reportListingButton;
    private final List<ReportMedia> mediaItems = new ArrayList<>();
    private int selectedMediaIndex;
    private ExoPlayer exoPlayer;
    private String reportOwnerId;
    private String reportId;
    private boolean hasPendingClaim;

    private androidx.activity.result.ActivityResultLauncher<String> proofPhotoPicker;
    private CloudinaryMediaUploader mediaUploader;
    private Uri selectedProofPhotoUri;
    private String uploadedProofPhotoUrl;
    private String uploadedProofPhotoPublicId;
    private ImageView claimPhotoPreviewView;
    private View claimPhotoPreviewContainerView;
    private ProgressBar claimPhotoUploadProgressView;
    private TextView claimPhotoStatusTextView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mediaUploader = new CloudinaryMediaUploader(this);
        proofPhotoPicker = registerForActivityResult(
                new androidx.activity.result.contract.ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        handleProofPhotoSelected(uri);
                    }
                }
        );

        setContentView(R.layout.activity_item_details);

        // Connect XML components
        backButton = findViewById(R.id.backButton);
        itemImage = findViewById(R.id.itemImage);
        videoPlayer = findViewById(R.id.videoPlayer);
        previousMediaButton = findViewById(R.id.previousMediaButton);
        nextMediaButton = findViewById(R.id.nextMediaButton);
        mediaPosition = findViewById(R.id.mediaPosition);
        potentialMatchesContainer = findViewById(R.id.potentialMatchesContainer);
        detailsScrollView = findViewById(R.id.detailsScrollView);

        itemName = findViewById(R.id.itemName);
        itemStatus = findViewById(R.id.itemStatus);
        itemCategory = findViewById(R.id.itemCategory);
        itemColor = findViewById(R.id.itemColor);
        itemLocation = findViewById(R.id.itemLocation);
        openMapButton = findViewById(R.id.openMapButton);
        itemDate = findViewById(R.id.itemDate);
        itemDescription = findViewById(R.id.itemDescription);

        aiMatchText = findViewById(R.id.aiMatchText);
        contactButton = findViewById(R.id.contactButton);
        reportListingButton = findViewById(R.id.reportListingButton);
        contactButton.setEnabled(false);
        reportId = getIntent().getStringExtra("reportId");
        previousMediaButton.setOnClickListener(v -> showMediaAt(selectedMediaIndex - 1));
        nextMediaButton.setOnClickListener(v -> showMediaAt(selectedMediaIndex + 1));

        // Get actual report information from SearchActivity
        String itemType = getExtra("itemType", "unknown");

        String name = getExtra("itemName", "Unnamed Item");
        String category = getExtra("category", "Not specified");
        String color = getExtra("color", "");
        String description = getExtra("description", "No description available.");
        String location = getExtra("location", "Not specified");
        String date = getExtra("date", "Not specified");
        String status = getExtra("status", "active");
        String currentLocation = getExtra("currentLocation", "");

        // Display item name
        itemName.setText(name);

        // Display item type and status
        String reportType;

        if (itemType.equalsIgnoreCase("lost")) {

            reportType = "● LOST";
            itemStatus.setTextColor(getColor(R.color.error));

        } else if (itemType.equalsIgnoreCase("found")) {

            reportType = "● FOUND";
            itemStatus.setTextColor(getColor(R.color.success));

        } else {

            reportType = "REPORT";
        }

        itemStatus.setText(reportType + "  •  " + displayReportStage(status));

        // Display category
        itemCategory.setText(category);
        if (color.trim().isEmpty()) {
            itemColor.setVisibility(View.GONE);
        } else {
            itemColor.setText("Color: " + color);
            itemColor.setVisibility(View.VISIBLE);
        }

        boolean foundReport = "found".equalsIgnoreCase(itemType);
        boolean hasReportedLocation = isUsableLocation(location);
        boolean hasCurrentLocation = isUsableLocation(currentLocation);
        StringBuilder locationDetails = new StringBuilder();
        if (hasReportedLocation) {
            locationDetails.append("Reported near: ").append(location.trim());
        }
        if (foundReport && hasCurrentLocation) {
            if (locationDetails.length() > 0) {
                locationDetails.append('\n');
            }
            locationDetails.append("Current item location: ")
                    .append(currentLocation.trim());
        }
        if (locationDetails.length() == 0) {
            locationDetails.append("Location not shared by the reporter.");
        }
        itemLocation.setText(locationDetails.toString());

        String mapLocation = foundReport && hasCurrentLocation
                ? currentLocation.trim()
                : hasReportedLocation ? location.trim() : "";
        if (mapLocation.isEmpty()) {
            openMapButton.setText("LOCATION NOT PROVIDED");
            openMapButton.setEnabled(false);
            openMapButton.setAlpha(0.65f);
            openMapButton.setOnClickListener(null);
        } else {
            openMapButton.setEnabled(true);
            openMapButton.setAlpha(1f);
            openMapButton.setText(
                    foundReport && hasCurrentLocation
                            ? "OPEN CURRENT ITEM LOCATION"
                            : foundReport
                            ? "OPEN REPORTED LOCATION"
                            : "OPEN LAST-SEEN LOCATION"
            );
            openMapButton.setOnClickListener(
                    v -> openLocationInMap(mapLocation)
            );
        }

        // Display date
        itemDate.setText("📅 " + date);

        // Display description
        itemDescription.setText(description);
        contactButton.setText(
                foundReport
                        ? "CLAIM ITEM / CONTACT FINDER"
                        : "VIEW POTENTIAL MATCHES"
        );
        setMatchContactGuidance();
        loadReportMedia(reportId);

        // Back button
        backButton.setOnClickListener(v -> finish());

        View shareButton = findViewById(R.id.shareButton);
        if (shareButton != null) {
            shareButton.setOnClickListener(v -> shareItemDetails(name, category, location, description));
        }

        contactButton.setOnClickListener(v -> handleClaimAction());
        reportListingButton.setOnClickListener(v -> showReportFlagDialog());
    }

    private void shareItemDetails(String name, String category, String location, String description) {
        String shareText = "🔍 [LostFoundAI Alert]\n"
                + "Item: " + (name != null ? name : "Item") + "\n"
                + "Category: " + (category != null ? category : "General") + "\n"
                + "Location: " + (location != null ? location : "Not specified") + "\n"
                + "Details: " + (description != null ? description : "") + "\n\n"
                + "Found or lost something? Check LostFoundAI app!";

        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_SUBJECT, "LostFoundAI: " + name);
        shareIntent.putExtra(Intent.EXTRA_TEXT, shareText);
        startActivity(Intent.createChooser(shareIntent, "Share item details via"));
    }

    private void openLocationInMap(String location) {
        Matcher coordinates = LOCATION_COORDINATES.matcher(location.trim());
        if (coordinates.find()) {
            String latitude = coordinates.group(1);
            String longitude = coordinates.group(2);
            String coordinateQuery = Uri.encode(latitude + "," + longitude);
            Intent coordinateMapIntent = new Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("geo:" + latitude + "," + longitude + "?q=" + coordinateQuery)
            );
            try {
                startActivity(coordinateMapIntent);
                return;
            } catch (ActivityNotFoundException noMapApp) {
                Intent openStreetMapIntent = new Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(
                                "https://www.openstreetmap.org/?mlat=" + latitude
                                        + "&mlon=" + longitude
                                        + "#map=16/" + latitude + "/" + longitude
                        )
                );
                try {
                    startActivity(openStreetMapIntent);
                } catch (ActivityNotFoundException noBrowser) {
                    Toast.makeText(
                            this,
                            "No map or browser app is available on this device.",
                            Toast.LENGTH_LONG
                    ).show();
                }
                return;
            }
        }
        String encodedLocation = Uri.encode(location.trim());
        Intent mapIntent = new Intent(
                Intent.ACTION_VIEW,
                Uri.parse("geo:0,0?q=" + encodedLocation)
        );
        try {
            startActivity(mapIntent);
        } catch (ActivityNotFoundException noMapApp) {
            Intent openStreetMapIntent = new Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(
                            "https://www.openstreetmap.org/search?query="
                                    + encodedLocation
                    )
            );
            try {
                startActivity(openStreetMapIntent);
            } catch (ActivityNotFoundException noBrowser) {
                Toast.makeText(
                        this,
                        "No map or browser app is available on this device.",
                        Toast.LENGTH_LONG
                ).show();
            }
        }
    }

    private static boolean isUsableLocation(String location) {
        return location != null
                && !location.trim().isEmpty()
                && !"Not specified".equalsIgnoreCase(location.trim());
    }

    private void setMatchContactGuidance() {
        aiMatchText.setText(
                "Suggestions are not proof of ownership. If a found report looks "
                        + "like your item, submit a claim to message the finder "
                        + "privately while they review it. Phone sharing unlocks "
                        + "after approval."
        );
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!mediaItems.isEmpty()
                && "video".equals(mediaItems.get(selectedMediaIndex).mediaType)
                && exoPlayer == null) {
            showMediaAt(selectedMediaIndex);
        }
    }

    @Override
    protected void onStop() {
        releaseVideoPlayer();
        super.onStop();
    }

    private void loadReportMedia(String reportId) {
        if (reportId == null || reportId.trim().isEmpty()) {
            return;
        }

        FirebaseFirestore.getInstance()
                .collection("reports")
                .document(reportId)
                .get()
                .addOnSuccessListener(document -> {
                    Object rawMedia = document.get("media");
                    mediaItems.clear();
                    if (rawMedia instanceof List) {
                        for (Object value : (List<?>) rawMedia) {
                            if (!(value instanceof Map)) {
                                continue;
                            }
                            Map<?, ?> item = (Map<?, ?>) value;
                            Object urlValue = item.get("secureUrl");
                            Object typeValue = item.get("mediaType");
                            if (!(urlValue instanceof String)
                                    || !(typeValue instanceof String)
                                    || !isValidMediaUrl((String) urlValue)
                                    || !("image".equals(typeValue) || "video".equals(typeValue))) {
                                continue;
                            }
                            mediaItems.add(new ReportMedia(
                                    (String) urlValue,
                                    (String) typeValue
                            ));
                        }
                    }
                    if (mediaItems.isEmpty()) {
                        Object legacyUrls = document.get("mediaUrls");
                        if (legacyUrls instanceof List) {
                            for (Object value : (List<?>) legacyUrls) {
                                if (!(value instanceof String)
                                        || !isValidMediaUrl((String) value)) {
                                    continue;
                                }
                                String mediaType = mediaTypeFromUrl((String) value);
                                if (mediaType != null) {
                                    mediaItems.add(new ReportMedia(
                                            (String) value,
                                            mediaType
                                    ));
                                }
                            }
                        }
                    }
                    reportOwnerId = document.getString("userId");
                    if (document.getString("itemName") != null && ("Unnamed Item".equals(itemName.getText().toString()) || itemName.getText().length() == 0)) {
                        itemName.setText(document.getString("itemName"));
                    }
                    if (document.getString("category") != null && "Not specified".equals(itemCategory.getText().toString())) {
                        itemCategory.setText(document.getString("category"));
                    }
                    if (document.getString("description") != null && "No description available.".equals(itemDescription.getText().toString())) {
                        itemDescription.setText(document.getString("description"));
                    }
                    if (document.getString("location") != null && "Not specified".equals(itemLocation.getText().toString())) {
                        itemLocation.setText(document.getString("location"));
                    }
                    if (document.getString("date") != null && "Not specified".equals(itemDate.getText().toString())) {
                        itemDate.setText(document.getString("date"));
                    }
                    boolean isOwner = FirebaseAuth.getInstance().getCurrentUser() != null
                            && FirebaseAuth.getInstance().getCurrentUser().getUid()
                            .equals(reportOwnerId);
                    reportListingButton.setVisibility(isOwner
                            ? View.GONE
                            : View.VISIBLE);
                    if ("found".equalsIgnoreCase(getExtra("itemType", ""))) {
                        contactButton.setText(
                                isOwner
                                        ? "Review claims"
                                        : "Claim item / contact finder"
                        );
                    } else {
                        contactButton.setText("View potential matches");
                    }
                    if (isOwner
                            && "found".equalsIgnoreCase(getExtra("itemType", ""))
                            && "active".equalsIgnoreCase(document.getString("status"))) {
                        loadClaimPendingStatus();
                    }
                    contactButton.setEnabled(true);
                    if (isOwner
                            && getIntent().getBooleanExtra(
                            EXTRA_OPEN_CLAIM_REVIEW,
                            false
                    )) {
                        reviewClaims();
                    }
                    if (!mediaItems.isEmpty()) {
                        showMediaAt(0);
                    }
                    loadPotentialMatches(document.getData());
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not load item media. Please try again.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private void showReportFlagDialog() {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            Toast.makeText(this, "Sign in to report a listing.", Toast.LENGTH_LONG).show();
            return;
        }
        if (reportId == null || reportId.trim().isEmpty()
                || auth.getCurrentUser().getUid().equals(reportOwnerId)) {
            Toast.makeText(this, "This listing cannot be reported.", Toast.LENGTH_LONG).show();
            return;
        }

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, 0);

        TextView explanation = new TextView(this);
        explanation.setText(
                "Choose the closest reason. Only moderators can see the details you provide."
        );
        content.addView(explanation);

        android.widget.Spinner reasonPicker = new android.widget.Spinner(this);
        String[] reasons = {
                "Inappropriate content",
                "Possible scam",
                "Personal information",
                "Other"
        };
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                reasons
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        reasonPicker.setAdapter(adapter);
        LinearLayout.LayoutParams pickerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        pickerParams.topMargin = (int) (12 * getResources().getDisplayMetrics().density);
        content.addView(reasonPicker, pickerParams);

        EditText details = new EditText(this);
        details.setHint("Optional details (up to 500 characters)");
        details.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        details.setMinLines(2);
        details.setMaxLines(4);
        details.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        detailsParams.topMargin = (int) (8 * getResources().getDisplayMetrics().density);
        content.addView(details, detailsParams);

        new AlertDialog.Builder(this)
                .setTitle("Report this listing")
                .setView(content)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Send report", (dialog, which) ->
                        submitReportFlag(
                                reasons[reasonPicker.getSelectedItemPosition()],
                                details.getText().toString().trim()
                        ))
                .show();
    }

    private void submitReportFlag(String reason, String details) {
        String userId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        DocumentReference flag = FirebaseFirestore.getInstance()
                .collection("moderation_reports")
                .document(reportId)
                .collection("reporters")
                .document(userId);
        flag.get()
                .addOnSuccessListener(existing -> {
                    if (existing.exists()) {
                        Toast.makeText(
                                this,
                                "You have already reported this listing.",
                                Toast.LENGTH_LONG
                        ).show();
                        return;
                    }
                    Map<String, Object> data = new HashMap<>();
                    data.put("reportId", reportId);
                    data.put("reporterId", userId);
                    data.put("reason", reason);
                    data.put("details", details);
                    data.put("status", "open");
                    data.put("createdAt", FieldValue.serverTimestamp());
                    flag.set(data)
                            .addOnSuccessListener(unused -> Toast.makeText(
                                    this,
                                    "Thank you. Your report was sent to moderators.",
                                    Toast.LENGTH_LONG
                            ).show())
                            .addOnFailureListener(error -> Toast.makeText(
                                    this,
                                    "Could not send your report: "
                                            + error.getLocalizedMessage(),
                                    Toast.LENGTH_LONG
                            ).show());
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not check your report status: "
                                + error.getLocalizedMessage(),
                        Toast.LENGTH_LONG
                ).show());
    }

    private void handleClaimAction() {
        String itemType = getExtra("itemType", "");
        if (!"found".equalsIgnoreCase(itemType)) {
            detailsScrollView.smoothScrollTo(
                    0,
                    potentialMatchesContainer.getTop()
            );
            return;
        }

        potentialMatchesContainer.requestFocus();
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Toast.makeText(this, "Sign in to manage claims.", Toast.LENGTH_LONG).show();
            return;
        }
        if (FirebaseAuth.getInstance().getCurrentUser().getUid().equals(reportOwnerId)) {
            reviewClaims();
        } else {
            loadExistingClaimOrPrompt();
        }
    }

    private void loadExistingClaimOrPrompt() {
        String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        FirebaseFirestore.getInstance()
                .collection("claims")
                .whereEqualTo("reportId", reportId)
                .whereEqualTo("claimantId", uid)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        showClaimForm();
                    } else {
                        DocumentSnapshot claim = snapshot.getDocuments().get(0);
                        String status = claim.getString("status");
                        if ("Approved".equalsIgnoreCase(status)
                                || "Returned".equalsIgnoreCase(status)) {
                            ClaimContactHelper.show(this, claim.getReference());
                            return;
                        }
                        String claimStatus = status == null ? "Pending" : status;
                        AlertDialog.Builder statusDialog = new AlertDialog.Builder(this)
                                .setTitle("Claim status")
                                .setMessage(
                                        "Status: " + claimStatus
                                                + "\n\nThe report owner reviews "
                                                + "your claim. You can message "
                                                + "the finder while it is under review."
                                );
                        if ("Pending".equalsIgnoreCase(claimStatus)
                                || "Under Review".equalsIgnoreCase(claimStatus)) {
                            statusDialog.setPositiveButton(
                                    "Message finder",
                                    (dialog, which) -> openClaimChat(
                                            claim.getReference()
                                    )
                            );
                        } else {
                            statusDialog.setPositiveButton("OK", null);
                        }
                        statusDialog.show();
                    }
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not load your claim. Please try again.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private void handleProofPhotoSelected(Uri uri) {
        selectedProofPhotoUri = uri;
        if (claimPhotoPreviewContainerView != null) {
            claimPhotoPreviewContainerView.setVisibility(View.VISIBLE);
        }
        if (claimPhotoPreviewView != null) {
            Glide.with(this).load(uri).into(claimPhotoPreviewView);
        }
        if (claimPhotoUploadProgressView != null) {
            claimPhotoUploadProgressView.setVisibility(View.VISIBLE);
            claimPhotoUploadProgressView.setProgress(0);
        }
        if (claimPhotoStatusTextView != null) {
            claimPhotoStatusTextView.setText("Uploading proof photo…");
        }
        mediaUploader.upload(uri, "proof", "image", new CloudinaryMediaUploader.Listener() {
            @Override
            public void onProgress(long uploadedBytes, long totalBytes) {
                runOnUiThread(() -> {
                    if (claimPhotoUploadProgressView != null && totalBytes > 0) {
                        int progress = (int) (uploadedBytes * 100 / totalBytes);
                        claimPhotoUploadProgressView.setProgress(progress);
                    }
                });
            }

            @Override
            public void onSuccess(CloudinaryMediaUploader.MediaUploadResult result) {
                runOnUiThread(() -> {
                    uploadedProofPhotoUrl = result.secureUrl;
                    uploadedProofPhotoPublicId = result.publicId;
                    if (claimPhotoUploadProgressView != null) {
                        claimPhotoUploadProgressView.setVisibility(View.GONE);
                    }
                    if (claimPhotoStatusTextView != null) {
                        claimPhotoStatusTextView.setText("Proof photo uploaded ✓");
                    }
                });
            }

            @Override
            public void onFailure(Exception error) {
                runOnUiThread(() -> {
                    if (claimPhotoUploadProgressView != null) {
                        claimPhotoUploadProgressView.setVisibility(View.GONE);
                    }
                    if (claimPhotoStatusTextView != null) {
                        claimPhotoStatusTextView.setText("Upload failed: " + error.getMessage());
                    }
                    Toast.makeText(ItemDetailsActivity.this, "Proof photo upload failed: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void showClaimForm() {
        if (reportId == null || reportId.trim().isEmpty()) {
            Toast.makeText(this, "Item details are loading. Try again.", Toast.LENGTH_SHORT).show();
            return;
        }

        selectedProofPhotoUri = null;
        uploadedProofPhotoUrl = null;
        uploadedProofPhotoPublicId = null;

        Map<String, Object> req = new HashMap<>();
        req.put("reportId", reportId);

        com.google.firebase.functions.FirebaseFunctions.getInstance()
                .getHttpsCallable("getClaimVerificationPrompt")
                .call(req)
                .addOnCompleteListener(task -> {
                    boolean hasQuestion = false;
                    String questionPrompt = null;
                    if (task.isSuccessful() && task.getResult() != null && task.getResult().getData() instanceof Map) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> res = (Map<String, Object>) task.getResult().getData();
                        hasQuestion = Boolean.TRUE.equals(res.get("hasQuestion"));
                        questionPrompt = (String) res.get("question");
                    }
                    displayClaimSubmissionDialog(hasQuestion, questionPrompt);
                });
    }

    private void displayClaimSubmissionDialog(boolean hasQuestion, String questionPrompt) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_claim_submission, null, false);
        View questionContainer = dialogView.findViewById(R.id.claimQuestionContainer);
        TextView questionText = dialogView.findViewById(R.id.claimQuestionPromptText);
        EditText answerInput = dialogView.findViewById(R.id.claimQuestionAnswerInput);
        EditText descriptionInput = dialogView.findViewById(R.id.claimDescriptionInput);
        MaterialButton attachButton = dialogView.findViewById(R.id.claimAttachPhotoButton);
        claimPhotoPreviewContainerView = dialogView.findViewById(R.id.claimPhotoPreviewContainer);
        claimPhotoPreviewView = dialogView.findViewById(R.id.claimPhotoPreview);
        claimPhotoStatusTextView = dialogView.findViewById(R.id.claimPhotoStatusText);
        claimPhotoUploadProgressView = dialogView.findViewById(R.id.claimPhotoUploadProgress);
        TextView removePhotoButton = dialogView.findViewById(R.id.claimPhotoRemoveButton);
        ProgressBar submitProgress = dialogView.findViewById(R.id.claimSubmitProgress);
        MaterialButton cancelButton = dialogView.findViewById(R.id.claimCancelButton);
        MaterialButton submitButton = dialogView.findViewById(R.id.claimSubmitButton);

        if (hasQuestion && questionPrompt != null && !questionPrompt.isEmpty()) {
            questionContainer.setVisibility(View.VISIBLE);
            questionText.setText(questionPrompt);
        } else {
            questionContainer.setVisibility(View.GONE);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .create();

        attachButton.setOnClickListener(v -> proofPhotoPicker.launch("image/*"));

        removePhotoButton.setOnClickListener(v -> {
            selectedProofPhotoUri = null;
            uploadedProofPhotoUrl = null;
            uploadedProofPhotoPublicId = null;
            claimPhotoPreviewContainerView.setVisibility(View.GONE);
            claimPhotoPreviewView.setImageDrawable(null);
        });

        cancelButton.setOnClickListener(v -> dialog.dismiss());

        submitButton.setOnClickListener(v -> {
            String description = descriptionInput.getText().toString().trim();
            if (description.isEmpty()) {
                descriptionInput.setError("Please describe details proving your ownership.");
                descriptionInput.requestFocus();
                return;
            }
            if (description.length() > 4000) {
                descriptionInput.setError("Description cannot exceed 4,000 characters.");
                return;
            }

            String answer = answerInput.getText().toString().trim();
            if (hasQuestion && answer.isEmpty()) {
                answerInput.setError("Please answer the verification question.");
                answerInput.requestFocus();
                return;
            }

            submitProgress.setVisibility(View.VISIBLE);
            submitButton.setEnabled(false);
            cancelButton.setEnabled(false);

            Map<String, Object> data = new HashMap<>();
            data.put("reportId", reportId);
            data.put("verificationInfo", description);
            if (!answer.isEmpty()) {
                data.put("answer", answer);
            }
            if (uploadedProofPhotoUrl != null && !uploadedProofPhotoUrl.isEmpty()) {
                data.put("proofPhotoUrl", uploadedProofPhotoUrl);
                data.put("proofPhotoPublicId", uploadedProofPhotoPublicId);
            }

            com.google.firebase.functions.FirebaseFunctions.getInstance()
                    .getHttpsCallable("verifyAndSubmitClaim")
                    .call(data)
                    .addOnSuccessListener(result -> {
                        dialog.dismiss();
                        String verificationStatus = "";
                        if (result.getData() instanceof Map) {
                            @SuppressWarnings("unchecked")
                            Map<String, Object> map = (Map<String, Object>) result.getData();
                            verificationStatus = (String) map.get("verificationStatus");
                        }
                        String msg;
                        if ("PASSED".equalsIgnoreCase(verificationStatus)) {
                            msg = "Claim submitted! Your ownership answer was verified. The finder will review your claim.";
                        } else if ("FAILED".equalsIgnoreCase(verificationStatus)) {
                            msg = "Claim submitted. Note: The verification answer did not match. The finder will review your remaining details.";
                        } else {
                            msg = "Claim submitted. The finder will review your details.";
                        }
                        new AlertDialog.Builder(this)
                                .setTitle("Claim Submitted")
                                .setMessage(msg)
                                .setPositiveButton("OK", null)
                                .show();
                        loadClaimPendingStatus();
                    })
                    .addOnFailureListener(error -> {
                        submitProgress.setVisibility(View.GONE);
                        submitButton.setEnabled(true);
                        cancelButton.setEnabled(true);
                        Toast.makeText(this, "Could not submit claim: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                    });
        });

        dialog.show();
    }

    private void reviewClaims() {
        FirebaseFirestore.getInstance()
                .collection("claims")
                .whereEqualTo("reportId", reportId)
                .get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        new androidx.appcompat.app.AlertDialog.Builder(this)
                                .setTitle("Claims")
                                .setMessage(
                                        "No one has submitted an ownership claim for this item yet."
                                )
                                .setPositiveButton("Done", null)
                                .show();
                        return;
                    }

                    ScrollView claimListScroll = new ScrollView(this);
                    claimListScroll.setFillViewport(true);
                    claimListScroll.setLayoutParams(new ScrollView.LayoutParams(
                            ScrollView.LayoutParams.MATCH_PARENT,
                            dp(420)
                    ));
                    LinearLayout claimList = new LinearLayout(this);
                    claimList.setOrientation(LinearLayout.VERTICAL);
                    claimList.setPadding(dp(20), dp(12), dp(20), dp(8));
                    claimListScroll.addView(claimList);

                    TextView intro = new TextView(this);
                    intro.setText(
                            "Choose a claim to review the details the claimant provided."
                    );
                    intro.setTextColor(Color.rgb(91, 104, 122));
                    intro.setTextSize(14);
                    intro.setPadding(0, 0, 0, dp(12));
                    claimList.addView(intro);

                    for (int i = 0; i < snapshot.size(); i++) {
                        DocumentSnapshot claim = snapshot.getDocuments().get(i);
                        claimList.addView(createClaimListCard(claim, i + 1));
                    }

                    new androidx.appcompat.app.AlertDialog.Builder(this)
                            .setTitle("Claims for this item")
                            .setView(claimListScroll)
                            .setNegativeButton("Done", null)
                            .show();
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not load report claims.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private View createClaimListCard(DocumentSnapshot claim, int claimNumber) {
        String status = stringValue(claim.getData(), "status");
        if (status.isEmpty()) {
            status = "Pending";
        }

        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(dp(16));
        card.setCardElevation(dp(2));
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ColorStateList.valueOf(Color.rgb(226, 234, 244)));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(10);
        card.setLayoutParams(cardParams);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(android.view.Gravity.CENTER_VERTICAL);
        heading.setOrientation(LinearLayout.HORIZONTAL);

        TextView claimTitle = new TextView(this);
        claimTitle.setText("Claim " + claimNumber);
        claimTitle.setTextColor(Color.rgb(29, 45, 69));
        claimTitle.setTextSize(16);
        claimTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1
        );
        claimTitle.setLayoutParams(titleParams);
        heading.addView(claimTitle);

        TextView statusBadge = new TextView(this);
        statusBadge.setPadding(dp(10), dp(5), dp(10), dp(5));
        statusBadge.setTextSize(11);
        statusBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        styleClaimStatusBadge(statusBadge, status);
        heading.addView(statusBadge);
        content.addView(heading);

        Timestamp createdAt = claim.getTimestamp("createdAt");
        TextView submitted = new TextView(this);
        submitted.setText(createdAt == null
                ? "Open to view verification details"
                : "Submitted " + DateFormat.getDateTimeInstance(
                        DateFormat.MEDIUM,
                        DateFormat.SHORT
                ).format(new Date(createdAt.toDate().getTime())));
        submitted.setTextColor(Color.rgb(116, 132, 154));
        submitted.setTextSize(13);
        LinearLayout.LayoutParams submittedParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        submittedParams.topMargin = dp(8);
        submitted.setLayoutParams(submittedParams);
        content.addView(submitted);

        card.addView(content);
        card.setContentDescription(
                "Open claim " + claimNumber + ", status " + status
        );
        card.setOnClickListener(v -> loadClaimForReview(claim));
        return card;
    }

    private void loadClaimForReview(
            com.google.firebase.firestore.DocumentSnapshot claim
    ) {
        claim.getReference()
                .collection("private")
                .document("verification")
                .get()
                .addOnSuccessListener(details -> {
                    String verification = details.getString("verificationInfo");
                    String status = claim.getString("status");
                    String question = details.getString("verificationQuestion");
                    String verificationStatus = details.getString("verificationStatus");
                    String proofPhotoUrl = details.getString("proofPhotoUrl");
                    showClaimReviewActions(
                            claim.getReference(),
                            status == null ? "Pending" : status,
                            verification == null
                                    ? "No private verification details were provided."
                                    : verification,
                            question,
                            verificationStatus,
                            proofPhotoUrl
                    );
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not load private claim details.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private void showEnlargedPhotoDialog(String url) {
        ImageView imageView = new ImageView(this);
        imageView.setAdjustViewBounds(true);
        imageView.setPadding(dp(16), dp(16), dp(16), dp(16));
        Glide.with(this).load(url).into(imageView);
        new AlertDialog.Builder(this)
                .setTitle("Proof Photograph")
                .setView(imageView)
                .setPositiveButton("Close", null)
                .show();
    }

    private void showClaimReviewActions(
            DocumentReference claim,
            String status,
            String verification,
            String question,
            String verificationStatus,
            String proofPhotoUrl
    ) {
        View reviewContent = LayoutInflater.from(this)
                .inflate(R.layout.dialog_claim_review, null, false);
        TextView statusBadge = reviewContent.findViewById(R.id.claimStatusBadge);
        TextView verificationBadge = reviewContent.findViewById(R.id.claimVerificationStatusBadge);
        View questionContainer = reviewContent.findViewById(R.id.claimQuestionReviewContainer);
        TextView questionText = reviewContent.findViewById(R.id.claimQuestionReviewText);
        TextView verificationText = reviewContent.findViewById(
                R.id.claimVerificationText
        );
        View photoContainer = reviewContent.findViewById(R.id.claimProofPhotoContainer);
        ImageView photoThumbnail = reviewContent.findViewById(R.id.claimProofPhotoThumbnail);
        MaterialButton messageButton = reviewContent.findViewById(
                R.id.claimMessageButton
        );
        MaterialButton contactButton = reviewContent.findViewById(
                R.id.claimContactButton
        );
        MaterialButton markReviewButton = reviewContent.findViewById(
                R.id.claimMarkReviewButton
        );
        MaterialButton approveButton = reviewContent.findViewById(
                R.id.claimApproveButton
        );
        MaterialButton rejectButton = reviewContent.findViewById(
                R.id.claimRejectButton
        );
        MaterialButton returnedButton = reviewContent.findViewById(
                R.id.claimReturnedButton
        );
        MaterialButton closeButton = reviewContent.findViewById(
                R.id.claimCloseButton
        );

        styleClaimStatusBadge(statusBadge, status);
        verificationText.setText(verification);

        if (verificationStatus != null && !verificationStatus.isEmpty()) {
            verificationBadge.setVisibility(View.VISIBLE);
            if ("PASSED".equalsIgnoreCase(verificationStatus)) {
                verificationBadge.setText("✓ OWNERSHIP ANSWER: VERIFIED");
                verificationBadge.setTextColor(Color.rgb(22, 101, 52));
                GradientDrawable pill = new GradientDrawable();
                pill.setColor(Color.rgb(220, 252, 231));
                pill.setCornerRadius(dp(20));
                verificationBadge.setBackground(pill);
            } else if ("FAILED".equalsIgnoreCase(verificationStatus)) {
                verificationBadge.setText("✗ OWNERSHIP ANSWER: INCORRECT");
                verificationBadge.setTextColor(Color.rgb(185, 28, 28));
                GradientDrawable pill = new GradientDrawable();
                pill.setColor(Color.rgb(254, 226, 226));
                pill.setCornerRadius(dp(20));
                verificationBadge.setBackground(pill);
            } else {
                verificationBadge.setText("NO QUESTION CONFIGURED");
                verificationBadge.setTextColor(Color.rgb(71, 85, 105));
                GradientDrawable pill = new GradientDrawable();
                pill.setColor(Color.rgb(241, 245, 249));
                pill.setCornerRadius(dp(20));
                verificationBadge.setBackground(pill);
            }
        } else {
            verificationBadge.setVisibility(View.GONE);
        }

        if (question != null && !question.trim().isEmpty()) {
            questionContainer.setVisibility(View.VISIBLE);
            questionText.setText(question);
        } else {
            questionContainer.setVisibility(View.GONE);
        }

        if (proofPhotoUrl != null && !proofPhotoUrl.trim().isEmpty()) {
            photoContainer.setVisibility(View.VISIBLE);
            Glide.with(this).load(proofPhotoUrl).into(photoThumbnail);
            photoThumbnail.setOnClickListener(v -> showEnlargedPhotoDialog(proofPhotoUrl));
        } else {
            photoContainer.setVisibility(View.GONE);
        }

        boolean pending = "Pending".equalsIgnoreCase(status);
        boolean underReview = "Under Review".equalsIgnoreCase(status);
        boolean approved = "Approved".equalsIgnoreCase(status);
        boolean returned = "Returned".equalsIgnoreCase(status);
        boolean reviewable = pending || underReview;
        boolean contactable = approved || returned;
        boolean chatAvailable = reviewable || contactable;

        markReviewButton.setVisibility(pending ? View.VISIBLE : View.GONE);
        approveButton.setVisibility(reviewable ? View.VISIBLE : View.GONE);
        rejectButton.setVisibility(reviewable ? View.VISIBLE : View.GONE);
        returnedButton.setVisibility(approved ? View.VISIBLE : View.GONE);
        contactButton.setVisibility(contactable ? View.VISIBLE : View.GONE);
        messageButton.setVisibility(chatAvailable ? View.VISIBLE : View.GONE);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Review claim")
                .setView(reviewContent)
                .create();
        closeButton.setOnClickListener(v -> dialog.dismiss());
        messageButton.setOnClickListener(v -> {
            dialog.dismiss();
            openClaimChat(claim);
        });
        contactButton.setOnClickListener(v -> {
            dialog.dismiss();
            ClaimContactHelper.show(this, claim);
        });
        markReviewButton.setOnClickListener(v -> {
            dialog.dismiss();
            updateClaimStatus(claim, "Under Review");
        });
        approveButton.setOnClickListener(v -> {
            dialog.dismiss();
            updateClaimStatus(claim, "Approved");
        });
        rejectButton.setOnClickListener(v -> {
            dialog.dismiss();
            updateClaimStatus(claim, "Rejected");
        });
        returnedButton.setText("Safe QR Handover");
        returnedButton.setOnClickListener(v -> {
            dialog.dismiss();
            Intent handoverIntent = new Intent(this, QrHandoverActivity.class);
            handoverIntent.putExtra(QrHandoverActivity.EXTRA_CLAIM_ID, claim.getId());
            handoverIntent.putExtra(QrHandoverActivity.EXTRA_ITEM_NAME, itemName.getText().toString());
            handoverIntent.putExtra(QrHandoverActivity.EXTRA_INITIAL_TAB, "generate");
            startActivity(handoverIntent);
        });
        dialog.show();
    }

    private void styleClaimStatusBadge(TextView badge, String status) {
        int foreground;
        int background;
        if ("Approved".equalsIgnoreCase(status)
                || "Returned".equalsIgnoreCase(status)) {
            foreground = Color.rgb(22, 101, 52);
            background = Color.rgb(220, 252, 231);
        } else if ("Rejected".equalsIgnoreCase(status)) {
            foreground = Color.rgb(185, 28, 28);
            background = Color.rgb(254, 226, 226);
        } else if ("Under Review".equalsIgnoreCase(status)) {
            foreground = Color.rgb(29, 78, 216);
            background = Color.rgb(219, 234, 254);
        } else {
            foreground = Color.rgb(154, 87, 0);
            background = Color.rgb(255, 247, 237);
        }
        badge.setText(status.toUpperCase(Locale.ROOT));
        badge.setTextColor(foreground);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(background);
        pill.setCornerRadius(dp(20));
        badge.setBackground(pill);
    }

    private void openClaimChat(DocumentReference claim) {
        Intent intent = new Intent(this, ClaimChatActivity.class);
        intent.putExtra(ClaimChatActivity.EXTRA_CLAIM_ID, claim.getId());
        startActivity(intent);
    }

    private void updateClaimStatus(DocumentReference claim, String nextStatus) {
        WriteBatch batch = FirebaseFirestore.getInstance().batch();
        batch.update(
                claim,
                "status",
                nextStatus,
                "updatedAt",
                FieldValue.serverTimestamp()
        );
        if ("Returned".equals(nextStatus)) {
            batch.update(
                    FirebaseFirestore.getInstance()
                            .collection("reports")
                            .document(reportId),
                    "status",
                    "returned",
                    "updatedAt",
                    FieldValue.serverTimestamp()
            );
        }
        batch.commit()
                .addOnSuccessListener(unused -> {
                    showClaimUpdated(nextStatus);
                    if ("Approved".equals(nextStatus)) {
                        ClaimContactHelper.show(this, claim);
                    }
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not update claim status.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private void showClaimUpdated(String status) {
        Toast.makeText(
                this,
                "Claim status updated to " + status + ".",
                Toast.LENGTH_LONG
        ).show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void loadPotentialMatches(Map<String, Object> currentReport) {
        String currentType = stringValue(currentReport, "type");
        if (!"lost".equalsIgnoreCase(currentType)
                && !"found".equalsIgnoreCase(currentType)) {
            return;
        }

        Query matchesQuery = FirebaseFirestore.getInstance()
                .collection("matches")
                .whereEqualTo(
                        "lost".equalsIgnoreCase(currentType)
                                ? "lostReportId"
                                : "foundReportId",
                        reportId
                );
        matchesQuery.get()
                .addOnSuccessListener(snapshot -> {
                    if (snapshot.isEmpty()) {
                        loadOnDeviceMatches(currentReport);
                        return;
                    }
                    List<DocumentSnapshot> matchDocuments =
                            new ArrayList<>(snapshot.getDocuments());
                    Collections.sort(matchDocuments, (first, second) ->
                            Integer.compare(
                                    scoreValue(second),
                                    scoreValue(first)
                            ));
                    setMatchContactGuidance();
                    loadMatchedReports(matchDocuments, currentType, 0,
                            new ArrayList<>());
                })
                .addOnFailureListener(error -> {
                    setMatchContactGuidance();
                    Toast.makeText(
                            this,
                            "Could not load server matches; using local matching.",
                            Toast.LENGTH_LONG
                    ).show();
                    loadOnDeviceMatches(currentReport);
                });
    }

    private void loadClaimPendingStatus() {
        FirebaseFirestore.getInstance()
                .collection("claims")
                .whereEqualTo("reportId", reportId)
                .get()
                .addOnSuccessListener(snapshot -> {
                    for (DocumentSnapshot claim : snapshot.getDocuments()) {
                        String claimStatus = claim.getString("status");
                        if ("Pending".equalsIgnoreCase(claimStatus)
                                || "Under Review".equalsIgnoreCase(claimStatus)) {
                            hasPendingClaim = true;
                            itemStatus.setText("● FOUND  •  CLAIM PENDING");
                            itemStatus.setTextColor(getColor(R.color.warning));
                            return;
                        }
                    }
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not check the claim status.",
                        Toast.LENGTH_SHORT
                ).show());
    }

    private String displayReportStage(String status) {
        if ("returned".equalsIgnoreCase(status)) {
            return "SUCCESSFULLY RETURNED";
        }
        if ("resolved".equalsIgnoreCase(status)) {
            return "CLOSED";
        }
        if ("draft".equalsIgnoreCase(status)) {
            return "DRAFT";
        }
        return "ACTIVE";
    }

    private void loadMatchedReports(
            List<DocumentSnapshot> matchDocuments,
            String currentType,
            int index,
            List<MatchCandidate> candidates
    ) {
        if (index >= matchDocuments.size() || candidates.size() >= 3) {
            showPotentialMatches(candidates);
            return;
        }

        DocumentSnapshot match = matchDocuments.get(index);
        String candidateId = match.getString(
                "lost".equalsIgnoreCase(currentType)
                        ? "foundReportId"
                        : "lostReportId"
        );
        if (candidateId == null || candidateId.trim().isEmpty()) {
            loadMatchedReports(matchDocuments, currentType, index + 1, candidates);
            return;
        }

        FirebaseFirestore.getInstance()
                .collection("reports")
                .document(candidateId)
                .get()
                .addOnSuccessListener(candidate -> {
                    if (candidate.exists()
                            && "active".equalsIgnoreCase(candidate.getString("status"))) {
                        Map<String, Object> reportData = candidate.getData();
                        if (reportData != null) {
                            candidates.add(new MatchCandidate(
                                    candidate.getId(),
                                    reportData,
                                    new MatchEngine.Result(
                                            scoreValue(match),
                                            stringList(match.get("reasons"))
                                    )
                            ));
                        }
                    }
                    loadMatchedReports(
                            matchDocuments,
                            currentType,
                            index + 1,
                            candidates
                    );
                })
                .addOnFailureListener(error -> loadMatchedReports(
                        matchDocuments,
                        currentType,
                        index + 1,
                        candidates
                ));
    }

    private void loadOnDeviceMatches(Map<String, Object> currentReport) {
        String currentType = stringValue(currentReport, "type");
        FirebaseFirestore.getInstance()
                .collection("reports")
                .whereEqualTo("status", "active")
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<MatchCandidate> candidates = new ArrayList<>();
                    for (DocumentSnapshot document : snapshot.getDocuments()) {
                        if (document.getId().equals(reportId)) {
                            continue;
                        }

                        Map<String, Object> candidateData = document.getData();
                        if (candidateData == null) {
                            continue;
                        }
                        String candidateType = stringValue(candidateData, "type");
                        if (currentType.equalsIgnoreCase(candidateType)) {
                            continue;
                        }

                        MatchEngine.Result result =
                                MatchEngine.compare(currentReport, candidateData);
                        if (result.getScorePercent() >= 30) {
                            candidates.add(new MatchCandidate(
                                    document.getId(),
                                    candidateData,
                                    result
                            ));
                        }
                    }

                    Collections.sort(candidates, (first, second) ->
                            Integer.compare(
                                    second.result.getScorePercent(),
                                    first.result.getScorePercent()
                            )
                    );
                    showPotentialMatches(candidates);
                })
                .addOnFailureListener(error -> {
                    aiMatchText.setText(
                            "Potential match suggestions could not be loaded."
                    );
                    Toast.makeText(
                            this,
                            "Could not load potential matches.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    private static int scoreValue(DocumentSnapshot match) {
        Long score = match.getLong("scorePercent");
        return score == null ? 0 : score.intValue();
    }

    private static List<String> stringList(Object value) {
        List<String> strings = new ArrayList<>();
        if (value instanceof List<?>) {
            for (Object entry : (List<?>) value) {
                if (entry instanceof String) {
                    strings.add((String) entry);
                }
            }
        }
        return strings;
    }

    private void showPotentialMatches(List<MatchCandidate> candidates) {
        potentialMatchesContainer.removeAllViews();
        if (candidates.isEmpty()) {
            TextView emptyMatches = new TextView(this);
            emptyMatches.setText("No likely matches found in current reports.");
            emptyMatches.setTextColor(getResources().getColor(R.color.text_secondary));
            potentialMatchesContainer.addView(emptyMatches);
            return;
        }

        if (!hasPendingClaim
                && "active".equalsIgnoreCase(getExtra("status", "active"))) {
            String type = "found".equalsIgnoreCase(getExtra("itemType", ""))
                    ? "FOUND"
                    : "LOST";
            itemStatus.setText("● " + type + "  •  POTENTIAL MATCH");
            itemStatus.setTextColor(getColor(R.color.primary));
        }

        int count = Math.min(3, candidates.size());
        for (int i = 0; i < count; i++) {
            MatchCandidate candidate = candidates.get(i);
            Button matchButton = new Button(this);
            String reasons = android.text.TextUtils.join(
                    ", ",
                    candidate.result.getReasons()
            );
            matchButton.setText(
                    "POTENTIAL MATCH  •  "
                            + candidate.result.getScorePercent()
                            + "%\n"
                            + stringValue(candidate.report, "itemName")
                            + (reasons.isEmpty() ? "" : "\n" + reasons)
                            + "\nTap to review this report"
            );
            matchButton.setAllCaps(false);
            matchButton.setGravity(android.view.Gravity.START
                    | android.view.Gravity.CENTER_VERTICAL);
            matchButton.setTextColor(getColor(R.color.dashboard_ink));
            matchButton.setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(
                            getColor(R.color.dashboard_blue_tint)
                    )
            );
            matchButton.setOnClickListener(v -> openMatchedReport(candidate));
            potentialMatchesContainer.addView(matchButton);
        }
    }

    private void openMatchedReport(MatchCandidate candidate) {
        android.content.Intent intent = new android.content.Intent(
                this,
                ItemDetailsActivity.class
        );
        intent.putExtra("reportId", candidate.reportId);
        intent.putExtra("itemType", stringValue(candidate.report, "type"));
        intent.putExtra("itemName", stringValue(candidate.report, "itemName"));
        intent.putExtra("category", stringValue(candidate.report, "category"));
        intent.putExtra("color", stringValue(candidate.report, "color"));
        intent.putExtra("description", stringValue(candidate.report, "description"));
        intent.putExtra("location", stringValue(candidate.report, "location"));
        intent.putExtra("date", stringValue(candidate.report, "date"));
        intent.putExtra("status", stringValue(candidate.report, "status"));
        intent.putExtra("currentLocation", stringValue(candidate.report, "currentLocation"));
        startActivity(intent);
    }

    private String stringValue(Map<String, Object> values, String field) {
        Object value = values == null ? null : values.get(field);
        return value instanceof String ? (String) value : "";
    }

    private boolean isValidMediaUrl(String value) {
        Uri uri = Uri.parse(value);
        return "https".equalsIgnoreCase(uri.getScheme())
                && "res.cloudinary.com".equalsIgnoreCase(uri.getHost())
                && uri.getPath() != null
                && uri.getPath().startsWith(
                        "/" + getString(R.string.cloudinary_cloud_name) + "/"
                );
    }

    private String mediaTypeFromUrl(String value) {
        String path = Uri.parse(value).getPath();
        if (path == null) {
            return null;
        }
        if (path.contains("/image/upload/")) {
            return "image";
        }
        if (path.contains("/video/upload/")) {
            return "video";
        }
        return null;
    }

    private void showMediaAt(int index) {
        if (mediaItems.isEmpty()) {
            return;
        }
        selectedMediaIndex = (index + mediaItems.size()) % mediaItems.size();
        ReportMedia selected = mediaItems.get(selectedMediaIndex);

        boolean hasMultiple = mediaItems.size() > 1;
        previousMediaButton.setVisibility(hasMultiple ? View.VISIBLE : View.GONE);
        nextMediaButton.setVisibility(hasMultiple ? View.VISIBLE : View.GONE);
        mediaPosition.setVisibility(hasMultiple ? View.VISIBLE : View.GONE);
        mediaPosition.setText(
                (selectedMediaIndex + 1) + " / " + mediaItems.size()
        );

        if ("video".equals(selected.mediaType)) {
            itemImage.setVisibility(View.GONE);
            videoPlayer.setVisibility(View.VISIBLE);
            releaseVideoPlayer();
            exoPlayer = new ExoPlayer.Builder(this).build();
            videoPlayer.setPlayer(exoPlayer);
            exoPlayer.setMediaItem(MediaItem.fromUri(selected.secureUrl));
            exoPlayer.prepare();
        } else {
            releaseVideoPlayer();
            videoPlayer.setVisibility(View.GONE);
            itemImage.setVisibility(View.VISIBLE);
            Glide.with(this)
                    .load(selected.secureUrl)
                    .placeholder(R.drawable.ic_add_photo)
                    .error(R.drawable.ic_add_photo)
                    .centerCrop()
                    .into(itemImage);
        }
    }

    private void releaseVideoPlayer() {
        if (exoPlayer != null) {
            videoPlayer.setPlayer(null);
            exoPlayer.release();
            exoPlayer = null;
        }
    }

    private static final class ReportMedia {
        private final String secureUrl;
        private final String mediaType;

        private ReportMedia(String secureUrl, String mediaType) {
            this.secureUrl = secureUrl;
            this.mediaType = mediaType;
        }
    }

    private static final class MatchCandidate {
        private final String reportId;
        private final Map<String, Object> report;
        private final MatchEngine.Result result;

        private MatchCandidate(
                String reportId,
                Map<String, Object> report,
                MatchEngine.Result result
        ) {
            this.reportId = reportId;
            this.report = report;
            this.result = result;
        }
    }

    // Read information passed from the previous screen
    private String getExtra(String key, String defaultValue) {

        String value = getIntent().getStringExtra(key);

        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }

        return value;
    }
}
