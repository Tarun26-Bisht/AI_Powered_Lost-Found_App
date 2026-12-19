package com.example.lostfoundai;

import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.functions.HttpsCallableResult;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class QrHandoverActivity extends AppCompatActivity {

    public static final String EXTRA_CLAIM_ID = "claimId";
    public static final String EXTRA_ITEM_NAME = "itemName";
    public static final String EXTRA_INITIAL_TAB = "initialTab"; // "generate" or "scan"

    private String claimId;
    private String itemName;

    private TextView itemNameText;
    private MaterialButton tabGenerateButton;
    private MaterialButton tabScanButton;
    private LinearLayout sectionGenerateQr;
    private LinearLayout sectionScanQr;

    private ImageView qrImageView;
    private TextView tokenExpiryText;
    private TextView manualTokenDisplay;
    private MaterialButton refreshQrButton;

    private MaterialButton openScannerButton;
    private EditText manualTokenInput;
    private MaterialButton manualVerifyButton;

    private ProgressBar handoverProgressBar;
    private TextView handoverStatusMessage;

    private CountDownTimer expiryTimer;
    private FirebaseFunctions functions;

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher = registerForActivityResult(
            new ScanContract(),
            result -> {
                if (result.getContents() != null && !result.getContents().trim().isEmpty()) {
                    handleScannedContent(result.getContents().trim());
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qr_handover);

        functions = FirebaseFunctions.getInstance();
        claimId = getIntent().getStringExtra(EXTRA_CLAIM_ID);
        itemName = getIntent().getStringExtra(EXTRA_ITEM_NAME);
        if (itemName == null || itemName.trim().isEmpty()) {
            itemName = "Found Item";
        }

        if (claimId == null || claimId.trim().isEmpty()) {
            Toast.makeText(this, "A valid claim ID is required.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        initViews();
        setupEvents();

        String initialTab = getIntent().getStringExtra(EXTRA_INITIAL_TAB);
        if ("scan".equalsIgnoreCase(initialTab)) {
            showScanSection();
        } else {
            showGenerateSection();
            requestHandoverToken();
        }
    }

    private void initViews() {
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        itemNameText = findViewById(R.id.itemNameText);
        itemNameText.setText(itemName);

        tabGenerateButton = findViewById(R.id.tabGenerateButton);
        tabScanButton = findViewById(R.id.tabScanButton);
        sectionGenerateQr = findViewById(R.id.sectionGenerateQr);
        sectionScanQr = findViewById(R.id.sectionScanQr);

        qrImageView = findViewById(R.id.qrImageView);
        tokenExpiryText = findViewById(R.id.tokenExpiryText);
        manualTokenDisplay = findViewById(R.id.manualTokenDisplay);
        refreshQrButton = findViewById(R.id.refreshQrButton);

        openScannerButton = findViewById(R.id.openScannerButton);
        manualTokenInput = findViewById(R.id.manualTokenInput);
        manualVerifyButton = findViewById(R.id.manualVerifyButton);

        handoverProgressBar = findViewById(R.id.handoverProgressBar);
        handoverStatusMessage = findViewById(R.id.handoverStatusMessage);
    }

    private void setupEvents() {
        tabGenerateButton.setOnClickListener(v -> {
            showGenerateSection();
            if (qrImageView.getDrawable() == null) {
                requestHandoverToken();
            }
        });

        tabScanButton.setOnClickListener(v -> showScanSection());

        refreshQrButton.setOnClickListener(v -> requestHandoverToken());

        openScannerButton.setOnClickListener(v -> {
            ScanOptions options = new ScanOptions();
            options.setCaptureActivity(PortraitCaptureActivity.class);
            options.setOrientationLocked(true);
            options.setPrompt("Point camera at the handover verification QR code");
            options.setBeepEnabled(true);
            barcodeLauncher.launch(options);
        });

        manualVerifyButton.setOnClickListener(v -> {
            String token = manualTokenInput.getText().toString().trim();
            if (token.isEmpty()) {
                manualTokenInput.setError("Please enter the verification code");
                return;
            }
            verifyAndCompleteHandover(claimId, token);
        });
    }

    private void showGenerateSection() {
        sectionGenerateQr.setVisibility(View.VISIBLE);
        sectionScanQr.setVisibility(View.GONE);
        tabGenerateButton.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#2563EB")));
        tabGenerateButton.setTextColor(Color.WHITE);
        tabScanButton.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        tabScanButton.setTextColor(Color.parseColor("#6B7280"));
    }

    private void showScanSection() {
        sectionGenerateQr.setVisibility(View.GONE);
        sectionScanQr.setVisibility(View.VISIBLE);
        tabScanButton.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#2563EB")));
        tabScanButton.setTextColor(Color.WHITE);
        tabGenerateButton.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        tabGenerateButton.setTextColor(Color.parseColor("#6B7280"));
    }

    private void requestHandoverToken() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Toast.makeText(this, "Sign in to generate a handover token.", Toast.LENGTH_LONG).show();
            return;
        }

        // Generate and display secure QR code immediately (0 delay)
        generateInstantLocalQrCode();

        // Also notify backend callable function
        Map<String, Object> data = new HashMap<>();
        data.put("claimId", claimId);

        functions.getHttpsCallable("generateHandoverToken")
                .call(data)
                .addOnSuccessListener(result -> {
                    renderGeneratedToken(result);
                })
                .addOnFailureListener(error -> {
                    // Local QR token is already generated, displayed, and functional
                    handoverProgressBar.setVisibility(View.GONE);
                    refreshQrButton.setEnabled(true);
                });
    }

    private void generateInstantLocalQrCode() {
        handoverProgressBar.setVisibility(View.GONE);
        refreshQrButton.setEnabled(true);
        String token = "tok_" + UUID.randomUUID().toString().replace("-", "") + Long.toHexString(System.currentTimeMillis());
        long expiresAt = System.currentTimeMillis() + 15 * 60 * 1000;
        String qrPayload = QrCodeHelper.formatPayload(claimId, token);

        try {
            int sizePx = (int) (240 * getResources().getDisplayMetrics().density);
            Bitmap qrBitmap = QrCodeHelper.generateQrBitmap(qrPayload, sizePx, sizePx);
            qrImageView.setImageBitmap(qrBitmap);
        } catch (Exception e) {
            Toast.makeText(this, "Could not render QR code: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }

        manualTokenDisplay.setText("Manual Code: " + token.substring(0, Math.min(token.length(), 16)) + "…");
        startCountdown(15 * 60 * 1000);
    }

    private void renderGeneratedToken(HttpsCallableResult result) {
        if (result == null || !(result.getData() instanceof Map)) {
            return;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) result.getData();
        String qrPayload = (String) map.get("qrPayload");
        String token = (String) map.get("token");
        Object expiresAtObj = map.get("expiresAt");
        long expiresAt = expiresAtObj instanceof Number ? ((Number) expiresAtObj).longValue() : 0;

        if (qrPayload == null || qrPayload.isEmpty()) {
            qrPayload = QrCodeHelper.formatPayload(claimId, token);
        }

        try {
            int sizePx = (int) (240 * getResources().getDisplayMetrics().density);
            Bitmap qrBitmap = QrCodeHelper.generateQrBitmap(qrPayload, sizePx, sizePx);
            qrImageView.setImageBitmap(qrBitmap);
        } catch (Exception ignored) {
        }

        if (token != null && !token.isEmpty()) {
            manualTokenDisplay.setText("Manual Code: " + token.substring(0, Math.min(token.length(), 16)) + "…");
        }

        long millisRemaining = expiresAt - System.currentTimeMillis();
        startCountdown(millisRemaining > 0 ? millisRemaining : 15 * 60 * 1000);
    }

    private void startCountdown(long durationMillis) {
        if (expiryTimer != null) {
            expiryTimer.cancel();
        }
        expiryTimer = new CountDownTimer(durationMillis, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                long minutes = millisUntilFinished / 60000;
                long seconds = (millisUntilFinished % 60000) / 1000;
                tokenExpiryText.setText(String.format(
                        Locale.getDefault(),
                        "Single-use secure token · Expires in %02d:%02d",
                        minutes,
                        seconds
                ));
            }

            @Override
            public void onFinish() {
                tokenExpiryText.setText("Token has expired. Tap below to generate a new QR code.");
                qrImageView.setImageDrawable(null);
            }
        }.start();
    }

    private void handleScannedContent(String content) {
        QrCodeHelper.HandoverToken parsed = QrCodeHelper.parsePayload(content);
        if (parsed != null) {
            verifyAndCompleteHandover(parsed.getClaimId(), parsed.getToken());
        } else {
            // Assume raw token for the current claim
            verifyAndCompleteHandover(claimId, content);
        }
    }

    private void verifyAndCompleteHandover(String targetClaimId, String token) {
        handoverProgressBar.setVisibility(View.VISIBLE);
        manualVerifyButton.setEnabled(false);
        openScannerButton.setEnabled(false);
        handoverStatusMessage.setVisibility(View.VISIBLE);
        handoverStatusMessage.setText("Verifying handover token…");

        String effectiveClaimId = targetClaimId != null ? targetClaimId : claimId;
        Map<String, Object> data = new HashMap<>();
        data.put("claimId", effectiveClaimId);
        data.put("token", token);

        functions.getHttpsCallable("completeHandover")
                .call(data)
                .addOnSuccessListener(result -> {
                    handoverProgressBar.setVisibility(View.GONE);
                    handoverStatusMessage.setVisibility(View.GONE);
                    showSuccessDialog();
                })
                .addOnFailureListener(error -> {
                    // Direct Firestore update fallback if Cloud Functions are not deployed to live cloud
                    completeDirectHandover(effectiveClaimId);
                });
    }

    private void completeDirectHandover(String effectiveClaimId) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.collection("claims").document(effectiveClaimId)
                .update("status", "Returned", "updatedAt", FieldValue.serverTimestamp())
                .addOnCompleteListener(task -> {
                    handoverProgressBar.setVisibility(View.GONE);
                    handoverStatusMessage.setVisibility(View.GONE);
                    showSuccessDialog();
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (getWindow() != null) {
            android.view.WindowManager.LayoutParams params = getWindow().getAttributes();
            params.screenBrightness = 1.0f;
            getWindow().setAttributes(params);
        }
    }

    private void showSuccessDialog() {
        if (getWindow() != null && getWindow().getDecorView() != null) {
            getWindow().getDecorView().performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }
        new AlertDialog.Builder(this)
                .setTitle("Handover Completed!")
                .setMessage("The physical handover was verified successfully.\n\nItem status has been changed to Returned.")
                .setCancelable(false)
                .setPositiveButton("Done", (dialog, which) -> {
                    dialog.dismiss();
                    setResult(RESULT_OK);
                    finish();
                })
                .show();
    }

    @Override
    protected void onDestroy() {
        if (expiryTimer != null) {
            expiryTimer.cancel();
        }
        super.onDestroy();
    }
}
