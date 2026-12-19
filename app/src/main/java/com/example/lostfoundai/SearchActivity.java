package com.example.lostfoundai;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.QuerySnapshot;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Calendar;
import java.util.TimeZone;

public class SearchActivity extends AppCompatActivity {

    public static final String EXTRA_REPORT_TYPE_FILTER =
            "com.example.lostfoundai.REPORT_TYPE_FILTER";

    private View backButton;
    private TextView categoryFilter;
    private TextView locationFilter;
    private TextView statusFilter;
    private TextView dateFilter;
    private TextView loadingText;
    private TextView emptyText;

    private EditText searchInput;
    private Button searchButton;

    private LinearLayout resultsContainer;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private final List<DocumentSnapshot> allReports =
            new ArrayList<>();

    private String selectedCategory = "All Categories";
    private String selectedLocation = "";
    private String selectedStatus = "All Statuses";
    private String selectedDate = "";
    private String selectedType = "all";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        backButton = findViewById(R.id.backButton);
        searchInput = findViewById(R.id.searchInput);
        searchButton = findViewById(R.id.searchButton);

        categoryFilter = findViewById(R.id.categoryFilter);
        locationFilter = findViewById(R.id.locationFilter);
        statusFilter = findViewById(R.id.statusFilter);
        dateFilter = findViewById(R.id.dateFilter);

        loadingText = findViewById(R.id.loadingText);
        emptyText = findViewById(R.id.emptyText);

        resultsContainer = findViewById(R.id.resultsContainer);

        String requestedType = getIntent().getStringExtra(EXTRA_REPORT_TYPE_FILTER);
        if ("lost".equalsIgnoreCase(requestedType)
                || "found".equalsIgnoreCase(requestedType)) {
            selectedType = requestedType.toLowerCase(Locale.ROOT);
            String title = "lost".equals(selectedType)
                    ? "Lost Reports"
                    : "Found Reports";
            ((TextView) findViewById(R.id.searchTitle)).setText(title);
            ((TextView) findViewById(R.id.resultsTitle))
                    .setText("Recent " + selectedType + " reports");
        }

        backButton.setOnClickListener(v -> finish());

        searchButton.setOnClickListener(v -> displayResults());

        categoryFilter.setOnClickListener(v -> openCategoryFilter());

        locationFilter.setOnClickListener(v -> openLocationFilter());
        statusFilter.setOnClickListener(v -> openStatusFilter());
        dateFilter.setOnClickListener(v -> openDateFilter());

        // Update results while the user types.
        searchInput.addTextChangedListener(new TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                displayResults();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        updateFilterLabels();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadReports();
    }

    // Fetch all active reports from Firestore.
    private void loadReports() {

        if (mAuth.getCurrentUser() == null) {
            openLoginScreen();
            return;
        }

        loadingText.setVisibility(View.VISIBLE);
        emptyText.setVisibility(View.GONE);

        resultsContainer.removeAllViews();

        db.collection("reports")
                .whereEqualTo("status", "active")
                .get()
                .addOnSuccessListener(activeReports ->
                        db.collection("reports")
                                .whereEqualTo(
                                        "userId",
                                        mAuth.getCurrentUser().getUid()
                                )
                                .get()
                                .addOnSuccessListener(ownedReports -> {
                                    mergeReports(activeReports, ownedReports);
                                    loadingText.setVisibility(View.GONE);
                                    displayResults();
                                })
                                .addOnFailureListener(this::showLoadFailure)
                )
                .addOnFailureListener(this::showLoadFailure);
    }

    private void mergeReports(
            QuerySnapshot activeReports,
            QuerySnapshot ownedReports
    ) {
        Map<String, DocumentSnapshot> uniqueReports = new HashMap<>();
        for (DocumentSnapshot document : activeReports.getDocuments()) {
            uniqueReports.put(document.getId(), document);
        }
        for (DocumentSnapshot document : ownedReports.getDocuments()) {
            uniqueReports.put(document.getId(), document);
        }

        allReports.clear();
        allReports.addAll(uniqueReports.values());
        Collections.sort(allReports, (first, second) -> {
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
    }

    private void showLoadFailure(Exception error) {
        loadingText.setVisibility(View.GONE);
        emptyText.setText("Unable to load reports. Please try again.");
        emptyText.setVisibility(View.VISIBLE);
        Toast.makeText(
                this,
                "Search error: " + error.getLocalizedMessage(),
                Toast.LENGTH_LONG
        ).show();
    }

    // Apply search text, category and location filters.
    private void displayResults() {

        if (loadingText.getVisibility() == View.VISIBLE) {
            return;
        }

        resultsContainer.removeAllViews();

        String searchText = searchInput.getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);

        int resultCount = 0;

        for (DocumentSnapshot document : allReports) {

            String itemName = getValue(document, "itemName");
            String description = getValue(document, "description");
            String category = getValue(document, "category");
            String color = getValue(document, "color");
            String location = getValue(document, "location");
            String currentLocation =
                    getValue(document, "currentLocation");
            String status = getValue(document, "status");
            String type = getValue(document, "type");

            if (!selectedType.equals("all")
                    && !selectedType.equalsIgnoreCase(type)) {
                continue;
            }

            // Search by item name, description or location.
            String searchableText = (
                    itemName + " " +
                            description + " " +
                            category + " " +
                            color + " " +
                            location + " " +
                            currentLocation
            ).toLowerCase(Locale.ROOT);

            if (!searchableText.contains(searchText)) {
                continue;
            }

            // Category filter.
            if (!selectedCategory.equals("All Categories")
                    && !selectedCategory.equalsIgnoreCase(category)) {
                continue;
            }

            // Location filter.
            if (!selectedLocation.isEmpty()) {

                String searchableLocation =
                        (location + " " + currentLocation)
                                .toLowerCase(Locale.ROOT);

                if (!searchableLocation.contains(
                        selectedLocation.toLowerCase(Locale.ROOT))) {
                    continue;
                }
            }

            if (!selectedStatus.equals("All Statuses")
                    && !selectedStatus.equalsIgnoreCase(status)) {
                continue;
            }
            if (selectedStatus.equals("All Statuses")
                    && status.equalsIgnoreCase("draft")) {
                continue;
            }
            if (!selectedDate.isEmpty()
                    && !selectedDate.equals(normalizeDate(getValue(document, "date")))) {
                continue;
            }

            resultsContainer.addView(createResultCard(document));

            resultCount++;
        }

        if (resultCount == 0) {

            emptyText.setText(
                    "No matching reports found."
            );

            emptyText.setVisibility(View.VISIBLE);

        } else {

            emptyText.setVisibility(View.GONE);
        }
    }

    // Create a report card dynamically.
    private View createResultCard(DocumentSnapshot document) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackgroundResource(R.drawable.dashboard_report_card_background);
        card.setElevation(dp(2));
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
        cardParams.bottomMargin = dp(12);
        card.setLayoutParams(cardParams);

        // Thumbnail Preview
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
        card.addView(preview);

        // Details Container
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams detailsParams = new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1
        );
        detailsParams.leftMargin = dp(12);
        details.setLayoutParams(detailsParams);

        String itemName = getValue(document, "itemName");
        if (itemName.isEmpty()) {
            itemName = "Unnamed Item";
        }
        String category = getValue(document, "category");
        String color = getValue(document, "color");
        String location = getValue(document, "location");
        String date = getValue(document, "date");
        String type = getValue(document, "type");
        boolean isLost = "lost".equalsIgnoreCase(type);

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

        // Status Badge
        TextView typeLabel = createText(
                isLost ? "✦ LOST ITEM" : "✦ FOUND ITEM",
                10,
                isLost ? Color.parseColor("#B91C1C") : Color.parseColor("#15803D"),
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

        // Category & Color
        String categoryLine = (category.isEmpty() ? "Other" : category)
                + (color.trim().isEmpty() ? "" : "  •  " + color);
        TextView categoryText = createText(
                categoryLine,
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

        // Location & Date
        String metaLine = (location.isEmpty() ? "Location not specified" : location)
                + (date.isEmpty() ? "" : "  •  " + date);
        TextView metaText = createText(
                metaLine,
                11,
                Color.parseColor("#94A3B8"),
                false
        );
        metaText.setMaxLines(1);
        metaText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metaParams.topMargin = dp(4);
        metaText.setLayoutParams(metaParams);
        details.addView(metaText);

        card.addView(details);

        // Arrow
        TextView arrow = createText(
                "›",
                24,
                Color.parseColor("#4F46E5"),
                false
        );
        arrow.setPadding(dp(4), 0, dp(2), 0);
        card.addView(arrow);

        // Open the selected report.
        card.setOnClickListener(v -> openItemDetails(document));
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

    private TextView createText(
            String value,
            float size,
            int color,
            boolean bold
    ) {

        TextView textView = new TextView(this);

        textView.setText(value);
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

    // Send the selected report information to ItemDetailsActivity.
    private void openItemDetails(DocumentSnapshot document) {

        Intent intent = new Intent(
                SearchActivity.this,
                ItemDetailsActivity.class
        );

        intent.putExtra("reportId", document.getId());
        intent.putExtra("itemType", getValue(document, "type"));
        intent.putExtra("itemName", getValue(document, "itemName"));
        intent.putExtra("category", getValue(document, "category"));
        intent.putExtra("color", getValue(document, "color"));
        intent.putExtra("description", getValue(document, "description"));
        intent.putExtra("location", getValue(document, "location"));
        intent.putExtra("date", getValue(document, "date"));
        intent.putExtra("status", getValue(document, "status"));
        intent.putExtra(
                "currentLocation",
                getValue(document, "currentLocation")
        );

        startActivity(intent);
    }

    // Open category selection.
    private void openCategoryFilter() {

        String[] categories = {
                "All Categories",
                "Electronics",
                "Wallet",
                "Keys",
                "Documents",
                "Bag",
                "Clothing",
                "Jewelry",
                "Other"
        };

        int selectedIndex = 0;

        for (int i = 0; i < categories.length; i++) {
            if (categories[i].equals(selectedCategory)) {
                selectedIndex = i;
                break;
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("Select Category")
                .setSingleChoiceItems(
                        categories,
                        selectedIndex,
                        (dialog, which) -> {

                            selectedCategory = categories[which];

                            updateFilterLabels();
                            displayResults();

                            dialog.dismiss();
                        }
                )
                .setNegativeButton("Cancel", null)
                .show();
    }

    // Open location selection.
    private void openLocationFilter() {

        EditText locationInput = new EditText(this);

        locationInput.setHint("Enter city or area");
        locationInput.setSingleLine(true);
        locationInput.setText(selectedLocation);
        locationInput.setPadding(
                dp(16), dp(12), dp(16), dp(12)
        );

        new AlertDialog.Builder(this)
                .setTitle("Filter by Location")
                .setView(locationInput)
                .setPositiveButton("Apply", (dialog, which) -> {

                    selectedLocation = locationInput.getText()
                            .toString()
                            .trim();

                    updateFilterLabels();
                    displayResults();
                })
                .setNeutralButton("Clear", (dialog, which) -> {

                    selectedLocation = "";

                    updateFilterLabels();
                    displayResults();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openStatusFilter() {
        String[] statuses = {
                "All Statuses",
                "Active",
                "Returned",
                "Resolved",
                "Draft"
        };
        int selectedIndex = 0;
        for (int i = 0; i < statuses.length; i++) {
            if (statuses[i].equalsIgnoreCase(selectedStatus)) {
                selectedIndex = i;
                break;
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("Filter by Status")
                .setSingleChoiceItems(statuses, selectedIndex, (dialog, which) -> {
                    selectedStatus = statuses[which];
                    updateFilterLabels();
                    displayResults();
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openDateFilter() {
        Calendar calendar = Calendar.getInstance();
        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, day) -> {
                    selectedDate = day + "/" + (month + 1) + "/" + year;
                    updateFilterLabels();
                    displayResults();
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
        );
        picker.setButton(
                android.content.DialogInterface.BUTTON_NEUTRAL,
                "Clear",
                (dialog, which) -> {
                    selectedDate = "";
                    updateFilterLabels();
                    displayResults();
                }
        );
        picker.show();
    }

    private String normalizeDate(String value) {
        if (value.isEmpty()) {
            return "";
        }
        SimpleDateFormat format = new SimpleDateFormat("d/M/yyyy", Locale.ROOT);
        format.setLenient(false);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        ParsePosition position = new ParsePosition(0);
        Date parsed = format.parse(value, position);
        if (parsed == null || position.getIndex() != value.length()) {
            return "";
        }
        return format.format(parsed);
    }

    private void updateFilterLabels() {

        if (selectedCategory.equals("All Categories")) {
            categoryFilter.setText("Category ▼");
        } else {
            categoryFilter.setText(selectedCategory + " ▼");
        }

        if (selectedLocation.isEmpty()) {
            locationFilter.setText("Location ▼");
        } else {
            locationFilter.setText(selectedLocation + " ▼");
        }

        statusFilter.setText(selectedStatus + " ▼");
        dateFilter.setText(selectedDate.isEmpty() ? "Date ▼" : selectedDate + " ×");
    }

    private String getValue(
            DocumentSnapshot document,
            String field
    ) {

        String value = document.getString(field);

        return value == null ? "" : value;
    }

    private int dp(int value) {

        return (int) (
                value * getResources()
                        .getDisplayMetrics().density
        );
    }

    private void openLoginScreen() {

        Intent intent = new Intent(
                SearchActivity.this,
                LoginActivity.class
        );

        intent.setFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TASK
        );

        startActivity(intent);
        finish();
    }
}
