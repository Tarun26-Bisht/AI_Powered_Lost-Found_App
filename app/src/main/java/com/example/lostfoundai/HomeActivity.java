package com.example.lostfoundai;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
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
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class HomeActivity extends AppCompatActivity {

    private static final int RECENT_REPORT_LIMIT = 4;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private TextView greetingText;
    private TextView lostCountText;
    private TextView foundCountText;
    private TextView feedStatusText;
    private TextView filterAllButton;
    private TextView filterLostButton;
    private TextView filterFoundButton;
    private ImageView profileShortcutButton;
    private LinearLayout recentReportsContainer;
    private final List<DocumentSnapshot> communityReports = new ArrayList<>();
    private String selectedReportType = "all";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        greetingText = findViewById(R.id.greetingText);
        lostCountText = findViewById(R.id.lostCountText);
        foundCountText = findViewById(R.id.foundCountText);
        feedStatusText = findViewById(R.id.feedStatusText);
        recentReportsContainer = findViewById(R.id.recentReportsContainer);
        filterAllButton = findViewById(R.id.filterAllButton);
        filterLostButton = findViewById(R.id.filterLostButton);
        filterFoundButton = findViewById(R.id.filterFoundButton);
        profileShortcutButton = findViewById(R.id.profileShortcutButton);

        findViewById(R.id.reportLostButton).setOnClickListener(v ->
                startActivity(new Intent(this, ReportLostActivity.class)));
        findViewById(R.id.reportFoundButton).setOnClickListener(v ->
                startActivity(new Intent(this, ReportFoundActivity.class)));
        findViewById(R.id.searchInput).setOnClickListener(v -> openSearch());
        View.OnClickListener browseReports = v ->
                startActivity(new Intent(this, ReportsActivity.class));
        findViewById(R.id.heroCard).setOnClickListener(browseReports);
        findViewById(R.id.browseReportsButton).setOnClickListener(browseReports);
        findViewById(R.id.searchNavButton).setOnClickListener(v -> openSearch());
        findViewById(R.id.homeNavButton).setOnClickListener(v ->
                ((android.widget.ScrollView) findViewById(R.id.dashboardScroll))
                        .smoothScrollTo(0, 0));
        findViewById(R.id.reportsNavButton).setOnClickListener(v ->
                startActivity(new Intent(this, MyReportsActivity.class)));
        findViewById(R.id.profileButton).setOnClickListener(v ->
                startActivity(new Intent(this, ProfileActivity.class)));
        profileShortcutButton.setOnClickListener(v ->
                startActivity(new Intent(this, ProfileActivity.class)));
        findViewById(R.id.seeAllReportsButton).setOnClickListener(v -> openSearch());
        filterAllButton.setOnClickListener(v -> setReportFilter("all"));
        filterLostButton.setOnClickListener(v -> setReportFilter("lost"));
        filterFoundButton.setOnClickListener(v -> setReportFilter("found"));

        updateReportFilterStyles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (auth.getCurrentUser() != null) {
            FcmTokenManager.register(this);
        }
        loadGreeting();
        loadCommunityReports();
    }

    private void loadGreeting() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            greetingText.setText("Welcome to Lost & Found");
            profileShortcutButton.setImageResource(R.drawable.ic_profile_placeholder);
            return;
        }

        String email = user.getEmail();
        if (email != null && email.contains("@")) {
            String firstName = email.substring(0, email.indexOf('@'));
            greetingText.setText("Hi, " + firstName + " 👋");
        } else {
            greetingText.setText("Welcome back 👋");
        }
        loadAvatar(user, user.getPhotoUrl() == null
                ? null
                : user.getPhotoUrl().toString());

        db.collection("users")
                .document(user.getUid())
                .get()
                .addOnSuccessListener(profile -> {
                    String name = stringValue(profile, "name").trim();
                    if (!name.isEmpty()) {
                        String firstName = name.split("\\s+")[0];
                        greetingText.setText("Hi, " + firstName + " 👋");
                    }
                    String photoUrl = stringValue(profile, "photoUrl").trim();
                    if (!photoUrl.isEmpty()) {
                        loadAvatar(user, photoUrl);
                    }
                });
    }

    private void loadAvatar(FirebaseUser user, String photoUrl) {
        Object imageSource = photoUrl == null || photoUrl.trim().isEmpty()
                ? R.drawable.ic_profile_placeholder
                : photoUrl;
        Glide.with(this)
                .load(imageSource)
                .circleCrop()
                .placeholder(R.drawable.ic_profile_placeholder)
                .error(R.drawable.ic_profile_placeholder)
                .into(profileShortcutButton);
    }

    private void loadCommunityReports() {
        if (auth.getCurrentUser() == null) {
            feedStatusText.setText("Sign in to browse community reports.");
            feedStatusText.setVisibility(View.VISIBLE);
            return;
        }

        feedStatusText.setText("Loading recent community reports…");
        feedStatusText.setVisibility(View.VISIBLE);
        recentReportsContainer.removeAllViews();
        communityReports.clear();

        db.collection("reports")
                .whereEqualTo("status", "active")
                .get()
                .addOnSuccessListener(this::showCommunityReports)
                .addOnFailureListener(error -> {
                    feedStatusText.setText("Community reports couldn't be loaded.");
                    Toast.makeText(
                            this,
                            "Report loading failed: " + error.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private void showCommunityReports(QuerySnapshot snapshot) {
        List<DocumentSnapshot> reports = new ArrayList<>(snapshot.getDocuments());
        Collections.sort(reports, (first, second) -> {
            Timestamp firstTime = first.getTimestamp("createdAt");
            Timestamp secondTime = second.getTimestamp("createdAt");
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

        int lostCount = 0;
        int foundCount = 0;
        for (DocumentSnapshot report : reports) {
            String type = stringValue(report, "type");
            if ("lost".equalsIgnoreCase(type)) {
                lostCount++;
            } else if ("found".equalsIgnoreCase(type)) {
                foundCount++;
            }
        }
        lostCountText.setText(String.valueOf(lostCount));
        foundCountText.setText(String.valueOf(foundCount));

        communityReports.clear();
        communityReports.addAll(reports);
        renderRecentReports();
    }

    private void setReportFilter(String type) {
        selectedReportType = type;
        updateReportFilterStyles();
        renderRecentReports();
    }

    private void updateReportFilterStyles() {
        setFilterStyle(filterAllButton, "all".equals(selectedReportType));
        setFilterStyle(filterLostButton, "lost".equals(selectedReportType));
        setFilterStyle(filterFoundButton, "found".equals(selectedReportType));
    }

    private void setFilterStyle(TextView filter, boolean selected) {
        filter.setBackgroundResource(selected
                ? R.drawable.dashboard_filter_selected
                : R.drawable.dashboard_filter_unselected);
        filter.setTextColor(getColor(selected
                ? R.color.white
                : R.color.dashboard_muted));
        filter.setSelected(selected);
    }

    private void renderRecentReports() {
        recentReportsContainer.removeAllViews();
        List<DocumentSnapshot> filteredReports = new ArrayList<>();
        for (DocumentSnapshot report : communityReports) {
            String type = stringValue(report, "type");
            if ("all".equals(selectedReportType)
                    || selectedReportType.equalsIgnoreCase(type)) {
                filteredReports.add(report);
            }
        }

        if (filteredReports.isEmpty()) {
            String emptyMessage;
            if (communityReports.isEmpty()) {
                emptyMessage = "No active reports yet. Be the first to post an item.";
            } else if ("lost".equals(selectedReportType)) {
                emptyMessage = "No active lost-item reports right now.";
            } else if ("found".equals(selectedReportType)) {
                emptyMessage = "No active found-item reports right now.";
            } else {
                emptyMessage = "No community reports match this view.";
            }
            feedStatusText.setText(emptyMessage);
            feedStatusText.setVisibility(View.VISIBLE);
            return;
        }

        feedStatusText.setVisibility(View.GONE);
        int visibleCount = Math.min(RECENT_REPORT_LIMIT, filteredReports.size());
        for (int i = 0; i < visibleCount; i++) {
            recentReportsContainer.addView(createReportCard(filteredReports.get(i)));
        }
    }

    private View createReportCard(DocumentSnapshot report) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackgroundResource(R.drawable.dashboard_report_card_background);
        card.setElevation(dp(2));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(12);
        card.setLayoutParams(cardParams);

        ImageView preview = new ImageView(this);
        LinearLayout.LayoutParams previewParams =
                new LinearLayout.LayoutParams(dp(76), dp(76));
        preview.setLayoutParams(previewParams);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackground(roundedBackground(
                getColor(R.color.dashboard_blue_tint),
                dp(14)
        ));
        preview.setClipToOutline(true);
        preview.setImageResource(R.drawable.ic_dashboard_image);
        String imageUrl = firstImageUrl(report);
        if (!imageUrl.isEmpty()) {
            Glide.with(this)
                    .load(imageUrl)
                    .centerCrop()
                    .placeholder(R.drawable.ic_dashboard_image)
                    .error(R.drawable.ic_dashboard_image)
                    .into(preview);
        }
        card.addView(preview);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1
        );
        detailsParams.leftMargin = dp(12);
        details.setLayoutParams(detailsParams);

        TextView name = createText(
                nonEmpty(stringValue(report, "itemName"), "Unnamed item"),
                16,
                getColor(R.color.dashboard_ink),
                true
        );
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        details.addView(name);

        String type = stringValue(report, "type");
        boolean isLost = "lost".equalsIgnoreCase(type);
        TextView typeLabel = createText(
                isLost ? "LOST" : "FOUND",
                10,
                isLost
                        ? getColor(R.color.dashboard_blue_dark)
                        : getColor(R.color.dashboard_orange_dark),
                true
        );
        typeLabel.setBackgroundResource(isLost
                ? R.drawable.dashboard_lost_tag_background
                : R.drawable.dashboard_found_tag_background);
        typeLabel.setPadding(dp(8), dp(3), dp(8), dp(3));
        LinearLayout.LayoutParams typeParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        typeParams.topMargin = dp(5);
        typeLabel.setLayoutParams(typeParams);
        details.addView(typeLabel);

        TextView category = createText(
                nonEmpty(stringValue(report, "category"), "Other")
                        + (stringValue(report, "color").trim().isEmpty()
                        ? ""
                        : "  •  " + stringValue(report, "color")),
                11,
                getColor(R.color.dashboard_muted),
                false
        );
        LinearLayout.LayoutParams categoryParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        categoryParams.topMargin = dp(4);
        category.setLayoutParams(categoryParams);
        details.addView(category);

        String description = stringValue(report, "description").trim();
        if (!description.isEmpty()) {
            TextView descriptionText = createText(
                    description,
                    12,
                    getColor(R.color.dashboard_ink),
                    false
            );
            descriptionText.setMaxLines(1);
            descriptionText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            descriptionParams.topMargin = dp(4);
            descriptionText.setLayoutParams(descriptionParams);
            details.addView(descriptionText);
        }

        String location = stringValue(report, "location");
        if (location.isEmpty()) {
            location = stringValue(report, "currentLocation");
        }
        String date = stringValue(report, "date");
        TextView meta = createText(
                nonEmpty(location, "Location not specified")
                        + (date.isEmpty() ? "" : "  •  " + date),
                11,
                getColor(R.color.dashboard_muted),
                false
        );
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metaParams.topMargin = dp(5);
        meta.setLayoutParams(metaParams);
        details.addView(meta);

        card.addView(details);
        TextView arrow = createText(
                "›",
                24,
                getColor(R.color.dashboard_blue_dark),
                false
        );
        arrow.setPadding(dp(4), 0, dp(2), 0);
        card.addView(arrow);
        card.setOnClickListener(v -> openReport(report));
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
                && path.startsWith("/" + getString(R.string.cloudinary_cloud_name) + "/")
                && path.contains("/image/upload/");
    }

    private void openReport(DocumentSnapshot report) {
        Intent intent = new Intent(this, ItemDetailsActivity.class);
        intent.putExtra("reportId", report.getId());
        intent.putExtra("itemType", stringValue(report, "type"));
        intent.putExtra("itemName", stringValue(report, "itemName"));
        intent.putExtra("category", stringValue(report, "category"));
        intent.putExtra("color", stringValue(report, "color"));
        intent.putExtra("description", stringValue(report, "description"));
        intent.putExtra("location", stringValue(report, "location"));
        intent.putExtra("date", stringValue(report, "date"));
        intent.putExtra("status", stringValue(report, "status"));
        intent.putExtra("currentLocation", stringValue(report, "currentLocation"));
        startActivity(intent);
    }

    private void openSearch() {
        startActivity(new Intent(this, SearchActivity.class));
    }

    private TextView createText(
            String value,
            float size,
            int color,
            boolean bold
    ) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        text.setTextColor(color);
        if (bold) {
            text.setTypeface(null, Typeface.BOLD);
        }
        return text;
    }

    private GradientDrawable roundedBackground(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(radius);
        return background;
    }

    private String stringValue(DocumentSnapshot document, String field) {
        Object value = document.get(field);
        return value instanceof String ? (String) value : "";
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
