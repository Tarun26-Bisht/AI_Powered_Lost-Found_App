package com.example.lostfoundai;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.text.DateFormat;
import java.util.Date;

public class NotificationInboxActivity extends AppCompatActivity {

    public static final String EXTRA_NOTIFICATION_ID = "notificationId";

    private TextView loadingText;
    private TextView emptyText;
    private TextView notificationPermissionHint;
    private LinearLayout notificationsContainer;
    private ListenerRegistration notificationsListener;
    private ActivityResultLauncher<String> notificationPermissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> updatePermissionHint()
        );
        setContentView(R.layout.activity_notification_inbox);

        loadingText = findViewById(R.id.loadingText);
        emptyText = findViewById(R.id.emptyText);
        notificationPermissionHint = findViewById(R.id.notificationPermissionHint);
        notificationsContainer = findViewById(R.id.notificationsContainer);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        View settingsButton = findViewById(R.id.settingsButton);
        if (settingsButton != null) {
            settingsButton.setOnClickListener(v ->
                    startActivity(new Intent(this, NotificationSettingsActivity.class)));
        }
        notificationPermissionHint.setOnClickListener(v -> requestNotificationPermission());
        LostFoundMessagingService.createNotificationChannel(this);
        updatePermissionHint();

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Intent login = new Intent(this, LoginActivity.class);
            login.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(login);
            finish();
            return;
        }
        FcmTokenManager.register(this);
        startListening();
    }

    @Override
    protected void onStart() {
        super.onStart();
        startListening();
    }

    @Override
    protected void onStop() {
        if (notificationsListener != null) {
            notificationsListener.remove();
            notificationsListener = null;
        }
        super.onStop();
    }

    private void startListening() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null || notificationsListener != null || isFinishing() || isDestroyed()) {
            return;
        }
        loadingText.setVisibility(View.VISIBLE);
        notificationsListener = FirebaseFirestore.getInstance()
                .collection("notifications")
                .whereEqualTo("userId", uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .addSnapshotListener(this, (snapshot, error) -> {
                    loadingText.setVisibility(View.GONE);
                    if (error != null) {
                        emptyText.setText("Notifications could not be loaded. Please try again.");
                        emptyText.setVisibility(View.VISIBLE);
                        Toast.makeText(
                                this,
                                "Could not load notifications: " + error.getLocalizedMessage(),
                                Toast.LENGTH_LONG
                        ).show();
                        return;
                    }
                    if (snapshot == null) {
                        return;
                    }
                    notificationsContainer.removeAllViews();
                    emptyText.setVisibility(
                            snapshot.isEmpty() ? View.VISIBLE : View.GONE
                    );
                    emptyText.setText(
                            "No notifications yet. Match, claim, and chat updates will appear here."
                    );
                    for (DocumentSnapshot notification : snapshot.getDocuments()) {
                        notificationsContainer.addView(createNotificationCard(notification));
                    }
                    markOpenedNotificationRead(snapshot.getDocuments());
                });
    }

    private View createNotificationCard(DocumentSnapshot notification) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        GradientDrawable background = new GradientDrawable();
        background.setColor(Boolean.TRUE.equals(notification.getBoolean("read"))
                ? Color.WHITE
                : Color.rgb(235, 244, 255));
        background.setCornerRadius(dp(16));
        background.setStroke(dp(1), Color.rgb(226, 234, 244));
        card.setBackground(background);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = dp(10);
        card.setLayoutParams(cardParams);

        String title = notification.getString("title");
        TextView titleView = text(
                title == null || title.trim().isEmpty() ? "LostFoundAI update" : title,
                16,
                Color.rgb(29, 45, 69),
                true
        );
        card.addView(titleView);

        String body = notification.getString("body");
        TextView bodyView = text(
                body == null || body.trim().isEmpty() ? "You have a new update." : body,
                14,
                Color.rgb(91, 104, 122),
                false
        );
        addTopMargin(card, bodyView, 6);

        Timestamp createdAt = notification.getTimestamp("createdAt");
        if (createdAt != null) {
            TextView time = text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(new Date(createdAt.toDate().getTime())),
                    12,
                    Color.rgb(116, 132, 154),
                    false
            );
            addTopMargin(card, time, 8);
        }

        MaterialButton openButton = new MaterialButton(this);
        String type = notification.getString("type");
        openButton.setText("chat".equals(type)
                ? "OPEN CHAT"
                : ("match".equals(type) || "nearby".equals(type)) ? "VIEW REPORT" : "VIEW MY CLAIMS");
        openButton.setOnClickListener(v -> openNotification(notification));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        buttonParams.topMargin = dp(6);
        openButton.setLayoutParams(buttonParams);
        card.addView(openButton);
        return card;
    }

    private void openNotification(DocumentSnapshot notification) {
        String type = notification.getString("type");
        if ("match".equals(type) || "nearby".equals(type)) {
            openMatchedReport(notification);
            return;
        }
        String claimId = notification.getString("claimId");
        if ("chat".equals(type) && claimId != null && !claimId.trim().isEmpty()) {
            Intent chat = new Intent(this, ClaimChatActivity.class);
            chat.putExtra(ClaimChatActivity.EXTRA_CLAIM_ID, claimId);
            startActivity(chat);
        } else {
            startActivity(new Intent(this, MyClaimsActivity.class));
        }
        markRead(notification);
    }

    private void openMatchedReport(DocumentSnapshot notification) {
        String reportId = notification.getString("reportId");
        if (reportId == null || reportId.trim().isEmpty()) {
            Toast.makeText(this, "This match notification has no report link.", Toast.LENGTH_LONG)
                    .show();
            return;
        }
        FirebaseFirestore.getInstance()
                .collection("reports")
                .document(reportId)
                .get()
                .addOnSuccessListener(report -> {
                    if (!report.exists()) {
                        Toast.makeText(
                                this,
                                "That report is no longer available.",
                                Toast.LENGTH_LONG
                        ).show();
                        markRead(notification);
                        return;
                    }
                    Intent details = new Intent(this, ItemDetailsActivity.class);
                    details.putExtra("reportId", report.getId());
                    details.putExtra("itemType", value(report, "type"));
                    details.putExtra("itemName", value(report, "itemName"));
                    details.putExtra("category", value(report, "category"));
                    details.putExtra("color", value(report, "color"));
                    details.putExtra("description", value(report, "description"));
                    details.putExtra("location", value(report, "location"));
                    details.putExtra("date", value(report, "date"));
                    details.putExtra("status", value(report, "status"));
                    details.putExtra("currentLocation", value(report, "currentLocation"));
                    startActivity(details);
                    markRead(notification);
                })
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not open the matched report: " + error.getLocalizedMessage(),
                        Toast.LENGTH_LONG
                ).show());
    }

    private String value(DocumentSnapshot report, String field) {
        String value = report.getString(field);
        return value == null ? "" : value;
    }

    private void markOpenedNotificationRead(Iterable<DocumentSnapshot> notifications) {
        String openedId = getIntent().getStringExtra(EXTRA_NOTIFICATION_ID);
        if (openedId == null) {
            return;
        }
        for (DocumentSnapshot notification : notifications) {
            if (openedId.equals(notification.getId())
                    && !Boolean.TRUE.equals(notification.getBoolean("read"))) {
                markRead(notification);
                getIntent().removeExtra(EXTRA_NOTIFICATION_ID);
                break;
            }
        }
    }

    private void markRead(DocumentSnapshot notification) {
        if (Boolean.TRUE.equals(notification.getBoolean("read"))) {
            return;
        }
        notification.getReference().update("read", true)
                .addOnFailureListener(error -> Toast.makeText(
                        this,
                        "Could not mark the notification as read.",
                        Toast.LENGTH_SHORT
                ).show());
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void updatePermissionHint() {
        boolean permissionRequired = Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(
                        this,
                        Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED;
        notificationPermissionHint.setVisibility(
                permissionRequired ? View.VISIBLE : View.GONE
        );
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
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

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
