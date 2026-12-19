package com.example.lostfoundai;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.text.DateFormat;
import java.util.Date;

public class AdminClaimsActivity extends AppCompatActivity {

    private TextView adminAccessText;
    private TextView loadingText;
    private TextView emptyText;
    private LinearLayout claimsContainer;
    private ListenerRegistration claimsListener;
    private boolean adminAccessVerified;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_claims);
        adminAccessText = findViewById(R.id.adminAccessText);
        loadingText = findViewById(R.id.loadingText);
        emptyText = findViewById(R.id.emptyText);
        claimsContainer = findViewById(R.id.claimsContainer);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        verifyAdministratorAccess();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (adminAccessVerified) {
            loadClaims();
        }
    }

    @Override
    protected void onStop() {
        if (claimsListener != null) {
            claimsListener.remove();
            claimsListener = null;
        }
        super.onStop();
    }

    private void verifyAdministratorAccess() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            denyAccess("Sign in with an administrator account to review claims.");
            return;
        }
        user.getIdToken(true)
                .addOnSuccessListener(result -> {
                    if (!Boolean.TRUE.equals(result.getClaims().get("admin"))) {
                        denyAccess("This account does not have the trusted admin claim.");
                        return;
                    }
                    adminAccessVerified = true;
                    adminAccessText.setText("Administrator access verified.");
                    loadClaims();
                })
                .addOnFailureListener(error ->
                        denyAccess("Could not verify admin access. Sign in again and retry."));
    }

    private void denyAccess(String message) {
        adminAccessText.setText(message);
        emptyText.setVisibility(View.VISIBLE);
        emptyText.setText("Ask the project administrator to assign the trusted admin claim.");
    }

    private void loadClaims() {
        if (claimsListener != null) {
            return;
        }
        loadingText.setVisibility(View.VISIBLE);
        claimsListener = FirebaseFirestore.getInstance()
                .collection("claims")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(100)
                .addSnapshotListener(this, (snapshot, error) -> {
                    loadingText.setVisibility(View.GONE);
                    if (error != null) {
                        emptyText.setVisibility(View.VISIBLE);
                        emptyText.setText("Claims could not be loaded. Please try again.");
                        Toast.makeText(
                                this,
                                "Admin claim query failed: " + error.getLocalizedMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                        return;
                    }
                    if (snapshot == null) {
                        return;
                    }
                    claimsContainer.removeAllViews();
                    emptyText.setVisibility(snapshot.isEmpty() ? View.VISIBLE : View.GONE);
                    emptyText.setText("No claims to review.");
                    for (DocumentSnapshot claim : snapshot.getDocuments()) {
                        claimsContainer.addView(createClaimCard(claim));
                    }
                });
    }

    private View createClaimCard(DocumentSnapshot claim) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(16));
        background.setStroke(dp(1), Color.rgb(226, 234, 244));
        card.setBackground(background);
        card.setElevation(dp(2));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(10);
        card.setLayoutParams(cardParams);

        String reportName = value(claim, "reportName", "Item claim");
        card.addView(text(reportName, 17, Color.rgb(29, 45, 69), true));
        addStatusBadge(card, value(claim, "status", "Pending"));
        addText(card, "Claimant account ID: "
                        + value(claim, "claimantId", "Unavailable"),
                12, Color.rgb(91, 104, 122), false, 6);

        Timestamp createdAt = claim.getTimestamp("createdAt");
        if (createdAt != null) {
            addText(card, "Submitted " + DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM,
                    DateFormat.SHORT
            ).format(new Date(createdAt.toDate().getTime())),
                    12, Color.rgb(116, 132, 154), false, 6);
        }

        MaterialButton detailsButton = new MaterialButton(this);
        detailsButton.setText("View verification details");
        detailsButton.setAllCaps(false);
        detailsButton.setTextColor(Color.rgb(37, 99, 235));
        detailsButton.setBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
        detailsButton.setStrokeColor(
                ColorStateList.valueOf(Color.rgb(191, 219, 254))
        );
        detailsButton.setStrokeWidth(dp(1));
        detailsButton.setCornerRadius(dp(12));
        detailsButton.setOnClickListener(v -> showVerification(claim));
        addTopMargin(card, detailsButton, 12);

        String status = value(claim, "status", "Pending");
        if ("Pending".equalsIgnoreCase(status)) {
            addAction(card, "Mark under review",
                    () -> updateStatus(claim, "Under Review"));
        }
        if ("Pending".equalsIgnoreCase(status) || "Under Review".equalsIgnoreCase(status)) {
            addAction(card, "Approve claim", () -> confirmStatus(claim, "Approved"));
            addAction(card, "Reject claim", () -> confirmStatus(claim, "Rejected"));
        } else if ("Approved".equalsIgnoreCase(status)) {
            addAction(card, "Safe QR Handover", () -> {
                android.content.Intent handoverIntent = new android.content.Intent(this, QrHandoverActivity.class);
                handoverIntent.putExtra(QrHandoverActivity.EXTRA_CLAIM_ID, claim.getId());
                handoverIntent.putExtra(QrHandoverActivity.EXTRA_ITEM_NAME, value(claim, "reportName", "Item"));
                startActivity(handoverIntent);
            });
        }
        if (claim.getId() != null) {
            card.setOnClickListener(v -> showVerification(claim));
        }
        return card;
    }

    private void showVerification(DocumentSnapshot claim) {
        claim.getReference()
                .collection("private")
                .document("verification")
                .get()
                .addOnSuccessListener(details -> {
                    String status = value(claim, "status", "Pending");
                    String question = details.getString("verificationQuestion");
                    String verificationStatus = details.getString("verificationStatus");
                    String proofPhotoUrl = details.getString("proofPhotoUrl");

                    StringBuilder msg = new StringBuilder();
                    msg.append("Claim status: ").append(status).append("\n");
                    msg.append("Claimant UID: ").append(value(claim, "claimantId", "Unavailable")).append("\n\n");

                    if (verificationStatus != null && !verificationStatus.isEmpty()) {
                        msg.append("Ownership Answer Verification: ")
                           .append("PASSED".equalsIgnoreCase(verificationStatus) ? "✓ VERIFIED (Matched)" : "✗ INCORRECT")
                           .append("\n");
                    }
                    if (question != null && !question.isEmpty()) {
                        msg.append("Question: ").append(question).append("\n\n");
                    }
                    msg.append("Claimant Details:\n")
                       .append(value(details, "verificationInfo", "No verification details were provided."));

                    if (proofPhotoUrl != null && !proofPhotoUrl.isEmpty()) {
                        msg.append("\n\n[Proof Photograph was attached]");
                    }

                    AlertDialog.Builder builder = new AlertDialog.Builder(this)
                            .setTitle(value(claim, "reportName", "Claim verification"))
                            .setMessage(msg.toString())
                            .setPositiveButton("Close", null);

                    if (proofPhotoUrl != null && !proofPhotoUrl.isEmpty()) {
                        builder.setNeutralButton("View Proof Photo", (dialog, which) -> {
                            android.widget.ImageView img = new android.widget.ImageView(this);
                            img.setAdjustViewBounds(true);
                            img.setPadding(dp(16), dp(16), dp(16), dp(16));
                            com.bumptech.glide.Glide.with(this).load(proofPhotoUrl).into(img);
                            new AlertDialog.Builder(this)
                                    .setTitle("Claim Proof Photo")
                                    .setView(img)
                                    .setPositiveButton("Close", null)
                                    .show();
                        });
                    }
                    builder.show();
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not read private verification details.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private void confirmStatus(DocumentSnapshot claim, String status) {
        new AlertDialog.Builder(this)
                .setTitle(status + " claim?")
                .setMessage("Change the claim status to " + status + "?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Confirm", (dialog, which) -> updateStatus(claim, status))
                .show();
    }

    private void updateStatus(DocumentSnapshot claim, String status) {
        if ("Returned".equals(status)) {
            String reportId = claim.getString("reportId");
            if (reportId != null && !reportId.trim().isEmpty()) {
                com.google.firebase.firestore.DocumentReference reportReference =
                        FirebaseFirestore.getInstance()
                                .collection("reports")
                                .document(reportId);
                reportReference.get()
                        .addOnSuccessListener(report ->
                                commitStatusUpdate(
                                        claim,
                                        status,
                                        report.exists() ? reportReference : null
                                ))
                        .addOnFailureListener(error -> Toast.makeText(
                                this,
                                "Could not check the item report before completing the claim.",
                                Toast.LENGTH_LONG
                        ).show());
                return;
            }
        }
        commitStatusUpdate(claim, status, null);
    }

    private void commitStatusUpdate(
            DocumentSnapshot claim,
            String status,
            com.google.firebase.firestore.DocumentReference reportReference
    ) {
        WriteBatch batch = FirebaseFirestore.getInstance().batch();
        batch.update(
                claim.getReference(),
                "status",
                status,
                "updatedAt",
                FieldValue.serverTimestamp()
        );
        if (reportReference != null) {
            batch.update(
                    reportReference,
                    "status",
                    "returned",
                    "updatedAt",
                    FieldValue.serverTimestamp()
            );
        }
        batch.commit()
                .addOnSuccessListener(unused -> Toast.makeText(
                        this,
                        "Claim updated: " + status,
                        Toast.LENGTH_SHORT
                ).show())
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not update claim: " + error.getLocalizedMessage(),
                        Toast.LENGTH_LONG
                ).show());
    }

    private void addAction(LinearLayout card, String label, Runnable action) {
        MaterialButton button = new MaterialButton(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setCornerRadius(dp(12));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        if ("Approve claim".equals(label)) {
            button.setTextColor(Color.WHITE);
            button.setBackgroundTintList(
                    ColorStateList.valueOf(Color.rgb(22, 163, 74))
            );
        } else if ("Reject claim".equals(label)) {
            button.setTextColor(Color.rgb(185, 28, 28));
            button.setBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
            button.setStrokeColor(
                    ColorStateList.valueOf(Color.rgb(254, 202, 202))
            );
            button.setStrokeWidth(dp(1));
        } else {
            button.setTextColor(Color.rgb(37, 99, 235));
            button.setBackgroundTintList(
                    ColorStateList.valueOf(Color.rgb(239, 246, 255))
            );
            button.setStrokeColor(
                    ColorStateList.valueOf(Color.rgb(191, 219, 254))
            );
            button.setStrokeWidth(dp(1));
        }
        button.setOnClickListener(v -> action.run());
        addTopMargin(card, button, 8);
    }

    private void addStatusBadge(LinearLayout card, String status) {
        int foreground;
        int backgroundColor;
        if ("Approved".equalsIgnoreCase(status)
                || "Returned".equalsIgnoreCase(status)) {
            foreground = Color.rgb(22, 101, 52);
            backgroundColor = Color.rgb(220, 252, 231);
        } else if ("Rejected".equalsIgnoreCase(status)) {
            foreground = Color.rgb(185, 28, 28);
            backgroundColor = Color.rgb(254, 226, 226);
        } else if ("Under Review".equalsIgnoreCase(status)) {
            foreground = Color.rgb(29, 78, 216);
            backgroundColor = Color.rgb(219, 234, 254);
        } else {
            foreground = Color.rgb(154, 87, 0);
            backgroundColor = Color.rgb(255, 247, 237);
        }
        TextView badge = text(status, 12, foreground, true);
        badge.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(backgroundColor);
        pill.setCornerRadius(dp(20));
        badge.setBackground(pill);
        addTopMargin(card, badge, 8);
    }

    private void addText(
            LinearLayout parent,
            String value,
            int size,
            int color,
            boolean bold,
            int topMargin
    ) {
        TextView view = text(value, size, color, bold);
        addTopMargin(parent, view, topMargin);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(null, android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private void addTopMargin(LinearLayout parent, View child, int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.topMargin = dp(marginDp);
        child.setLayoutParams(params);
        parent.addView(child);
    }

    private static String value(DocumentSnapshot document, String field, String fallback) {
        String value = document.getString(field);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
