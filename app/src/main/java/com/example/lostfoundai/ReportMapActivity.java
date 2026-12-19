package com.example.lostfoundai;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import org.osmdroid.config.Configuration;
import org.osmdroid.config.IConfigurationProvider;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ReportMapActivity extends AppCompatActivity {

    private static final Pattern APPROXIMATE_COORDINATES = Pattern.compile(
            "(-?\\d{1,2}\\.\\d{1,3})\\s*,\\s*(-?\\d{1,3}\\.\\d{1,3})\\s*\\(approx\\.\\)",
            Pattern.CASE_INSENSITIVE
    );

    private MapView mapView;
    private TextView mapStatusText;
    private TextView mapEmptyText;
    private MaterialButtonToggleGroup mapFilterGroup;
    private final List<DocumentSnapshot> activeReports = new ArrayList<>();
    private final List<Marker> reportMarkers = new ArrayList<>();
    private String selectedType = "all";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureMapStorage();
        setContentView(R.layout.activity_report_map);

        mapView = findViewById(R.id.reportMap);
        mapStatusText = findViewById(R.id.mapStatusText);
        mapEmptyText = findViewById(R.id.mapEmptyText);
        mapFilterGroup = findViewById(R.id.mapFilterGroup);

        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);
        mapView.setBuiltInZoomControls(true);
        mapView.getController().setZoom(5.5);
        mapView.getController().setCenter(new GeoPoint(20.5937, 78.9629));

        findViewById(R.id.mapBackButton).setOnClickListener(v -> finish());
        findViewById(R.id.mapAttribution).setOnClickListener(v -> openAttribution());
        mapFilterGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            if (checkedId == R.id.mapFilterLost) {
                selectedType = "lost";
            } else if (checkedId == R.id.mapFilterFound) {
                selectedType = "found";
            } else {
                selectedType = "all";
            }
            renderMarkers();
        });

        loadReports();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) {
            mapView.onResume();
        }
    }

    @Override
    protected void onPause() {
        if (mapView != null) {
            mapView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (mapView != null) {
            mapView.onDetach();
        }
        super.onDestroy();
    }

    private void configureMapStorage() {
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

    private void loadReports() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            mapStatusText.setText("Sign in to browse report locations.");
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        mapStatusText.setText("Loading approximate report locations…");
        FirebaseFirestore.getInstance()
                .collection("reports")
                .whereEqualTo("status", "active")
                .get()
                .addOnSuccessListener(this::onReportsLoaded)
                .addOnFailureListener(error -> {
                    mapStatusText.setText("Report locations could not be loaded.");
                    mapEmptyText.setText(
                            "Please check your connection and try opening the community map again."
                    );
                    mapEmptyText.setVisibility(TextView.VISIBLE);
                    Toast.makeText(
                            this,
                            "Could not load report locations: "
                                    + error.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private void onReportsLoaded(QuerySnapshot snapshot) {
        activeReports.clear();
        activeReports.addAll(snapshot.getDocuments());
        renderMarkers();
    }

    private void renderMarkers() {
        mapView.getOverlays().removeAll(reportMarkers);
        reportMarkers.clear();

        List<GeoPoint> visiblePoints = new ArrayList<>();
        for (DocumentSnapshot report : activeReports) {
            String type = value(report, "type");
            if (!"lost".equalsIgnoreCase(type) && !"found".equalsIgnoreCase(type)) {
                continue;
            }
            if (!"all".equals(selectedType)
                    && !selectedType.equalsIgnoreCase(type)) {
                continue;
            }

            GeoPoint point = approximatePoint(value(report, "location"));
            if (point == null) {
                continue;
            }
            visiblePoints.add(point);
            addReportMarker(report, point, type);
        }

        mapEmptyText.setVisibility(visiblePoints.isEmpty()
                ? TextView.VISIBLE
                : TextView.GONE);
        if (activeReports.isEmpty()) {
            mapStatusText.setText("No active community reports yet.");
            mapEmptyText.setText(
                    "There are no active reports to show. Create a lost or found report to get started."
            );
        } else if (visiblePoints.isEmpty()) {
            mapStatusText.setText("No approximate map pins in this view.");
            mapEmptyText.setText(
                    "Only locations selected on the map or filled as an approximate area are shown here. Text-only locations stay off the map."
            );
        } else {
            mapStatusText.setText(String.format(
                    Locale.getDefault(),
                    "Showing %d approximate location%s · tap a pin for details",
                    visiblePoints.size(),
                    visiblePoints.size() == 1 ? "" : "s"
            ));
            centerOnPoints(visiblePoints);
        }
        mapView.invalidate();
    }

    private void addReportMarker(
            DocumentSnapshot report,
            GeoPoint point,
            String type
    ) {
        Marker marker = new Marker(mapView);
        marker.setPosition(point);
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        String itemName = value(report, "itemName");
        marker.setTitle(itemName.isEmpty() ? "Community report" : itemName);
        marker.setSnippet(
                ("lost".equalsIgnoreCase(type) ? "LOST" : "FOUND")
                        + " · Approximate location · "
                        + nonEmpty(value(report, "category"), "Other")
        );
        Drawable icon = ContextCompat.getDrawable(
                this,
                "lost".equalsIgnoreCase(type)
                        ? R.drawable.ic_map_pin_lost
                        : R.drawable.ic_map_pin_found
        );
        if (icon != null) {
            marker.setIcon(icon);
        }
        marker.setOnMarkerClickListener((clickedMarker, map) -> {
            openReport(report);
            return true;
        });
        mapView.getOverlays().add(marker);
        reportMarkers.add(marker);
    }

    private void centerOnPoints(List<GeoPoint> points) {
        double latitude = 0;
        double longitude = 0;
        for (GeoPoint point : points) {
            latitude += point.getLatitude();
            longitude += point.getLongitude();
        }
        mapView.getController().setCenter(new GeoPoint(
                latitude / points.size(),
                longitude / points.size()
        ));
        mapView.getController().setZoom(points.size() == 1 ? 12.0 : 5.5);
    }

    private GeoPoint approximatePoint(String location) {
        Matcher matcher = APPROXIMATE_COORDINATES.matcher(location);
        if (!matcher.find()) {
            return null;
        }
        try {
            double latitude = Double.parseDouble(matcher.group(1));
            double longitude = Double.parseDouble(matcher.group(2));
            if (latitude < -90 || latitude > 90
                    || longitude < -180 || longitude > 180) {
                return null;
            }
            return new GeoPoint(latitude, longitude);
        } catch (NumberFormatException error) {
            return null;
        }
    }

    private void openReport(DocumentSnapshot report) {
        Intent intent = new Intent(this, ItemDetailsActivity.class);
        intent.putExtra("reportId", report.getId());
        intent.putExtra("itemType", value(report, "type"));
        intent.putExtra("itemName", value(report, "itemName"));
        intent.putExtra("category", value(report, "category"));
        intent.putExtra("color", value(report, "color"));
        intent.putExtra("description", value(report, "description"));
        intent.putExtra("location", value(report, "location"));
        intent.putExtra("date", value(report, "date"));
        intent.putExtra("status", value(report, "status"));
        startActivity(intent);
    }

    private void openAttribution() {
        Intent intent = new Intent(
                Intent.ACTION_VIEW,
                android.net.Uri.parse("https://www.openstreetmap.org/copyright")
        );
        try {
            startActivity(intent);
        } catch (android.content.ActivityNotFoundException error) {
            Toast.makeText(
                    this,
                    "No browser is available to open the map attribution.",
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    private String value(DocumentSnapshot report, String field) {
        String value = report.getString(field);
        return value == null ? "" : value.trim();
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }
}
