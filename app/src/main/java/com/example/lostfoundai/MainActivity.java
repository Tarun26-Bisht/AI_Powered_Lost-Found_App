package com.example.lostfoundai;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;

public class MainActivity extends AppCompatActivity {

    private static final int SPLASH_DELAY = 1600;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        ImageView logo = findViewById(R.id.appLogo);
        View halo = findViewById(R.id.logoHalo);
        View appName = findViewById(R.id.appName);
        View appTagline = findViewById(R.id.appTagline);
        View loadingProgress = findViewById(R.id.loadingProgress);

        if (logo != null) {
            logo.setScaleX(0.7f);
            logo.setScaleY(0.7f);
            logo.setAlpha(0f);
            logo.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(650)
                    .setInterpolator(new OvershootInterpolator(1.2f))
                    .start();
        }

        if (halo != null) {
            halo.setScaleX(0.5f);
            halo.setScaleY(0.5f);
            halo.setAlpha(0f);
            halo.animate()
                    .scaleX(1.15f)
                    .scaleY(1.15f)
                    .alpha(0.85f)
                    .setDuration(800)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        if (appName != null) {
            appName.setAlpha(0f);
            appName.setTranslationY(20f);
            appName.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(600)
                    .setStartDelay(250)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        if (appTagline != null) {
            appTagline.setAlpha(0f);
            appTagline.setTranslationY(15f);
            appTagline.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(600)
                    .setStartDelay(380)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        }

        if (loadingProgress != null) {
            loadingProgress.setAlpha(0f);
            loadingProgress.animate()
                    .alpha(1f)
                    .setDuration(400)
                    .setStartDelay(500)
                    .start();
        }

        handler.postDelayed(() -> {
            Class<?> destination = FirebaseAuth.getInstance().getCurrentUser() == null
                    ? LoginActivity.class
                    : HomeActivity.class;
            Intent intent = new Intent(MainActivity.this, destination);
            startActivity(intent);
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            finish();
        }, SPLASH_DELAY);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
