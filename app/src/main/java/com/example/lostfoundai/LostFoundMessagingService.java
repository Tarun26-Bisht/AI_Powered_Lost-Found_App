package com.example.lostfoundai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import android.Manifest;
import android.content.pm.PackageManager;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

public class LostFoundMessagingService extends FirebaseMessagingService {

    private static final String CHANNEL_ID = "lost_found_updates";
    private static final String TAG = "LostFoundMessaging";

    @Override
    public void onNewToken(String token) {
        FcmTokenManager.saveToken(this, token);
    }

    @Override
    public void onMessageReceived(RemoteMessage message) {
        Map<String, String> data = message.getData();
        String title = message.getNotification() == null
                ? data.get("title")
                : message.getNotification().getTitle();
        String body = message.getNotification() == null
                ? data.get("body")
                : message.getNotification().getBody();
        if (title == null || title.trim().isEmpty()) {
            title = getString(R.string.app_name);
        }
        if (body == null || body.trim().isEmpty()) {
            body = "You have a new update.";
        }
        showNotification(this, title, body, data.get("notificationId"), data.get("reportId"));
    }

    static void createNotificationChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Lost and found updates",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            channel.setDescription("Potential matches, claim, chat, and report updates.");
            manager.createNotificationChannel(channel);
        }
    }

    private static void showNotification(
            Context context,
            String title,
            String body,
            String notificationId,
            String reportId
    ) {
        createNotificationChannel(context);
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED) {
            Log.i(TAG, "Notification was received while notification permission is denied.");
            return;
        }
        Intent intent;
        if (reportId != null && !reportId.trim().isEmpty()) {
            intent = new Intent(context, ItemDetailsActivity.class);
            intent.putExtra("reportId", reportId.trim());
        } else {
            intent = new Intent(context, NotificationInboxActivity.class);
        }
        if (notificationId != null) {
            intent.putExtra(NotificationInboxActivity.EXTRA_NOTIFICATION_ID, notificationId);
        }
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                notificationId == null ? 0 : notificationId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build();
        try {
            NotificationManagerCompat.from(context).notify(
                    notificationId == null ? (int) System.currentTimeMillis()
                            : notificationId.hashCode(),
                    notification
            );
        } catch (SecurityException error) {
            Log.w(TAG, "Notification permission is not available.", error);
        }
    }

    static void displayForegroundMessage(
            Context context,
            String title,
            String body,
            String notificationId
    ) {
        showNotification(
                context.getApplicationContext(),
                title,
                body,
                notificationId,
                null
        );
    }
}
