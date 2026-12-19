package com.example.lostfoundai;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.Timestamp;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

public class MyClaimsActivity extends AppCompatActivity {

    private TextView loadingText;
    private TextView emptyText;
    private LinearLayout claimsContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_claims);

        loadingText = findViewById(R.id.loadingText);
        emptyText = findViewById(R.id.emptyText);
        claimsContainer = findViewById(R.id.claimsContainer);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadClaims();
    }

    private void loadClaims() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            Intent intent = new Intent(this, LoginActivity.class);
            intent.setFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK
            );
            startActivity(intent);
            finish();
            return;
        }

        loadingText.setVisibility(View.VISIBLE);
        emptyText.setVisibility(View.GONE);
        claimsContainer.removeAllViews();

        FirebaseFirestore.getInstance()
                .collection("claims")
                .whereEqualTo("claimantId", user.getUid())
                .get()
                .addOnSuccessListener(snapshot -> {
                    List<DocumentSnapshot> claims =
                            new ArrayList<>(snapshot.getDocuments());
                    Collections.sort(claims, (first, second) -> {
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

                    loadingText.setVisibility(View.GONE);
                    if (claims.isEmpty()) {
                        emptyText.setText("You have not submitted any claims.");
                        emptyText.setVisibility(View.VISIBLE);
                        return;
                    }
                    for (DocumentSnapshot claim : claims) {
                        claimsContainer.addView(createClaimCard(claim));
                    }
                })
                .addOnFailureListener(error -> {
                    loadingText.setVisibility(View.GONE);
                    emptyText.setText("Unable to load claims. Please try again.");
                    emptyText.setVisibility(View.VISIBLE);
                    Toast.makeText(
                            this,
                            "Could not load claims: " + error.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private View createClaimCard(DocumentSnapshot claim) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(16));
        background.setStroke(dp(1), Color.rgb(230, 230, 238));
        card.setBackground(background);
        card.setElevation(dp(2));

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(12);
        card.setLayoutParams(cardParams);

        String reportName = claim.getString("reportName");
        TextView name = createText(
                reportName == null || reportName.trim().isEmpty()
                        ? "Item claim"
                        : reportName,
                18,
                Color.rgb(35, 35, 50),
                true
        );
        card.addView(name);

        String status = claim.getString("status");
        TextView statusText = createText(
                status == null ? "Pending" : status,
                12,
                statusForeground(status),
                true
        );
        statusText.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable statusBackground = new GradientDrawable();
        statusBackground.setColor(statusSurface(status));
        statusBackground.setCornerRadius(dp(20));
        statusText.setBackground(statusBackground);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = dp(8);
        statusText.setLayoutParams(statusParams);
        card.addView(statusText);

        String reportId = claim.getString("reportId");
        if (reportId != null) {
            FirebaseFirestore.getInstance()
                    .collection("reports")
                    .document(reportId)
                    .get()
                    .addOnSuccessListener(report -> {
                        if (!report.exists()) {
                            TextView missingReport = createText(
                                    "The found report for this item was deleted.",
                                    13,
                                    Color.rgb(170, 55, 55),
                                    false
                            );
                            LinearLayout.LayoutParams missingParams =
                                    new LinearLayout.LayoutParams(
                                            LinearLayout.LayoutParams.MATCH_PARENT,
                                            LinearLayout.LayoutParams.WRAP_CONTENT
                                    );
                            missingParams.topMargin = dp(6);
                            missingReport.setLayoutParams(missingParams);
                            card.addView(missingReport, 2);
                            return;
                        }
                        String currentStatus = report.getString("status");
                        if (currentStatus != null
                                && "active".equalsIgnoreCase(currentStatus)) {
                            return;
                        }
                        TextView reportStatus = createText(
                                "Report status: "
                                        + (currentStatus == null
                                        ? "Unknown"
                                        : currentStatus),
                                13,
                                Color.rgb(95, 95, 110),
                                false
                        );
                        LinearLayout.LayoutParams reportStatusParams =
                                new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT
                                );
                        reportStatusParams.topMargin = dp(6);
                        reportStatus.setLayoutParams(reportStatusParams);
                        card.addView(reportStatus, 2);
                    });
        }

        Timestamp createdAt = claim.getTimestamp("createdAt");
        if (createdAt != null) {
            TextView date = createText(
                    "Submitted " + DateFormat.getDateInstance()
                            .format(new Date(createdAt.toDate().getTime())),
                    13,
                    Color.rgb(95, 95, 110),
                    false
            );
            LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            dateParams.topMargin = dp(6);
            date.setLayoutParams(dateParams);
            card.addView(date);
        }

        TextView verificationLabel = createText(
                "View your private verification details",
                13,
                Color.rgb(37, 99, 235),
                false
        );
        verificationLabel.setBackgroundColor(Color.rgb(239, 246, 255));
        verificationLabel.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        detailParams.topMargin = dp(8);
        verificationLabel.setLayoutParams(detailParams);
        card.addView(verificationLabel);

        String claimStatus = status == null ? "Pending" : status;
        boolean canChat = "Pending".equalsIgnoreCase(claimStatus)
                || "Under Review".equalsIgnoreCase(claimStatus)
                || "Approved".equalsIgnoreCase(claimStatus)
                || "Returned".equalsIgnoreCase(claimStatus);
        if (canChat) {
            MaterialButton chatButton = new MaterialButton(this);
            chatButton.setText("Message finder");
            chatButton.setAllCaps(false);
            chatButton.setTextColor(Color.rgb(50, 121, 219));
            chatButton.setBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
            chatButton.setStrokeColor(
                    ColorStateList.valueOf(Color.rgb(50, 121, 219))
            );
            chatButton.setStrokeWidth(dp(1));
            chatButton.setCornerRadius(dp(12));
            LinearLayout.LayoutParams chatParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );
            chatParams.topMargin = dp(12);
            chatButton.setLayoutParams(chatParams);
            chatButton.setOnClickListener(v -> {
                Intent intent = new Intent(this, ClaimChatActivity.class);
                intent.putExtra(ClaimChatActivity.EXTRA_CLAIM_ID, claim.getId());
                startActivity(intent);
            });
            card.addView(chatButton);
        }

        if ("Approved".equalsIgnoreCase(claimStatus)
                || "Returned".equalsIgnoreCase(claimStatus)) {
            MaterialButton contactButton = new MaterialButton(this);
            contactButton.setText("Share contact with finder");
            contactButton.setAllCaps(false);
            contactButton.setTextColor(Color.WHITE);
            contactButton.setBackgroundTintList(
                    ColorStateList.valueOf(Color.rgb(50, 121, 219))
            );
            contactButton.setCornerRadius(dp(12));
            LinearLayout.LayoutParams contactParams =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );
            contactParams.topMargin = dp(8);
            contactButton.setLayoutParams(contactParams);
            contactButton.setOnClickListener(v -> ClaimContactHelper.show(
                    this,
                    claim.getReference()
            ));
            card.addView(contactButton);

            if ("Approved".equalsIgnoreCase(claimStatus)) {
                MaterialButton handoverButton = new MaterialButton(this);
                handoverButton.setText("Safe QR Handover");
                handoverButton.setAllCaps(false);
                handoverButton.setTextColor(Color.WHITE);
                handoverButton.setBackgroundTintList(
                        ColorStateList.valueOf(Color.rgb(22, 163, 74))
                );
                handoverButton.setCornerRadius(dp(12));
                LinearLayout.LayoutParams handoverParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                        );
                handoverParams.topMargin = dp(8);
                handoverButton.setLayoutParams(handoverParams);
                handoverButton.setOnClickListener(v -> {
                    Intent handoverIntent = new Intent(this, QrHandoverActivity.class);
                    handoverIntent.putExtra(QrHandoverActivity.EXTRA_CLAIM_ID, claim.getId());
                    handoverIntent.putExtra(QrHandoverActivity.EXTRA_ITEM_NAME, claim.getString("reportName"));
                    handoverIntent.putExtra(QrHandoverActivity.EXTRA_INITIAL_TAB, "scan");
                    startActivity(handoverIntent);
                });
                card.addView(handoverButton);
            }
        } else if ("Pending".equalsIgnoreCase(claimStatus)
                || "Under Review".equalsIgnoreCase(claimStatus)) {
            TextView contactHint = createText(
                    "You can message the finder now. Phone sharing unlocks after approval.",
                    13,
                    Color.rgb(95, 95, 110),
                    false
            );
            LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            hintParams.topMargin = dp(8);
            contactHint.setLayoutParams(hintParams);
            card.addView(contactHint);
        }

        MaterialButton deleteClaimButton = new MaterialButton(this);
        deleteClaimButton.setText("Delete / withdraw this claim");
        deleteClaimButton.setAllCaps(false);
        deleteClaimButton.setTextColor(Color.rgb(185, 28, 28));
        deleteClaimButton.setBackgroundTintList(
                ColorStateList.valueOf(Color.rgb(254, 242, 242))
        );
        deleteClaimButton.setStrokeColor(
                ColorStateList.valueOf(Color.rgb(248, 113, 113))
        );
        deleteClaimButton.setStrokeWidth(dp(1));
        deleteClaimButton.setCornerRadius(dp(12));
        LinearLayout.LayoutParams deleteClaimParams =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
        deleteClaimParams.topMargin = dp(8);
        deleteClaimButton.setLayoutParams(deleteClaimParams);
        deleteClaimButton.setOnClickListener(v -> confirmDeleteClaim(claim));
        card.addView(deleteClaimButton);

        card.setOnClickListener(v -> showClaimDetails(claim));
        return card;
    }

    private int statusForeground(String status) {
        if ("Approved".equalsIgnoreCase(status)
                || "Returned".equalsIgnoreCase(status)) {
            return Color.rgb(22, 101, 52);
        }
        if ("Rejected".equalsIgnoreCase(status)) {
            return Color.rgb(185, 28, 28);
        }
        if ("Under Review".equalsIgnoreCase(status)) {
            return Color.rgb(29, 78, 216);
        }
        return Color.rgb(154, 87, 0);
    }

    private int statusSurface(String status) {
        if ("Approved".equalsIgnoreCase(status)
                || "Returned".equalsIgnoreCase(status)) {
            return Color.rgb(220, 252, 231);
        }
        if ("Rejected".equalsIgnoreCase(status)) {
            return Color.rgb(254, 226, 226);
        }
        if ("Under Review".equalsIgnoreCase(status)) {
            return Color.rgb(219, 234, 254);
        }
        return Color.rgb(255, 247, 237);
    }

    private void confirmDeleteClaim(DocumentSnapshot claim) {
        new AlertDialog.Builder(this)
                .setTitle("Delete / withdraw claim?")
                .setMessage(
                        "Are you sure you want to permanently delete this claim from your account? This action cannot be undone."
                )
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete claim", (dialog, which) ->
                        deletePendingClaim(claim))
                .show();
    }

    private void deletePendingClaim(DocumentSnapshot claim) {
        claim.getReference()
                .collection("private")
                .document("verification")
                .delete()
                .addOnCompleteListener(task -> claim.getReference()
                        .delete()
                        .addOnSuccessListener(ignored -> {
                            Toast.makeText(
                                    this,
                                    "Claim deleted successfully.",
                                    Toast.LENGTH_SHORT
                            ).show();
                            loadClaims();
                        })
                        .addOnFailureListener(error -> Toast.makeText(
                                this,
                                "Could not delete the claim: " + error.getLocalizedMessage(),
                                Toast.LENGTH_LONG
                        ).show()));
    }

    private void showClaimDetails(DocumentSnapshot claim) {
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

                    StringBuilder msg = new StringBuilder();
                    msg.append("Status: ").append(status == null ? "Pending" : status).append("\n\n");
                    if (verificationStatus != null && !verificationStatus.isEmpty()) {
                        msg.append("Answer Verification: ")
                           .append("PASSED".equalsIgnoreCase(verificationStatus) ? "✓ Verified" : "✗ Not matched")
                           .append("\n");
                    }
                    if (question != null && !question.isEmpty()) {
                        msg.append("Question: ").append(question).append("\n\n");
                    }
                    msg.append("Verification details:\n")
                       .append(verification == null ? "Not available" : verification);

                    if (proofPhotoUrl != null && !proofPhotoUrl.isEmpty()) {
                        msg.append("\n\n[Proof Photo was submitted]");
                    }

                    AlertDialog.Builder builder = new AlertDialog.Builder(this)
                            .setTitle(claim.getString("reportName") == null
                                    ? "Claim details"
                                    : claim.getString("reportName"))
                            .setMessage(msg.toString())
                            .setPositiveButton("OK", null);

                    if (proofPhotoUrl != null && !proofPhotoUrl.isEmpty()) {
                        builder.setNegativeButton("View Proof Photo", (dialog, which) -> {
                            android.widget.ImageView img = new android.widget.ImageView(this);
                            img.setAdjustViewBounds(true);
                            img.setPadding(dp(16), dp(16), dp(16), dp(16));
                            com.bumptech.glide.Glide.with(this).load(proofPhotoUrl).into(img);
                            new AlertDialog.Builder(this)
                                    .setTitle("Proof Photo")
                                    .setView(img)
                                    .setPositiveButton("Close", null)
                                    .show();
                        });
                    }

                    if ("Approved".equals(status) || "Returned".equals(status)) {
                        builder.setNeutralButton(
                                "Share contact / contact finder",
                                (dialog, which) -> ClaimContactHelper.show(
                                        this,
                                        claim.getReference()
                                )
                        );
                    }
                    builder.show();
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not load private claim details.",
                        Toast.LENGTH_LONG
                ).show());
    }

    private TextView createText(
            String value,
            float size,
            int color,
            boolean bold
    ) {
        TextView textView = new TextView(this);
        textView.setText(value);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        textView.setTextColor(color);
        if (bold) {
            textView.setTypeface(null, Typeface.BOLD);
        }
        return textView;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
