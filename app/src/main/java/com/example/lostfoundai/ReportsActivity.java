package com.example.lostfoundai;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

public class ReportsActivity extends AppCompatActivity {

    private TextView reportsSubtitle;
    private TextView lostCountText;
    private TextView foundCountText;
    private TextView activeCountText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reports);

        reportsSubtitle = findViewById(R.id.reportsSubtitle);
        lostCountText = findViewById(R.id.lostCountText);
        foundCountText = findViewById(R.id.foundCountText);
        activeCountText = findViewById(R.id.activeCountText);

        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        findViewById(R.id.lostReportCard).setOnClickListener(v ->
                openSearch("lost"));
        findViewById(R.id.foundReportCard).setOnClickListener(v ->
                openSearch("found"));
        findViewById(R.id.openCommunityMapButton).setOnClickListener(v ->
                startActivity(new Intent(this, ReportMapActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadCommunityCounts();
    }

    private void loadCommunityCounts() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            reportsSubtitle.setText("Sign in to browse community reports.");
            return;
        }

        reportsSubtitle.setText("Loading active community reports…");
        FirebaseFirestore.getInstance()
                .collection("reports")
                .whereEqualTo("status", "active")
                .get()
                .addOnSuccessListener(this::showCounts)
                .addOnFailureListener(error -> {
                    reportsSubtitle.setText(
                            "Community reports could not be loaded."
                    );
                    Toast.makeText(
                            this,
                            "Report loading failed: " + error.getLocalizedMessage(),
                            Toast.LENGTH_LONG
                    ).show();
                });
    }

    private void showCounts(QuerySnapshot reports) {
        int lost = 0;
        int found = 0;
        for (com.google.firebase.firestore.DocumentSnapshot report
                : reports.getDocuments()) {
            String type = report.getString("type");
            if ("lost".equalsIgnoreCase(type)) {
                lost++;
            } else if ("found".equalsIgnoreCase(type)) {
                found++;
            }
        }
        lostCountText.setText(String.valueOf(lost));
        foundCountText.setText(String.valueOf(found));
        activeCountText.setText(String.valueOf(lost + found));
        reportsSubtitle.setText(
                "Browse active reports from your community"
        );
    }

    private void openSearch(String type) {
        Intent intent = new Intent(this, SearchActivity.class);
        intent.putExtra(SearchActivity.EXTRA_REPORT_TYPE_FILTER, type);
        startActivity(intent);
    }
}
