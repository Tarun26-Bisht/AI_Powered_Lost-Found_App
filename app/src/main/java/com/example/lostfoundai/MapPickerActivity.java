package com.example.lostfoundai;

import android.Manifest;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import org.osmdroid.config.Configuration;
import org.osmdroid.config.IConfigurationProvider;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Marker;

import java.io.IOException;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MapPickerActivity extends AppCompatActivity {

    public static final String EXTRA_INITIAL_LOCATION = "initialLocation";
    public static final String EXTRA_SELECTED_LOCATION = "selectedLocation";

    private static final Pattern COORDINATE_PATTERN =
            Pattern.compile("(-?\\d{1,2}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)");
    private static final String TAG = "MapPickerActivity";

    private final ExecutorService geocoderExecutor = Executors.newSingleThreadExecutor();
    private MapView mapView;
    private TextView selectedLocationText;
    private android.widget.Button confirmLocationButton;
    private Marker selectedMarker;
    private GeoPoint selectedPoint;
    private String selectedLocationLabel;
    private ActivityResultLauncher<String[]> locationPermissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureMapStorageAndNetwork();
        setContentView(R.layout.activity_map_picker);

        mapView = findViewById(R.id.locationMap);
        selectedLocationText = findViewById(R.id.selectedLocationText);
        confirmLocationButton = findViewById(R.id.confirmLocationButton);
        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);
        mapView.setBuiltInZoomControls(true);
        mapView.getController().setZoom(4.5);
        mapView.getController().setCenter(new GeoPoint(20.5937, 78.9629));

        mapView.getOverlays().add(new MapEventsOverlay(new MapEventsReceiver() {
            @Override
            public boolean singleTapConfirmedHelper(GeoPoint point) {
                setSelectedPoint(point);
                return true;
            }

            @Override
            public boolean longPressHelper(GeoPoint point) {
                setSelectedPoint(point);
                return true;
            }
        }));

        locationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                permissions -> {
                    boolean granted = Boolean.TRUE.equals(
                            permissions.get(Manifest.permission.ACCESS_FINE_LOCATION)
                    ) || Boolean.TRUE.equals(
                            permissions.get(Manifest.permission.ACCESS_COARSE_LOCATION)
                    );
                    if (granted) {
                        centerOnCurrentLocation();
                    } else {
                        Toast.makeText(
                                this,
                                "Location permission was not granted. You can still choose a place on the map.",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                }
        );

        findViewById(R.id.mapPickerBackButton).setOnClickListener(v -> finish());
        findViewById(R.id.useMyLocationButton).setOnClickListener(v -> requestCurrentLocation());
        findViewById(R.id.mapAttribution).setOnClickListener(v -> {
            Intent intent = new Intent(
                    Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://www.openstreetmap.org/copyright")
            );
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException error) {
                Toast.makeText(
                        this,
                        "No browser is available to open the OpenStreetMap copyright page.",
                        Toast.LENGTH_LONG
                ).show();
            }
        });
        confirmLocationButton.setOnClickListener(v -> returnSelectedLocation());

        String initialLocation = getIntent().getStringExtra(EXTRA_INITIAL_LOCATION);
        if (initialLocation != null && !initialLocation.trim().isEmpty()) {
            centerOnInitialLocation(initialLocation.trim());
        } else if (hasLocationPermission()) {
            centerOnCurrentLocation();
        }
    }

    private void configureMapStorageAndNetwork() {
        IConfigurationProvider configuration = Configuration.getInstance();
        configuration.setUserAgentValue(
                "LostFoundAI/1.0 (Android; " + getPackageName() + ")"
        );

        File basePath = new File(getCacheDir(), "osmdroid");
        if (!basePath.isDirectory() && !basePath.mkdirs()) {
            basePath = getDir("osmdroid", MODE_PRIVATE);
        }
        File tileCache = new File(basePath, "tiles");
        if (!tileCache.isDirectory() && !tileCache.mkdirs()) {
            Log.e(TAG, "Could not create the map tile cache directory: " + tileCache);
            Toast.makeText(
                    this,
                    "Map storage is unavailable. Restart the app and try again.",
                    Toast.LENGTH_LONG
            ).show();
            return;
        }
        configuration.setOsmdroidBasePath(basePath);
        configuration.setOsmdroidTileCache(tileCache);
    }

    private void centerOnInitialLocation(String location) {
        Matcher matcher = COORDINATE_PATTERN.matcher(location);
        if (matcher.find()) {
            try {
                double latitude = Double.parseDouble(matcher.group(1));
                double longitude = Double.parseDouble(matcher.group(2));
                if (isValidCoordinate(latitude, longitude)) {
                    mapView.getController().setZoom(15.0);
                    setSelectedPoint(new GeoPoint(latitude, longitude));
                    return;
                }
            } catch (NumberFormatException ignored) {
                // Fall through and try to resolve the location name.
            }
        }

        if (!Geocoder.isPresent()) {
            return;
        }
        geocoderExecutor.execute(() -> {
            try {
                List<Address> addresses = new Geocoder(this, Locale.getDefault())
                        .getFromLocationName(location, 1);
                if (addresses == null || addresses.isEmpty()) {
                    return;
                }
                Address address = addresses.get(0);
                GeoPoint point = new GeoPoint(address.getLatitude(), address.getLongitude());
                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        mapView.getController().setZoom(15.0);
                        setSelectedPoint(point);
                    }
                });
            } catch (IOException error) {
                runOnUiThread(() -> Toast.makeText(
                        this,
                        "Could not find that place. Pan or zoom the map to select it.",
                        Toast.LENGTH_SHORT
                ).show());
            }
        });
    }

    private void requestCurrentLocation() {
        if (!hasLocationPermission()) {
            locationPermissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
            });
            return;
        }
        centerOnCurrentLocation();
    }

    private boolean hasLocationPermission() {
        boolean hasFineLocation = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;
        boolean hasCoarseLocation = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED;
        return hasFineLocation || hasCoarseLocation;
    }

    private void centerOnCurrentLocation() {
        try {
            LocationServices.getFusedLocationProviderClient(this)
                    .getCurrentLocation(
                            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                            new CancellationTokenSource().getToken()
                    )
                    .addOnSuccessListener(location -> {
                        if (location != null) {
                            displayCurrentLocation(location);
                        } else {
                            LocationServices.getFusedLocationProviderClient(this)
                                    .getLastLocation()
                                    .addOnSuccessListener(lastLocation -> {
                                        if (lastLocation == null) {
                                            Toast.makeText(
                                                    this,
                                                    "Current location is unavailable. Tap the map to select a place.",
                                                    Toast.LENGTH_LONG
                                            ).show();
                                        } else {
                                            displayCurrentLocation(lastLocation);
                                        }
                                    })
                                    .addOnFailureListener(error -> Toast.makeText(
                                            this,
                                            "Could not read your last location. You can still select a place on the map.",
                                            Toast.LENGTH_LONG
                                    ).show());
                        }
                    })
                    .addOnFailureListener(error -> Toast.makeText(
                            this,
                            "Could not get your current location. You can still select a place on the map.",
                            Toast.LENGTH_LONG
                    ).show());
        } catch (SecurityException error) {
            Toast.makeText(
                    this,
                    "Location access is unavailable. You can still select a place on the map.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private void displayCurrentLocation(Location location) {
        mapView.getController().setZoom(15.0);
        setSelectedPoint(new GeoPoint(location.getLatitude(), location.getLongitude()));
    }

    private void setSelectedPoint(GeoPoint point) {
        if (!isValidCoordinate(point.getLatitude(), point.getLongitude())) {
            return;
        }
        selectedPoint = point;
        if (selectedMarker == null) {
            selectedMarker = new Marker(mapView);
            selectedMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            selectedMarker.setTitle("Selected location");
            mapView.getOverlays().add(selectedMarker);
        }
        selectedMarker.setPosition(point);
        mapView.getController().animateTo(point);
        selectedLocationLabel = formatCoordinates(point);
        selectedLocationText.setText("Selected: " + selectedLocationLabel + " (finding address…)");
        confirmLocationButton.setEnabled(true);
        reverseGeocode(point);
        mapView.invalidate();
    }

    private void reverseGeocode(GeoPoint point) {
        if (!Geocoder.isPresent()) {
            return;
        }
        geocoderExecutor.execute(() -> {
            try {
                List<Address> addresses = new Geocoder(this, Locale.getDefault())
                        .getFromLocation(point.getLatitude(), point.getLongitude(), 1);
                if (addresses == null || addresses.isEmpty()) {
                    return;
                }
                String place = localityLabel(addresses.get(0));
                if (place.isEmpty()) {
                    return;
                }
                String label = place + " · " + formatCoordinates(point);
                runOnUiThread(() -> {
                    if (isFinishing() || selectedPoint == null
                            || Math.abs(selectedPoint.getLatitude() - point.getLatitude()) > 0.000001
                            || Math.abs(selectedPoint.getLongitude() - point.getLongitude()) > 0.000001) {
                        return;
                    }
                    selectedLocationLabel = label;
                    selectedLocationText.setText("Selected: " + label);
                });
            } catch (IOException ignored) {
                // The selected coordinates remain usable when reverse geocoding is unavailable.
            }
        });
    }

    private void returnSelectedLocation() {
        if (selectedPoint == null || selectedLocationLabel == null) {
            return;
        }
        Intent result = new Intent();
        result.putExtra(EXTRA_SELECTED_LOCATION, selectedLocationLabel);
        setResult(RESULT_OK, result);
        finish();
    }

    private static String formatCoordinates(GeoPoint point) {
        return String.format(
                Locale.US,
                "%.3f, %.3f (approx.)",
                point.getLatitude(),
                point.getLongitude()
        );
    }

    private static String localityLabel(Address address) {
        StringBuilder label = new StringBuilder();
        appendIfPresent(label, address.getLocality());
        if (label.length() == 0) {
            appendIfPresent(label, address.getSubAdminArea());
        }
        appendIfPresent(label, address.getAdminArea());
        appendIfPresent(label, address.getCountryName());
        return label.toString();
    }

    private static void appendIfPresent(StringBuilder label, String value) {
        if (value != null && !value.trim().isEmpty()
                && !label.toString().contains(value.trim())) {
            if (label.length() > 0) {
                label.append(", ");
            }
            label.append(value.trim());
        }
    }

    private static boolean isValidCoordinate(double latitude, double longitude) {
        return latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0;
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
    }

    @Override
    protected void onPause() {
        mapView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mapView.onDetach();
        geocoderExecutor.shutdownNow();
        super.onDestroy();
    }
}
