package com.example.lostfoundai;

import android.app.DatePickerDialog;
import android.content.ClipData;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.io.IOException;

public class ReportFoundActivity extends AppCompatActivity {

    private static final int MEDIA_PICK_CODE = 101;
    private static final int MAP_PICK_CODE = 103;
    private static final int MAX_MEDIA_COUNT = 8;
    private static final String STATE_PENDING_CAMERA_URI = "pendingCameraUri";

    private ImageView photoUpload;
    private PlayerView videoPreview;
    private TextView mediaSelectionText;
    private TextView backButton;
    private EditText itemNameInput;
    private Spinner categorySpinner;
    private EditText colorInput;
    private EditText descriptionInput;
    private EditText locationInput;
    private EditText dateInput;
    private EditText currentLocationInput;
    private EditText verificationQuestionInput;
    private EditText verificationAnswerInput;
    private Button reportButton;
    private Button takePhotoButton;
    private ProgressBar uploadProgress;

    private final List<Uri> selectedMediaUris = new ArrayList<>();
    private final Set<Uri> uploadedMediaUris = new HashSet<>();
    private final List<Map<String, Object>> uploadedMediaItems = new ArrayList<>();
    private CloudinaryMediaUploader mediaUploader;
    private CurrentLocationHelper currentLocationHelper;
    private ExoPlayer previewPlayer;
    private Uri previewedVideoUri;
    private String draftReportId;
    private String reportId;
    private boolean isEditing;
    private EditText mapTargetInput;
    private ActivityResultLauncher<Uri> cameraCaptureLauncher;
    private Uri pendingCameraUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_report_found);

        pendingCameraUri = savedInstanceState == null
                ? null
                : savedInstanceState.getParcelable(STATE_PENDING_CAMERA_URI);
        mediaUploader = new CloudinaryMediaUploader(this);
        currentLocationHelper = new CurrentLocationHelper(this);
        cameraCaptureLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                this::onCameraCaptureResult
        );
        photoUpload = findViewById(R.id.photoUpload);
        videoPreview = findViewById(R.id.videoPreview);
        mediaSelectionText = findViewById(R.id.mediaSelectionText);
        backButton = findViewById(R.id.backButton);
        itemNameInput = findViewById(R.id.itemNameInput);
        categorySpinner = findViewById(R.id.categorySpinner);
        colorInput = findViewById(R.id.colorInput);
        descriptionInput = findViewById(R.id.descriptionInput);
        locationInput = findViewById(R.id.locationInput);
        findViewById(R.id.useFoundLocationButton).setOnClickListener(
                v -> currentLocationHelper.fillWithCurrentArea(locationInput)
        );
        findViewById(R.id.chooseFoundLocationOnMapButton).setOnClickListener(
                v -> openMapPicker(locationInput)
        );
        dateInput = findViewById(R.id.dateInput);
        currentLocationInput = findViewById(R.id.currentLocationInput);
        findViewById(R.id.useItemLocationButton).setOnClickListener(
                v -> currentLocationHelper.fillWithCurrentArea(currentLocationInput)
        );
        findViewById(R.id.chooseCurrentItemLocationOnMapButton).setOnClickListener(
                v -> openMapPicker(currentLocationInput)
        );
        verificationQuestionInput = findViewById(R.id.verificationQuestionInput);
        verificationAnswerInput = findViewById(R.id.verificationAnswerInput);
        reportButton = findViewById(R.id.reportButton);
        takePhotoButton = findViewById(R.id.takePhotoButton);
        uploadProgress = findViewById(R.id.uploadProgress);

        setupCategorySpinner();
        backButton.setOnClickListener(v -> finish());
        photoUpload.setOnClickListener(v -> openMediaPicker());
        mediaSelectionText.setOnClickListener(v -> openMediaPicker());
        takePhotoButton.setOnClickListener(v -> launchCameraCapture());
        dateInput.setOnClickListener(v -> openDatePicker());
        reportButton.setOnClickListener(v -> validateForm());
        reportId = getIntent().getStringExtra("reportId");
        isEditing = reportId != null;
        if (isEditing) {
            takePhotoButton.setEnabled(false);
            takePhotoButton.setText("Media cannot be changed while editing");
            reportButton.setText("UPDATE FOUND ITEM");
            reportButton.setEnabled(false);
            ((TextView) findViewById(R.id.reportTitle)).setText("Edit Found Report");
            loadReportForEditing();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!selectedMediaUris.isEmpty()) {
            updateMediaPreview();
        }
    }

    @Override
    protected void onStop() {
        releasePreviewPlayer();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        if (pendingCameraUri != null) {
            outState.putParcelable(STATE_PENDING_CAMERA_URI, pendingCameraUri);
        }
        super.onSaveInstanceState(outState);
    }

    private void setupCategorySpinner() {
        String[] categories = {
                "Select Category",
                "Electronics",
                "Wallet",
                "Keys",
                "Documents",
                "Bag",
                "Clothing",
                "Jewelry",
                "Other"
        };
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                categories
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        categorySpinner.setAdapter(adapter);
    }

    private void openMediaPicker() {
        if (isEditing) {
            Toast.makeText(
                    this,
                    "Existing media is preserved while editing this report.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        if (draftReportId != null) {
            Toast.makeText(
                    this,
                    "This draft is being retried with its original media selection.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "image/jpeg",
                "image/png",
                "image/webp",
                "video/mp4",
                "video/quicktime"
        });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, MEDIA_PICK_CODE);
    }

    private void launchCameraCapture() {
        if (isEditing || draftReportId != null) {
            Toast.makeText(
                    this,
                    "Media cannot be changed while editing or retrying this report.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }
        if (selectedMediaUris.size() >= MAX_MEDIA_COUNT) {
            Toast.makeText(
                    this,
                    "You can attach up to eight photos or videos.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }
        try {
            pendingCameraUri = ReportCameraCapture.createOutputUri(this);
            cameraCaptureLauncher.launch(pendingCameraUri);
        } catch (IOException | ActivityNotFoundException | SecurityException error) {
            ReportCameraCapture.delete(this, pendingCameraUri);
            pendingCameraUri = null;
            Toast.makeText(
                    this,
                    "Could not open the camera: " + error.getLocalizedMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void onCameraCaptureResult(Boolean successful) {
        Uri capturedPhoto = pendingCameraUri;
        pendingCameraUri = null;
        if (!Boolean.TRUE.equals(successful) || capturedPhoto == null) {
            ReportCameraCapture.delete(this, capturedPhoto);
            return;
        }
        try {
            long photoSize = ReportCameraCapture.getSizeBytes(this, capturedPhoto);
            if (photoSize <= 0 || photoSize > ReportCameraCapture.MAX_IMAGE_BYTES) {
                ReportCameraCapture.delete(this, capturedPhoto);
                Toast.makeText(
                        this,
                        "The photo is empty or over 10 MB. Retake a smaller photo.",
                        Toast.LENGTH_LONG
                ).show();
                return;
            }
            if (selectedMediaUris.size() >= MAX_MEDIA_COUNT) {
                ReportCameraCapture.delete(this, capturedPhoto);
                Toast.makeText(
                        this,
                        "You can attach up to eight photos or videos.",
                        Toast.LENGTH_LONG
                ).show();
                return;
            }
            selectedMediaUris.add(capturedPhoto);
            updateMediaPreview();
        } catch (IOException error) {
            ReportCameraCapture.delete(this, capturedPhoto);
            Toast.makeText(
                    this,
                    "Could not use the captured photo: " + error.getLocalizedMessage(),
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MAP_PICK_CODE) {
            if (resultCode == RESULT_OK && data != null && mapTargetInput != null) {
                String location = data.getStringExtra(MapPickerActivity.EXTRA_SELECTED_LOCATION);
                if (location != null && !location.trim().isEmpty()) {
                    mapTargetInput.setText(location);
                }
            }
            mapTargetInput = null;
            return;
        }
        if (requestCode != MEDIA_PICK_CODE || resultCode != RESULT_OK || data == null) {
            return;
        }

        List<Uri> chosenMedia = new ArrayList<>();
        ClipData clipData = data.getClipData();
        if (clipData != null) {
            for (int i = 0; i < clipData.getItemCount(); i++) {
                chosenMedia.add(clipData.getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            chosenMedia.add(data.getData());
        }

        if (chosenMedia.isEmpty()) {
            return;
        }
        if (chosenMedia.size() > MAX_MEDIA_COUNT) {
            Toast.makeText(
                    this,
                    "You can attach up to eight photos or videos.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        selectedMediaUris.clear();
        selectedMediaUris.addAll(chosenMedia);
        uploadedMediaUris.clear();
        uploadedMediaItems.clear();
        updateMediaPreview();
    }

    private void openMapPicker(EditText targetInput) {
        mapTargetInput = targetInput;
        Intent intent = new Intent(this, MapPickerActivity.class);
        intent.putExtra(
                MapPickerActivity.EXTRA_INITIAL_LOCATION,
                targetInput.getText().toString().trim()
        );
        startActivityForResult(intent, MAP_PICK_CODE);
    }

    private void updateMediaPreview() {
        String label = selectedMediaUris.isEmpty()
                ? "Tap to add photos or videos"
                : selectedMediaUris.size() + " media item(s) selected — tap to change";
        mediaSelectionText.setText(label);

        if (!isEditing && selectedMediaUris.isEmpty()) {
            releasePreviewPlayer();
            videoPreview.setVisibility(View.GONE);
            photoUpload.setVisibility(View.VISIBLE);
            photoUpload.setScaleType(ImageView.ScaleType.CENTER);
            photoUpload.setImageResource(R.drawable.ic_report_camera);
            return;
        }

        Uri firstUri = selectedMediaUris.get(0);
        String mimeType = getContentResolver().getType(firstUri);
        if (mimeType != null && mimeType.startsWith("video/")) {
            photoUpload.setVisibility(View.GONE);
            videoPreview.setVisibility(View.VISIBLE);
            if (previewPlayer == null || !firstUri.equals(previewedVideoUri)) {
                releasePreviewPlayer();
                previewPlayer = new ExoPlayer.Builder(this).build();
                videoPreview.setPlayer(previewPlayer);
                previewPlayer.setMediaItem(MediaItem.fromUri(firstUri));
                previewPlayer.prepare();
                previewedVideoUri = firstUri;
            }
        } else {
            releasePreviewPlayer();
            videoPreview.setVisibility(View.GONE);
            photoUpload.setVisibility(View.VISIBLE);
            photoUpload.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photoUpload.setImageURI(firstUri);
        }
    }

    private void releasePreviewPlayer() {
        if (previewPlayer != null) {
            videoPreview.setPlayer(null);
            previewPlayer.release();
            previewPlayer = null;
            previewedVideoUri = null;
        }
    }

    private void openDatePicker() {
        Calendar calendar = Calendar.getInstance();
        DatePickerDialog dialog = new DatePickerDialog(
                this,
                (view, year, month, day) -> dateInput.setText(
                        day + "/" + (month + 1) + "/" + year
                ),
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
        );
        dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
        dialog.show();
    }

    private void validateForm() {
        String itemName = itemNameInput.getText().toString().trim();
        String category = categorySpinner.getSelectedItem().toString();
        String color = colorInput.getText().toString().trim();
        String description = descriptionInput.getText().toString().trim();
        String location = locationInput.getText().toString().trim();
        String date = dateInput.getText().toString().trim();
        String currentLocation = currentLocationInput.getText().toString().trim();

        if (!isEditing && selectedMediaUris.isEmpty()) {
            Toast.makeText(
                    this,
                    "Please add a photo or video of the item.",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }
        if (itemName.isEmpty()) {
            itemNameInput.setError("Please enter the item name");
            itemNameInput.requestFocus();
            return;
        }
        if (category.equals("Select Category")) {
            Toast.makeText(this, "Please select a category", Toast.LENGTH_SHORT).show();
            return;
        }
        if (description.isEmpty()) {
            descriptionInput.setError("Please describe the item");
            descriptionInput.requestFocus();
            return;
        }
        if (location.isEmpty()) {
            locationInput.setError("Please enter where you found the item");
            locationInput.requestFocus();
            return;
        }
        if (date.isEmpty()) {
            Toast.makeText(this, "Please select the date", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!isEditing && currentLocation.isEmpty()) {
            currentLocationInput.setError("Please enter the current item location");
            currentLocationInput.requestFocus();
            return;
        }
        if (itemName.length() > 120 || color.length() > 64 || description.length() > 2000
                || location.length() > 240 || currentLocation.length() > 240) {
            Toast.makeText(
                    this,
                    "One of the item details is too long.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        saveFoundReport(
                itemName,
                category,
                color,
                description,
                location,
                date,
                currentLocation
        );
    }

    private void loadReportForEditing() {
        FirebaseFirestore.getInstance()
                .collection("reports")
                .document(reportId)
                .get()
                .addOnSuccessListener(document -> {
                    if (!document.exists()
                            || FirebaseAuth.getInstance().getCurrentUser() == null
                            || !"found".equalsIgnoreCase(document.getString("type"))
                            || !FirebaseAuth.getInstance().getCurrentUser().getUid()
                            .equals(document.getString("userId"))) {
                        Toast.makeText(
                                this,
                                "This report is not available for editing.",
                                Toast.LENGTH_LONG
                        ).show();
                        finish();
                        return;
                    }
                    itemNameInput.setText(stringValue(document, "itemName"));
                    colorInput.setText(stringValue(document, "color"));
                    descriptionInput.setText(stringValue(document, "description"));
                    locationInput.setText(stringValue(document, "location"));
                    dateInput.setText(stringValue(document, "date"));
                    currentLocationInput.setText(
                            stringValue(document, "currentLocation")
                    );
                    String category = stringValue(document, "category");
                    for (int i = 0; i < categorySpinner.getCount(); i++) {
                        if (category.equalsIgnoreCase(
                                categorySpinner.getItemAtPosition(i).toString()
                        )) {
                            categorySpinner.setSelection(i);
                            break;
                        }
                    }
                    photoUpload.setOnClickListener(null);
                    mediaSelectionText.setText("Existing media is preserved while editing");
                    mediaSelectionText.setOnClickListener(null);
                    reportButton.setEnabled(true);
                })
                .addOnFailureListener(error -> {
                    Toast.makeText(
                            this,
                            "Could not load this report for editing.",
                            Toast.LENGTH_LONG
                    ).show();
                    finish();
                });
    }

    private String stringValue(DocumentSnapshot document, String field) {
        String value = document.getString(field);
        return value == null ? "" : value;
    }

    private void saveFoundReport(
            String itemName,
            String category,
            String color,
            String description,
            String location,
            String date,
            String currentLocation
    ) {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Toast.makeText(
                    this,
                    "Please log in before submitting a report.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }

        reportButton.setEnabled(false);
        uploadProgress.setVisibility(View.VISIBLE);
        uploadProgress.setProgress(0);

        Map<String, Object> report = new HashMap<>();
        report.put("userId", FirebaseAuth.getInstance().getCurrentUser().getUid());
        report.put("type", "found");
        report.put("itemName", itemName);
        report.put("category", category);
        report.put("color", color);
        report.put("description", description);
        report.put("location", location);
        report.put("date", date);
        report.put("currentLocation", currentLocation);
        report.put("updatedAt", FieldValue.serverTimestamp());

        if (isEditing) {
            FirebaseFirestore.getInstance()
                    .collection("reports")
                    .document(reportId)
                    .update(report)
                    .addOnSuccessListener(unused -> {
                        reportButton.setEnabled(true);
                        Toast.makeText(
                                this,
                                "Found item report updated.",
                                Toast.LENGTH_LONG
                        ).show();
                        finish();
                    })
                    .addOnFailureListener(this::showSubmissionFailure);
            return;
        }

        report.put("status", "draft");
        if (draftReportId == null) {
            DocumentReference draft = FirebaseFirestore.getInstance()
                    .collection("reports")
                    .document();
            draftReportId = draft.getId();
            takePhotoButton.setEnabled(false);
            report.put("createdAt", FieldValue.serverTimestamp());
            draft.set(report)
                    .addOnSuccessListener(unused -> uploadSelectedMedia(0))
                    .addOnFailureListener(error -> {
                        draftReportId = null;
                        takePhotoButton.setEnabled(true);
                        showSubmissionFailure(error);
                    });
        } else {
            FirebaseFirestore.getInstance()
                    .collection("reports")
                    .document(draftReportId)
                    .update(report)
                    .addOnSuccessListener(unused -> uploadSelectedMedia(0))
                    .addOnFailureListener(this::showSubmissionFailure);
        }
    }

    private void uploadSelectedMedia(int index) {
        if (index >= selectedMediaUris.size()) {
            activateReport();
            return;
        }

        Uri uri = selectedMediaUris.get(index);
        if (uploadedMediaUris.contains(uri)) {
            uploadSelectedMedia(index + 1);
            return;
        }

        String mimeType = getContentResolver().getType(uri);
        String mediaType = mimeType != null && mimeType.startsWith("video/")
                ? "video"
                : "image";
        final int mediaIndex = index;
        mediaUploader.upload(
                uri,
                draftReportId,
                mediaType,
                new CloudinaryMediaUploader.Listener() {
                    @Override
                    public void onProgress(long uploadedBytes, long totalBytes) {
                        runOnUiThread(() -> {
                            int fraction = totalBytes == 0
                                    ? 0
                                    : (int) (uploadedBytes * 100 / totalBytes);
                            uploadProgress.setProgress(
                                    (mediaIndex * 100 + fraction)
                                            / Math.max(1, selectedMediaUris.size())
                            );
                        });
                    }

                    @Override
                    public void onSuccess(
                            CloudinaryMediaUploader.MediaUploadResult result
                    ) {
                        runOnUiThread(() -> {
                            uploadedMediaUris.add(uri);
                            Map<String, Object> mediaItem = new HashMap<>();
                            mediaItem.put("secureUrl", result.secureUrl);
                            mediaItem.put("publicId", result.publicId);
                            mediaItem.put("mediaType", result.mediaType);
                            mediaItem.put("uploadedAt", Timestamp.now());
                            uploadedMediaItems.add(mediaItem);
                            uploadSelectedMedia(mediaIndex + 1);
                        });
                    }

                    @Override
                    public void onFailure(Exception error) {
                        runOnUiThread(() -> showSubmissionFailure(error));
                    }
                }
        );
    }

    private void activateReport() {
        Map<String, Object> updates = new HashMap<>();
        updates.put("status", "active");
        updates.put("updatedAt", FieldValue.serverTimestamp());
        updates.put("media", new ArrayList<>(uploadedMediaItems));
        FirebaseFirestore.getInstance()
                .collection("reports")
                .document(draftReportId)
                .update(updates)
                .addOnSuccessListener(unused -> {
                    saveVerificationQuestionIfNeeded(draftReportId);
                    reportButton.setEnabled(true);
                    Toast.makeText(
                            this,
                            "Found item report saved successfully!",
                            Toast.LENGTH_LONG
                    ).show();
                    finish();
                })
                .addOnFailureListener(this::showSubmissionFailure);
    }

    private void saveVerificationQuestionIfNeeded(String reportId) {
        if (reportId == null || verificationQuestionInput == null || verificationAnswerInput == null) {
            return;
        }
        String question = verificationQuestionInput.getText().toString().trim();
        String answer = verificationAnswerInput.getText().toString().trim();
        if (!question.isEmpty() && !answer.isEmpty()) {
            Map<String, Object> data = new HashMap<>();
            data.put("reportId", reportId);
            data.put("question", question);
            data.put("answer", answer);
            com.google.firebase.functions.FirebaseFunctions.getInstance()
                    .getHttpsCallable("setReportVerificationQuestion")
                    .call(data)
                    .addOnFailureListener(e -> android.util.Log.w("ReportFoundActivity", "Could not save verification question", e));
        }
    }

    private void showSubmissionFailure(Exception error) {
        reportButton.setEnabled(true);
        uploadProgress.setVisibility(View.GONE);
        Toast.makeText(
                this,
                (isEditing
                        ? "Report could not be updated: "
                        : "Report could not be completed. Retry to resume the draft: ")
                        + error.getLocalizedMessage(),
                Toast.LENGTH_LONG
        ).show();
    }
}
