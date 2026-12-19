package com.example.lostfoundai;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class NotificationSettingsActivity extends AppCompatActivity {

    private static final Pattern COORD_PATTERN = Pattern.compile("(-?\\d{1,2}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)");

    private SwitchMaterial nearbyAlertsSwitch;
    private TextView selectedLocationDisplay;
    private MaterialButton useCurrentLocationBtn;
    private MaterialButton chooseLocationOnMapBtn;
    private MaterialButton savePreferencesButton;
    private ProgressBar saveProgressBar;

    private CurrentLocationHelper locationHelper;
    private ActivityResultLauncher<Intent> mapPickerLauncher;

    private Double alertLatitude = null;
    private Double alertLongitude = null;
    private String alertLocationName = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notification_settings);

        locationHelper = new CurrentLocationHelper(this);
        mapPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                        Intent data = result.getData();
                        String label = data.getStringExtra(MapPickerActivity.EXTRA_SELECTED_LOCATION);
                        if (label != null && !label.isEmpty()) {
                            alertLocationName = label;
                            selectedLocationDisplay.setText(alertLocationName);
                            parseCoordinatesFromText(label);
                        }
                    }
                }
        );

        initViews();
        setupListeners();
        loadExistingPreferences();
    }

    private void initViews() {
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        nearbyAlertsSwitch = findViewById(R.id.nearbyAlertsSwitch);
        selectedLocationDisplay = findViewById(R.id.selectedLocationDisplay);
        useCurrentLocationBtn = findViewById(R.id.useCurrentLocationBtn);
        chooseLocationOnMapBtn = findViewById(R.id.chooseLocationOnMapBtn);
        savePreferencesButton = findViewById(R.id.savePreferencesButton);
        saveProgressBar = findViewById(R.id.saveProgressBar);
    }

    private void setupListeners() {
        nearbyAlertsSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            float alpha = isChecked ? 1.0f : 0.6f;
            findViewById(R.id.locationConfigCard).setAlpha(alpha);
            useCurrentLocationBtn.setEnabled(isChecked);
            chooseLocationOnMapBtn.setEnabled(isChecked);
        });

        useCurrentLocationBtn.setOnClickListener(v -> {
            EditText dummy = new EditText(this);
            dummy.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    if (s != null && s.length() > 0) {
                        String text = s.toString();
                        alertLocationName = text;
                        selectedLocationDisplay.setText(text);
                        parseCoordinatesFromText(text);
                    }
                }
            });
            locationHelper.fillWithCurrentArea(dummy);
        });

        chooseLocationOnMapBtn.setOnClickListener(v -> {
            Intent intent = new Intent(this, MapPickerActivity.class);
            if (alertLocationName != null) {
                intent.putExtra(MapPickerActivity.EXTRA_INITIAL_LOCATION, alertLocationName);
            }
            mapPickerLauncher.launch(intent);
        });

        savePreferencesButton.setOnClickListener(v -> savePreferences());
    }

    private void parseCoordinatesFromText(String text) {
        if (text == null) return;
        Matcher m = COORD_PATTERN.matcher(text);
        if (m.find()) {
            try {
                alertLatitude = Double.parseDouble(m.group(1));
                alertLongitude = Double.parseDouble(m.group(2));
            } catch (Exception ignored) {}
        }
    }

    private void loadExistingPreferences() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            return;
        }
        String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        saveProgressBar.setVisibility(View.VISIBLE);

        FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .collection("settings")
                .document("nearby")
                .get()
                .addOnSuccessListener(document -> {
                    saveProgressBar.setVisibility(View.GONE);
                    if (document.exists()) {
                        Boolean enabled = document.getBoolean("nearbyEnabled");
                        nearbyAlertsSwitch.setChecked(Boolean.TRUE.equals(enabled));

                        Double lat = document.getDouble("latitude");
                        Double lon = document.getDouble("longitude");
                        String name = document.getString("locationName");

                        if (lat != null && lon != null) {
                            alertLatitude = lat;
                            alertLongitude = lon;
                            alertLocationName = name != null ? name : String.format(java.util.Locale.US, "%.3f, %.3f (approx.)", lat, lon);
                            selectedLocationDisplay.setText(alertLocationName);
                        }
                    }
                })
                .addOnFailureListener(error -> saveProgressBar.setVisibility(View.GONE));
    }

    private void savePreferences() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            Toast.makeText(this, "Sign in to save preferences.", Toast.LENGTH_SHORT).show();
            return;
        }
        String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        boolean enabled = nearbyAlertsSwitch.isChecked();

        if (enabled && (alertLatitude == null || alertLongitude == null)) {
            Toast.makeText(this, "Please select an alert location or disable nearby alerts.", Toast.LENGTH_LONG).show();
            return;
        }

        saveProgressBar.setVisibility(View.VISIBLE);
        savePreferencesButton.setEnabled(false);

        Map<String, Object> settings = new HashMap<>();
        settings.put("userId", uid);
        settings.put("nearbyEnabled", enabled);
        settings.put("radiusKm", 2.0); // 2 km radius default
        if (alertLatitude != null) settings.put("latitude", alertLatitude);
        if (alertLongitude != null) settings.put("longitude", alertLongitude);
        if (alertLocationName != null) settings.put("locationName", alertLocationName);
        settings.put("updatedAt", FieldValue.serverTimestamp());

        FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .collection("settings")
                .document("nearby")
                .set(settings, SetOptions.merge())
                .addOnSuccessListener(unused -> {
                    saveProgressBar.setVisibility(View.GONE);
                    savePreferencesButton.setEnabled(true);
                    Toast.makeText(this, "Nearby notification preferences saved!", Toast.LENGTH_LONG).show();
                    finish();
                })
                .addOnFailureListener(error -> {
                    saveProgressBar.setVisibility(View.GONE);
                    savePreferencesButton.setEnabled(true);
                    Toast.makeText(this, "Could not save preferences: " + error.getLocalizedMessage(), Toast.LENGTH_LONG).show();
                });
    }
}
