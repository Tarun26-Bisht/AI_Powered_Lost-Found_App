package com.example.lostfoundai;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.Timestamp;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MyReportsActivity extends AppCompatActivity {

    private View backButton;
    private TextView allFilter;
    private TextView lostFilter;
    private TextView foundFilter;
    private TextView loadingText;
    private TextView emptyText;

    private LinearLayout reportsContainer;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private final List<DocumentSnapshot> reports = new ArrayList<>();

    private String selectedFilter = "all";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_reports);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        backButton = findViewById(R.id.backButton);
        allFilter = findViewById(R.id.allFilter);
        lostFilter = findViewById(R.id.lostFilter);
        foundFilter = findViewById(R.id.foundFilter);

        loadingText = findViewById(R.id.loadingText);
        emptyText = findViewById(R.id.emptyText);

        reportsContainer = findViewById(R.id.reportsContainer);

        backButton.setOnClickListener(v -> finish());

        allFilter.setOnClickListener(v -> selectFilter("all"));
        lostFilter.setOnClickListener(v -> selectFilter("lost"));
        foundFilter.setOnClickListener(v -> selectFilter("found"));
        findViewById(R.id.myClaimsButton).setOnClickListener(v ->
                startActivity(new Intent(this, MyClaimsActivity.class))
        );

        updateFilterAppearance();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadReports();
    }

    // Fetch reports belonging to the signed-in user
    private void loadReports() {

        FirebaseUser currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {
            openLoginScreen();
            return;
        }

        loadingText.setVisibility(View.VISIBLE);
        emptyText.setVisibility(View.GONE);
        reportsContainer.removeAllViews();

        db.collection("reports")
                .whereEqualTo("userId", currentUser.getUid())
                .get()
                .addOnSuccessListener(querySnapshot -> {

                    reports.clear();
                    reports.addAll(querySnapshot.getDocuments());

                    // Display newest reports first
                    Collections.sort(reports, (first, second) -> {

                        Timestamp firstTime =
                                first.getTimestamp("createdAt");

                        Timestamp secondTime =
                                second.getTimestamp("createdAt");

                        if (firstTime == null && secondTime == null) {
                            return 0;
                        }

                        if (firstTime == null) {
                            return 1;
                        }

                        if (secondTime == null) {
                            return -1;
                        }

                        return secondTime.compareTo(firstTime);
                    });

                    loadingText.setVisibility(View.GONE);

                    displayReports();
                })
                .addOnFailureListener(e -> {

                    loadingText.setVisibility(View.GONE);

                    emptyText.setText(
                            "Unable to load reports. Please try again."
                    );

                    emptyText.setVisibility(View.VISIBLE);

                    Toast.makeText(
                            this,
                            "Error: " + e.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    // Select All, Lost or Found filter
    private void selectFilter(String filter) {
        selectedFilter = filter;
        updateFilterAppearance();
        displayReports();
    }

    // Update selected filter design
    private void updateFilterAppearance() {

        styleFilter(allFilter, selectedFilter.equals("all"));
        styleFilter(lostFilter, selectedFilter.equals("lost"));
        styleFilter(foundFilter, selectedFilter.equals("found"));
    }

    private void styleFilter(TextView textView, boolean selected) {
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(14));
        if (selected) {
            background.setColor(Color.parseColor("#4F46E5"));
            textView.setTextColor(Color.WHITE);
        } else {
            background.setColor(Color.TRANSPARENT);
            textView.setTextColor(Color.parseColor("#64748B"));
        }
        textView.setBackground(background);
    }

    // Display reports according to the selected filter
    private void displayReports() {

        reportsContainer.removeAllViews();

        int displayedCount = 0;

        for (DocumentSnapshot document : reports) {

            String type = document.getString("type");

            if (type == null) {
                continue;
            }

            if (!selectedFilter.equals("all")
                    && !selectedFilter.equalsIgnoreCase(type)) {
                continue;
            }

            reportsContainer.addView(createReportCard(document));

            displayedCount++;
        }

        if (displayedCount == 0) {

            emptyText.setText(getEmptyMessage());

            emptyText.setVisibility(View.VISIBLE);

        } else {

            emptyText.setVisibility(View.GONE);
        }
    }

    private String getEmptyMessage() {

        if (selectedFilter.equals("lost")) {
            return "You haven't submitted any lost item reports.";
        }

        if (selectedFilter.equals("found")) {
            return "You haven't submitted any found item reports.";
        }

        return "You haven't submitted any reports yet.";
    }

    // Create one card for each Firestore report
    private View createReportCard(DocumentSnapshot document) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackgroundResource(R.drawable.dashboard_report_card_background);
        card.setElevation(dp(2));

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
        cardParams.bottomMargin = dp(14);
        card.setLayoutParams(cardParams);

        String itemName = getValue(document, "itemName", "Unnamed item");
        String category = getValue(document, "category", "Not specified");
        String description = getValue(document, "description", "No description");
        String location = getValue(document, "location", "Not specified");
        String date = getValue(document, "date", "Not specified");
        String type = getValue(document, "type", "unknown");
        String status = getValue(document, "status", "active");
        boolean isLost = "lost".equalsIgnoreCase(type);

        // Header row with Thumbnail + Info
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView preview = new ImageView(this);
        LinearLayout.LayoutParams previewParams =
                new LinearLayout.LayoutParams(dp(76), dp(76));
        preview.setLayoutParams(previewParams);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setColor(Color.parseColor("#F1F5F9"));
        previewBg.setCornerRadius(dp(14));
        previewBg.setStroke(dp(1), Color.parseColor("#E2E8F0"));
        preview.setBackground(previewBg);
        preview.setClipToOutline(true);
        preview.setImageResource(R.drawable.ic_dashboard_image);

        String imageUrl = firstImageUrl(document);
        if (!imageUrl.isEmpty()) {
            Glide.with(this)
                    .load(imageUrl)
                    .centerCrop()
                    .placeholder(R.drawable.ic_dashboard_image)
                    .error(R.drawable.ic_dashboard_image)
                    .into(preview);
        }
        topRow.addView(preview);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1
        );
        detailsParams.leftMargin = dp(12);
        details.setLayoutParams(detailsParams);

        // Item Name
        TextView nameText = createText(
                itemName,
                16,
                Color.parseColor("#0F172A"),
                true
        );
        nameText.setMaxLines(2);
        nameText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        details.addView(nameText);

        // Status Badge Row
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setOrientation(LinearLayout.HORIZONTAL);
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams badgeRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        badgeRowParams.topMargin = dp(5);
        badgeRow.setLayoutParams(badgeRowParams);

        TextView typeLabel = createText(
                isLost ? "✦ LOST" : "✦ FOUND",
                10,
                isLost ? Color.parseColor("#B91C1C") : Color.parseColor("#15803D"),
                true
        );
        typeLabel.setBackgroundResource(isLost
                ? R.drawable.dashboard_lost_tag_background
                : R.drawable.dashboard_found_tag_background);
        typeLabel.setPadding(dp(8), dp(3), dp(8), dp(3));
        badgeRow.addView(typeLabel);

        TextView statusLabel = createText(
                status.toUpperCase(Locale.ROOT),
                10,
                Color.parseColor("#4338CA"),
                true
        );
        statusLabel.setBackgroundResource(R.drawable.dashboard_nav_selected_background);
        statusLabel.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.leftMargin = dp(6);
        statusLabel.setLayoutParams(statusParams);
        badgeRow.addView(statusLabel);

        details.addView(badgeRow);

        // Category
        TextView categoryText = createText(
                category,
                11,
                Color.parseColor("#64748B"),
                false
        );
        LinearLayout.LayoutParams catParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        catParams.topMargin = dp(4);
        categoryText.setLayoutParams(catParams);
        details.addView(categoryText);

        topRow.addView(details);
        card.addView(topRow);

        // Description preview if available
        if (!description.isEmpty() && !"No description".equals(description)) {
            TextView descText = createText(
                    description,
                    12,
                    Color.parseColor("#334155"),
                    false
            );
            descText.setMaxLines(2);
            descText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            descParams.topMargin = dp(8);
            descText.setLayoutParams(descParams);
            card.addView(descText);
        }

        // Location & Date
        String meta = "📍 " + location + (date.isEmpty() ? "" : "   📅 " + date);
        TextView metaText = createText(
                meta,
                11,
                Color.parseColor("#94A3B8"),
                false
        );
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metaParams.topMargin = dp(6);
        metaText.setLayoutParams(metaParams);
        card.addView(metaText);

        // Review Claims button for found items
        if ("found".equalsIgnoreCase(type)) {
            MaterialButton reviewClaimsButton = new MaterialButton(this);
            reviewClaimsButton.setText("Review Ownership Claims");
            reviewClaimsButton.setAllCaps(false);
            reviewClaimsButton.setTextColor(Color.parseColor("#0F766E"));
            reviewClaimsButton.setBackgroundTintList(
                    ColorStateList.valueOf(Color.parseColor("#F0FDFA"))
            );
            reviewClaimsButton.setStrokeColor(
                    ColorStateList.valueOf(Color.parseColor("#99F6E4"))
            );
            reviewClaimsButton.setStrokeWidth(dp(1));
            reviewClaimsButton.setCornerRadius(dp(12));
            reviewClaimsButton.setIconResource(R.drawable.ic_claim_review);
            reviewClaimsButton.setIconTint(
                    ColorStateList.valueOf(Color.parseColor("#0F766E"))
            );
            reviewClaimsButton.setIconPadding(dp(8));
            LinearLayout.LayoutParams reviewParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(46)
                    );
            reviewParams.topMargin = dp(10);
            reviewClaimsButton.setLayoutParams(reviewParams);
            reviewClaimsButton.setOnClickListener(v -> openClaimReview(document));
            card.addView(reviewClaimsButton);
        }

        // Action Row: Edit & Delete
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionRowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        actionRowParams.topMargin = dp(10);
        actionRow.setLayoutParams(actionRowParams);

        MaterialButton editButton = new MaterialButton(this);
        editButton.setText("Edit Report");
        editButton.setAllCaps(false);
        editButton.setTextColor(Color.parseColor("#4F46E5"));
        editButton.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#EEF2FF")));
        editButton.setStrokeColor(ColorStateList.valueOf(Color.parseColor("#C7D2FE")));
        editButton.setStrokeWidth(dp(1));
        editButton.setCornerRadius(dp(12));
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                0,
                dp(44),
                1
        );
        editButton.setLayoutParams(editParams);
        editButton.setOnClickListener(v -> openReportEditor(document));
        actionRow.addView(editButton);

        MaterialButton deleteButton = new MaterialButton(this);
        deleteButton.setText("Delete Report");
        deleteButton.setAllCaps(false);
        deleteButton.setTextColor(Color.parseColor("#DC2626"));
        deleteButton.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#FEF2F2")));
        deleteButton.setStrokeColor(ColorStateList.valueOf(Color.parseColor("#FECACA")));
        deleteButton.setStrokeWidth(dp(1));
        deleteButton.setCornerRadius(dp(12));
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(
                0,
                dp(44),
                1
        );
        deleteParams.leftMargin = dp(8);
        deleteButton.setLayoutParams(deleteParams);
        deleteButton.setOnClickListener(v -> confirmDelete(document.getId()));
        actionRow.addView(deleteButton);

        card.addView(actionRow);
        return card;
    }

    private String firstImageUrl(DocumentSnapshot report) {
        Object rawMedia = report.get("media");
        if (rawMedia instanceof List<?>) {
            for (Object value : (List<?>) rawMedia) {
                if (value instanceof Map<?, ?>) {
                    Map<?, ?> media = (Map<?, ?>) value;
                    Object url = media.get("secureUrl");
                    Object type = media.get("mediaType");
                    if (url instanceof String && "image".equals(type)
                            && isCloudinaryImageUrl((String) url)) {
                        return (String) url;
                    }
                }
            }
        }
        Object legacyUrls = report.get("mediaUrls");
        if (legacyUrls instanceof List<?>) {
            for (Object value : (List<?>) legacyUrls) {
                if (value instanceof String && isCloudinaryImageUrl((String) value)) {
                    return (String) value;
                }
            }
        }
        return "";
    }

    private boolean isCloudinaryImageUrl(String value) {
        Uri uri = Uri.parse(value);
        String path = uri.getPath();
        return "https".equalsIgnoreCase(uri.getScheme())
                && "res.cloudinary.com".equalsIgnoreCase(uri.getHost())
                && path != null
                && path.contains("/image/upload/");
    }

    private void openClaimReview(DocumentSnapshot report) {
        Intent intent = new Intent(this, ItemDetailsActivity.class);
        intent.putExtra("reportId", report.getId());
        intent.putExtra("itemType", getValue(report, "type", "found"));
        intent.putExtra("itemName", getValue(report, "itemName", "Unnamed item"));
        intent.putExtra("category", getValue(report, "category", "Not specified"));
        intent.putExtra("color", getValue(report, "color", ""));
        intent.putExtra(
                "description",
                getValue(report, "description", "No description")
        );
        intent.putExtra("location", getValue(report, "location", "Not specified"));
        intent.putExtra("date", getValue(report, "date", "Not specified"));
        intent.putExtra("status", getValue(report, "status", "active"));
        intent.putExtra(
                "currentLocation",
                getValue(report, "currentLocation", "")
        );
        intent.putExtra("openClaimReview", true);
        startActivity(intent);
    }

    private void openReportEditor(DocumentSnapshot document) {
        String type = document.getString("type");
        Class<?> reportActivity = "found".equalsIgnoreCase(type)
                ? ReportFoundActivity.class
                : ReportLostActivity.class;
        Intent intent = new Intent(this, reportActivity);
        intent.putExtra("reportId", document.getId());
        startActivity(intent);
    }

    private void addDetail(
            LinearLayout card,
            String label,
            String value
    ) {

        TextView detail = createText(
                label + ": " + value,
                14,
                Color.rgb(95, 95, 110),
                false
        );

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );

        params.topMargin = dp(8);

        detail.setLayoutParams(params);

        card.addView(detail);
    }

    private TextView createText(
            String text,
            float size,
            int color,
            boolean bold
    ) {

        TextView textView = new TextView(this);

        textView.setText(text);
        textView.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                size
        );

        textView.setTextColor(color);

        if (bold) {
            textView.setTypeface(null, Typeface.BOLD);
        }

        return textView;
    }

    private String getValue(
            DocumentSnapshot document,
            String field,
            String defaultValue
    ) {

        String value = document.getString(field);

        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }

        return value;
    }

    // Ask before deleting a report
    private void confirmDelete(String reportId) {

        new AlertDialog.Builder(this)
                .setTitle("Delete Report")
                .setMessage(
                        "Delete this report? Its Cloudinary media may remain in your account."
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) ->
                        deleteReport(reportId)
                )
                .show();
    }

    private void deleteReport(String reportId) {
        if (getResources().getBoolean(R.bool.use_signed_cloudinary_backend)) {
            loadingText.setText("Deleting report and its media...");
            loadingText.setVisibility(View.VISIBLE);
            FirebaseFunctions.getInstance("us-central1")
                    .getHttpsCallable("deleteOwnedReport")
                    .call(Collections.singletonMap("reportId", reportId))
                    .addOnSuccessListener(unused -> {
                        loadingText.setVisibility(View.GONE);
                        Toast.makeText(
                                this,
                                "Report and its uploaded media were deleted.",
                                Toast.LENGTH_LONG
                        ).show();
                        loadReports();
                    })
                    .addOnFailureListener(error -> {
                        loadingText.setVisibility(View.GONE);
                        Toast.makeText(
                                this,
                                "Could not delete report and media: "
                                        + error.getLocalizedMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                    });
            return;
        }

        db.collection("reports")
                .document(reportId)
                .delete()
                .addOnSuccessListener(unused -> {
                    Toast.makeText(
                            this,
                            "Report deleted. Uploaded media may remain in Cloudinary.",
                            Toast.LENGTH_LONG
                    ).show();

                    loadReports();
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(
                            this,
                            "Could not delete report: "
                                    + e.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private int dp(int value) {
        return (int) (
                value * getResources()
                        .getDisplayMetrics().density
        );
    }

    private void openLoginScreen() {

        android.content.Intent intent =
                new android.content.Intent(
                        this,
                        LoginActivity.class
                );

        intent.setFlags(
                android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                        | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
        finish();
    }
}
