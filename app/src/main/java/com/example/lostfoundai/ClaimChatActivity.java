package com.example.lostfoundai;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;

import java.text.DateFormat;
import java.util.HashMap;
import java.util.Map;

public class ClaimChatActivity extends AppCompatActivity {

    public static final String EXTRA_CLAIM_ID =
            "com.example.lostfoundai.CLAIM_ID";
    private static final int MAX_MESSAGE_LENGTH = 2000;

    private TextView chatTitle;
    private TextView chatStatus;
    private LinearLayout messagesContainer;
    private ScrollView messagesScroll;
    private EditText messageInput;
    private MaterialButton sendButton;
    private FirebaseUser currentUser;
    private DocumentReference claimReference;
    private ListenerRegistration messagesListener;
    private boolean authorized;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_claim_chat);

        chatTitle = findViewById(R.id.chatTitle);
        chatStatus = findViewById(R.id.chatStatus);
        messagesContainer = findViewById(R.id.messagesContainer);
        messagesScroll = findViewById(R.id.messagesScroll);
        messageInput = findViewById(R.id.messageInput);
        sendButton = findViewById(R.id.sendButton);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        sendButton.setOnClickListener(v -> sendMessage());

        currentUser = FirebaseAuth.getInstance().getCurrentUser();
        String claimId = getIntent().getStringExtra(EXTRA_CLAIM_ID);
        if (currentUser == null) {
            Toast.makeText(this, "Sign in to open this conversation.", Toast.LENGTH_LONG)
                    .show();
            finish();
            return;
        }
        if (claimId == null || claimId.trim().isEmpty()) {
            showUnavailable("This conversation could not be opened.");
            return;
        }

        claimReference = FirebaseFirestore.getInstance()
                .collection("claims")
                .document(claimId);
        sendButton.setEnabled(false);
        chatStatus.setText("Checking claim access…");
        claimReference.get()
                .addOnSuccessListener(this::authorizeClaim)
                .addOnFailureListener(error -> showUnavailable(
                        "Could not load this claim. Check your connection and try again."
                ));
    }

    @Override
    protected void onStart() {
        super.onStart();
        startListeningForMessages();
    }

    @Override
    protected void onStop() {
        if (messagesListener != null) {
            messagesListener.remove();
            messagesListener = null;
        }
        super.onStop();
    }

    private void authorizeClaim(DocumentSnapshot claim) {
        if (!claim.exists()) {
            showUnavailable("This claim is no longer available.");
            return;
        }
        String status = claim.getString("status");
        if (!"Pending".equalsIgnoreCase(status)
                && !"Under Review".equalsIgnoreCase(status)
                && !"Approved".equalsIgnoreCase(status)
                && !"Returned".equalsIgnoreCase(status)) {
            showUnavailable("Chat is not available for this claim.");
            return;
        }

        String claimantId = claim.getString("claimantId");
        String ownerId = claim.getString("reportOwnerId");
        if (ownerId == null || ownerId.trim().isEmpty()) {
            String reportId = claim.getString("reportId");
            if (reportId == null || reportId.trim().isEmpty()) {
                showUnavailable("This claim is missing its report reference.");
                return;
            }
            FirebaseFirestore.getInstance()
                    .collection("reports")
                    .document(reportId)
                    .get()
                    .addOnSuccessListener(report -> {
                        if (!report.exists()) {
                            showUnavailable("The item report is no longer available.");
                            return;
                        }
                        finishAuthorization(claim, claimantId, report.getString("userId"));
                    })
                    .addOnFailureListener(error -> showUnavailable(
                            "Could not verify the report owner."
                    ));
            return;
        }
        finishAuthorization(claim, claimantId, ownerId);
    }

    private void finishAuthorization(
            DocumentSnapshot claim,
            String claimantId,
            String ownerId
    ) {
        String uid = currentUser.getUid();
        if (claimantId == null
                || ownerId == null
                || (!uid.equals(claimantId) && !uid.equals(ownerId))) {
            showUnavailable("Only the claimant and finder can open this conversation.");
            return;
        }

        authorized = true;
        String reportName = claim.getString("reportName");
        chatTitle.setText(
                reportName == null || reportName.trim().isEmpty()
                        ? "Arrange a safe return"
                        : reportName
        );
        chatStatus.setText(
                "Private to the claimant and finder. Messaging does not approve the claim."
        );
        sendButton.setEnabled(true);
        startListeningForMessages();
    }

    private void startListeningForMessages() {
        if (!authorized || claimReference == null || messagesListener != null
                || isFinishing() || isDestroyed()) {
            return;
        }

        messagesListener = claimReference.collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limitToLast(100)
                .addSnapshotListener(this, (snapshot, error) -> {
                    if (error != null) {
                        chatStatus.setText(
                                "Messages could not be loaded. Please try again."
                        );
                        Toast.makeText(
                                this,
                                "Could not load chat messages.",
                                Toast.LENGTH_LONG
                        ).show();
                        return;
                    }
                    if (snapshot == null) {
                        return;
                    }
                    renderMessages(snapshot.getDocuments());
                });
    }

    private void renderMessages(Iterable<DocumentSnapshot> messages) {
        messagesContainer.removeAllViews();
        int count = 0;
        for (DocumentSnapshot message : messages) {
            String text = message.getString("text");
            String senderId = message.getString("senderId");
            if (text == null || senderId == null) {
                continue;
            }
            messagesContainer.addView(createMessageBubble(message, text, senderId));
            count++;
        }
        if (count == 0) {
            TextView empty = new TextView(this);
            empty.setText("No messages yet. Start with a brief note about the item.");
            empty.setTextColor(getColor(R.color.text_secondary));
            empty.setPadding(dp(16), dp(12), dp(16), dp(12));
            messagesContainer.addView(empty);
        }
        messagesScroll.post(() -> messagesScroll.fullScroll(View.FOCUS_DOWN));
    }

    private View createMessageBubble(
            DocumentSnapshot message,
            String text,
            String senderId
    ) {
        boolean ownMessage = currentUser.getUid().equals(senderId);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(ownMessage ? Gravity.END : Gravity.START);

        TextView bubble = new TextView(this);
        bubble.setMaxWidth(dp(300));
        bubble.setPadding(dp(14), dp(10), dp(14), dp(8));
        bubble.setTextColor(getColor(
                ownMessage ? R.color.white : R.color.dashboard_ink
        ));
        bubble.setBackground(roundBackground(
                getColor(ownMessage
                        ? R.color.dashboard_blue_dark
                        : R.color.white)
        ));

        Timestamp sentAt = message.getTimestamp("createdAt");
        String time = sentAt == null
                ? ""
                : DateFormat.getTimeInstance(DateFormat.SHORT)
                .format(sentAt.toDate());
        bubble.setText(
                (ownMessage ? "You" : "Other participant")
                        + "\n" + text
                        + (time.isEmpty() ? "" : "\n" + time)
        );

        LinearLayout.LayoutParams bubbleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bubbleParams.bottomMargin = dp(8);
        bubbleParams.leftMargin = dp(36);
        bubbleParams.rightMargin = dp(36);
        row.addView(bubble, bubbleParams);
        return row;
    }

    private void sendMessage() {
        String text = messageInput.getText().toString().trim();
        if (text.isEmpty()) {
            messageInput.setError("Write a message first.");
            messageInput.requestFocus();
            return;
        }
        if (text.length() > MAX_MESSAGE_LENGTH) {
            messageInput.setError("Keep messages under 2,000 characters.");
            messageInput.requestFocus();
            return;
        }
        if (!authorized || currentUser == null || claimReference == null) {
            showUnavailable("This conversation is not available.");
            return;
        }

        sendButton.setEnabled(false);
        Map<String, Object> message = new HashMap<>();
        message.put("senderId", currentUser.getUid());
        message.put("text", text);
        message.put("createdAt", FieldValue.serverTimestamp());
        claimReference.collection("messages")
                .add(message)
                .addOnSuccessListener(reference -> {
                    messageInput.setText("");
                    sendButton.setEnabled(true);
                })
                .addOnFailureListener(error -> {
                    sendButton.setEnabled(true);
                    Toast.makeText(
                            this,
                            "Message was not sent. Check your connection and claim access.",
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private void showUnavailable(String message) {
        authorized = false;
        sendButton.setEnabled(false);
        chatStatus.setText(message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private android.graphics.drawable.GradientDrawable roundBackground(int color) {
        android.graphics.drawable.GradientDrawable background =
                new android.graphics.drawable.GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(18));
        return background;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
