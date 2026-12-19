package com.example.lostfoundai;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.Arrays;
import java.util.Locale;

public class AdminDashboardActivity extends AppCompatActivity {

    private FirebaseFirestore firestore;
    private TextView statusText;
    private TextView activeCount;
    private TextView pendingClaimsCount;
    private TextView openFlagsCount;
    private TextView emptyText;
    private LinearLayout flagsContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_dashboard);

        firestore = FirebaseFirestore.getInstance();
        statusText = findViewById(R.id.adminDashboardStatus);
        activeCount = findViewById(R.id.adminActiveReportsCount);
        pendingClaimsCount = findViewById(R.id.adminPendingClaimsCount);
        openFlagsCount = findViewById(R.id.adminOpenFlagsCount);
        emptyText = findViewById(R.id.adminFlagsEmpty);
        flagsContainer = findViewById(R.id.adminFlagsContainer);

        findViewById(R.id.adminDashboardBack).setOnClickListener(v -> finish());
        findViewById(R.id.adminOpenClaimsButton).setOnClickListener(v ->
                startActivity(new Intent(this, AdminClaimsActivity.class)));
        verifyAdministrator();
    }

    private void verifyAdministrator() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            rejectAccess("Sign in with an administrator account to continue.");
            return;
        }
        user.getIdToken(true)
                .addOnSuccessListener(result -> {
                    if (!Boolean.TRUE.equals(result.getClaims().get("admin"))) {
                        rejectAccess("This dashboard is restricted to administrators.");
                        return;
                    }
                    statusText.setText("Moderation overview · administrator access verified");
                    loadDashboardData(user.getUid());
                })
                .addOnFailureListener(error -> {
                    statusText.setText("Administrator access could not be verified.");
                    Toast.makeText(
                            this,
                            "Could not verify administrator access: "
                                    + error.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private void rejectAccess(String message) {
        statusText.setText(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        finish();
    }

    private void loadDashboardData(String userId) {
        firestore.collection("reports")
                .whereEqualTo("status", "active")
                .get()
                .addOnSuccessListener(snapshot ->
                        activeCount.setText(String.valueOf(snapshot.size())))
                .addOnFailureListener(error ->
                        showLoadFailure("active report count", error));

        firestore.collection("claims")
                .whereIn("status", Arrays.asList("Pending", "Under Review"))
                .get()
                .addOnSuccessListener(snapshot ->
                        pendingClaimsCount.setText(String.valueOf(snapshot.size())))
                .addOnFailureListener(error ->
                        showLoadFailure("pending claim count", error));

        firestore.collectionGroup("reporters")
                .whereEqualTo("status", "open")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(25)
                .get()
                .addOnSuccessListener(snapshot -> {
                    openFlagsCount.setText(String.valueOf(snapshot.size()));
                    emptyText.setVisibility(snapshot.isEmpty()
                            ? View.VISIBLE
                            : View.GONE);
                    emptyText.setText(snapshot.isEmpty()
                            ? "No open user reports. New flags will appear here."
                            : "");
                    flagsContainer.removeAllViews();
                    for (DocumentSnapshot flag : snapshot.getDocuments()) {
                        flagsContainer.addView(createFlagCard(flag, userId));
                    }
                    if (snapshot.size() == 25) {
                        statusText.setText(
                                "Showing the 25 most recent open flags. Review them before older reports."
                        );
                    }
                })
                .addOnFailureListener(error -> {
                    emptyText.setVisibility(View.VISIBLE);
                    emptyText.setText("Open user reports could not be loaded.");
                    showLoadFailure("open user reports", error);
                });
    }

    private View createFlagCard(DocumentSnapshot flag, String moderatorId) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(12);
        card.setLayoutParams(cardParams);
        card.setCardBackgroundColor(Color.WHITE);
        card.setRadius(dp(18));
        card.setStrokeColor(Color.rgb(229, 237, 246));
        card.setStrokeWidth(dp(1));
        card.setCardElevation(dp(2));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(15), dp(16), dp(14));
        card.addView(content);

        String reason = flag.getString("reason");
        TextView heading = text(
                reason == null ? "Community report" : reason,
                16,
                Color.rgb(29, 45, 69),
                true
        );
        content.addView(heading);

        TextView details = text(
                nonEmpty(flag.getString("details"), "No additional details provided."),
                14,
                Color.rgb(91, 104, 122),
                false
        );
        addTopMargin(content, details, 7);

        TextView reportSummary = text("Loading listing details…", 13,
                Color.rgb(116, 132, 154), false);
        addTopMargin(content, reportSummary, 7);

        DocumentReference flagReference = flag.getReference();
        DocumentReference parentReport = flagReference.getParent().getParent();
        String reportId = parentReport == null
                ? flag.getString("reportId")
                : parentReport.getId();
        DocumentReference reportReference = reportId == null
                ? null
                : firestore.collection("reports").document(reportId);
        MaterialButton viewButton = new MaterialButton(this);
        viewButton.setText("VIEW LISTING");
        viewButton.setTextSize(12);
        viewButton.setOnClickListener(v -> {
            if (reportReference == null) {
                return;
            }
            reportReference.get()
                    .addOnSuccessListener(report -> {
                        if (!report.exists()) {
                            Toast.makeText(
                                    this,
                                    "The listing is no longer available.",
                                    Toast.LENGTH_LONG
                            ).show();
                            return;
                        }
                        openReport(report);
                    })
                    .addOnFailureListener(error ->
                            showLoadFailure("listing details", error));
        });

        MaterialButton dismissButton = new MaterialButton(this);
        dismissButton.setText("DISMISS");
        dismissButton.setTextSize(12);
        dismissButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Color.rgb(239, 244, 250))
        );
        dismissButton.setTextColor(Color.rgb(29, 45, 69));
        dismissButton.setOnClickListener(v -> confirmDismiss(flagReference, moderatorId));

        MaterialButton hideButton = new MaterialButton(this);
        hideButton.setText("HIDE LISTING");
        hideButton.setTextSize(12);
        hideButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Color.rgb(220, 38, 38))
        );
        hideButton.setOnClickListener(v -> {
            if (reportReference == null) {
                Toast.makeText(this, "This report has no listing ID.", Toast.LENGTH_LONG).show();
                return;
            }
            confirmHide(reportReference, flagReference, moderatorId);
        });

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        addTopMargin(content, actions, 8);
        addButton(actions, viewButton);
        addButton(actions, dismissButton);
        addButton(actions, hideButton);
        content.addView(actions);

        if (reportReference != null) {
            reportReference.get()
                    .addOnSuccessListener(report -> {
                        if (!report.exists()) {
                            reportSummary.setText("Listing: no longer available");
                            viewButton.setEnabled(false);
                            hideButton.setEnabled(false);
                            return;
                        }
                        String type = nonEmpty(report.getString("type"), "report")
                                .toUpperCase(Locale.ROOT);
                        reportSummary.setText(
                                "Listing: "
                                        + nonEmpty(report.getString("itemName"), "Unnamed item")
                                        + " · " + type
                        );
                        if (!"active".equals(report.getString("status"))) {
                            hideButton.setEnabled(false);
                            hideButton.setText("ALREADY HIDDEN");
                        }
                    })
                    .addOnFailureListener(error -> {
                        reportSummary.setText("Listing details could not be loaded.");
                        showLoadFailure("listing details", error);
                    });
        } else {
            reportSummary.setText("Listing ID is missing.");
            viewButton.setEnabled(false);
            hideButton.setEnabled(false);
        }
        return card;
    }

    private void confirmDismiss(DocumentReference flag, String moderatorId) {
        new AlertDialog.Builder(this)
                .setTitle("Dismiss this report?")
                .setMessage("The listing will remain visible and this flag will be closed.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Dismiss", (dialog, which) ->
                        updateFlag(flag, "dismissed", moderatorId))
                .show();
    }

    private void confirmHide(
            DocumentReference report,
            DocumentReference flag,
            String moderatorId
    ) {
        new AlertDialog.Builder(this)
                .setTitle("Hide this listing?")
                .setMessage(
                        "It will be removed from active community results. Its report history and Cloudinary media are retained."
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Hide listing", (dialog, which) ->
                        hideListing(report, flag, moderatorId))
                .show();
    }

    private void updateFlag(
            DocumentReference flag,
            String status,
            String moderatorId
    ) {
        flag.update(
                "status", status,
                "reviewedAt", FieldValue.serverTimestamp(),
                "reviewedBy", moderatorId
        ).addOnSuccessListener(unused -> reloadAfterAction("Flag dismissed."))
                .addOnFailureListener(error -> showActionFailure("Could not dismiss this flag", error));
    }

    private void hideListing(
            DocumentReference report,
            DocumentReference flag,
            String moderatorId
    ) {
        WriteBatch batch = firestore.batch();
        batch.update(
                report,
                "status", "resolved",
                "moderationAction", "hidden",
                "moderatedAt", FieldValue.serverTimestamp(),
                "moderatedBy", moderatorId,
                "updatedAt", FieldValue.serverTimestamp()
        );
        batch.update(
                flag,
                "status", "removed",
                "reviewedAt", FieldValue.serverTimestamp(),
                "reviewedBy", moderatorId
        );
        batch.commit()
                .addOnSuccessListener(unused ->
                        reloadAfterAction("Listing hidden from active community results."))
                .addOnFailureListener(error -> showActionFailure(
                        "Could not hide this listing",
                        error
                ));
    }

    private void reloadAfterAction(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            loadDashboardData(user.getUid());
        }
    }

    private void openReport(DocumentSnapshot report) {
        Intent intent = new Intent(this, ItemDetailsActivity.class);
        intent.putExtra("reportId", report.getId());
        intent.putExtra("itemType", nonEmpty(report.getString("type"), ""));
        intent.putExtra("itemName", nonEmpty(report.getString("itemName"), ""));
        intent.putExtra("category", nonEmpty(report.getString("category"), ""));
        intent.putExtra("color", nonEmpty(report.getString("color"), ""));
        intent.putExtra("description", nonEmpty(report.getString("description"), ""));
        intent.putExtra("location", nonEmpty(report.getString("location"), ""));
        intent.putExtra("date", nonEmpty(report.getString("date"), ""));
        intent.putExtra("status", nonEmpty(report.getString("status"), ""));
        intent.putExtra("currentLocation", nonEmpty(report.getString("currentLocation"), ""));
        startActivity(intent);
    }

    private void showLoadFailure(String subject, Exception error) {
        Toast.makeText(
                this,
                "Could not load " + subject + ": " + error.getLocalizedMessage(),
                Toast.LENGTH_LONG
        ).show();
    }

    private void showActionFailure(String action, Exception error) {
        Toast.makeText(
                this,
                action + ": " + error.getLocalizedMessage(),
                Toast.LENGTH_LONG
        ).show();
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private void addTopMargin(LinearLayout parent, View child, int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.topMargin = dp(marginDp);
        parent.addView(child, params);
    }

    private void addButton(LinearLayout parent, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0,
                dp(42),
                1
        );
        params.setMarginEnd(dp(4));
        parent.addView(button, params);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}
