package com.example.lostfoundai;

import android.Manifest;
import android.annotation.SuppressLint;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import android.content.pm.PackageManager;
import android.util.Log;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CurrentLocationHelper {

    private static final String TAG = "CurrentLocationHelper";
    private final AppCompatActivity activity;
    private final FusedLocationProviderClient locationClient;
    private final ActivityResultLauncher<String[]> permissionLauncher;
    private EditText permissionTargetInput;

    public CurrentLocationHelper(AppCompatActivity activity) {
        this.activity = activity;
        this.locationClient = LocationServices.getFusedLocationProviderClient(activity);
        this.permissionLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                this::onPermissionResult
        );
    }

    public void fillWithCurrentArea(EditText input) {
        if (hasLocationPermission()) {
            fetchCurrentLocation(input);
            return;
        }

        permissionTargetInput = input;
        new AlertDialog.Builder(activity)
                .setTitle("Use your approximate location?")
                .setMessage(
                        "Your location is used only now to fill this report. "
                                + "The app does not track you in the background. "
                                + "Review the place before submitting; report locations "
                                + "are visible to signed-in users."
                )
                .setNegativeButton("Cancel", (dialog, which) -> {
                    if (permissionTargetInput == input) {
                        permissionTargetInput = null;
                    }
                    dialog.dismiss();
                })
                .setPositiveButton("Continue", (dialog, which) ->
                        permissionLauncher.launch(new String[]{
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                        }))
                .show();
    }

    private void onPermissionResult(Map<String, Boolean> permissions) {
        EditText input = permissionTargetInput;
        permissionTargetInput = null;
        boolean permissionGranted = Boolean.TRUE.equals(
                permissions.get(Manifest.permission.ACCESS_COARSE_LOCATION)
        ) || Boolean.TRUE.equals(
                permissions.get(Manifest.permission.ACCESS_FINE_LOCATION)
        );
        if (permissionGranted && hasLocationPermission() && input != null) {
            fetchCurrentLocation(input);
        } else {
            showMessage("Location permission was not granted. You can enter a place manually.");
        }
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void fetchCurrentLocation(EditText input) {
        try {
            locationClient.getCurrentLocation(
                    Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                    new CancellationTokenSource().getToken()
            ).addOnSuccessListener(activity, location -> {
                if (location != null) {
                        resolvePlaceName(input, location);
                    return;
                }

                locationClient.getLastLocation()
                        .addOnSuccessListener(activity, lastLocation -> {
                            if (lastLocation == null) {
                                showMessage(
                                        "Could not determine your location. Enter a place manually."
                                );
                            } else {
                                resolvePlaceName(input, lastLocation);
                            }
                        })
                        .addOnFailureListener(activity, this::showLocationError);
            }).addOnFailureListener(activity, this::showLocationError);
        } catch (SecurityException error) {
            showMessage("Location access was denied. Enter a place manually.");
        }
    }

    private void resolvePlaceName(EditText input, Location location) {
        Thread geocodingThread = new Thread(() -> {
            String place = formatApproximateCoordinates(location);
            boolean resolved = false;
            try {
                Geocoder geocoder = new Geocoder(activity, Locale.getDefault());
                List<Address> addresses = geocoder.getFromLocation(
                        location.getLatitude(),
                        location.getLongitude(),
                        1
                );
                if (addresses != null && !addresses.isEmpty()) {
                    Address address = addresses.get(0);
                    String locality = firstNonEmpty(
                            address.getLocality(),
                            address.getSubAdminArea(),
                            address.getAdminArea()
                    );
                    String region = address.getAdminArea();
                    if (!locality.isEmpty()
                            && !region.isEmpty()
                            && !locality.equalsIgnoreCase(region)) {
                        place = locality + ", " + region;
                        resolved = true;
                    } else if (!locality.isEmpty()) {
                        place = locality;
                        resolved = true;
                    }
                }
            } catch (IOException error) {
                Log.w(TAG, "Could not reverse-geocode the current area.", error);
            }

            String result = resolved
                    ? place + " · " + formatApproximateCoordinates(location)
                    : place;
            boolean addressResolved = resolved;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) {
                    return;
                }
                input.setText(result);
                input.setSelection(input.getText().length());
                showMessage(addressResolved
                        ? "Approximate area added. Review it before submitting."
                        : "Address lookup was unavailable. Approximate coordinates were added; "
                        + "review them before submitting.");
            });
        }, "lostfound-location-geocoder");
        geocodingThread.start();
    }

    private String formatApproximateCoordinates(Location location) {
        double latitude = Math.round(location.getLatitude() * 1000d) / 1000d;
        double longitude = Math.round(location.getLongitude() * 1000d) / 1000d;
        return String.format(Locale.US, "%.3f, %.3f (approx.)", latitude, longitude);
    }

    private String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private void showLocationError(Exception error) {
        Log.w(TAG, "Could not obtain the current location.", error);
        showMessage("Could not determine your location. Enter a place manually.");
    }

    private void showMessage(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
