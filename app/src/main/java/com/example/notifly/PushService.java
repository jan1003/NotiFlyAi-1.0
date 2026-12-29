package com.example.notifly;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import java.util.Map;

public class PushService extends FirebaseMessagingService {

    private static final String TAG = "PushService";
    private static final String CHANNEL_ID = "notify_channel_id";

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    @Override
    public void onNewToken(@NonNull String token) {
        super.onNewToken(token);
        Log.d(TAG, "FCM token refreshed");
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage remoteMessage) {
        super.onMessageReceived(remoteMessage);

        Map<String, String> data = remoteMessage.getData();

        // Обработка входящего вызова через FCM (если придёт от сервера/Cloud Function)
        if ("call".equals(data.get("type"))) {
            String callId = data.get("callId");
            String callerId = data.get("callerId");
            String callerName = data.get("callerName");
            String callerAvatar = data.get("callerAvatar");
            String chatId = data.get("chatId");
            boolean isVideo = "true".equalsIgnoreCase(data.get("isVideo"));
            CallNotificationHelper.showIncomingCallNotification(
                    getApplicationContext(), callId, callerId, callerName, callerAvatar, chatId, isVideo
            );
            return;
        }

        String senderName = data.get("senderName");
        String messageText = data.get("text");

        if ((senderName == null || senderName.trim().isEmpty()) && remoteMessage.getNotification() != null) {
            senderName = remoteMessage.getNotification().getTitle();
        }
        if ((messageText == null || messageText.trim().isEmpty()) && remoteMessage.getNotification() != null) {
            messageText = remoteMessage.getNotification().getBody();
        }

        if (senderName == null || senderName.trim().isEmpty()) {
            senderName = getString(R.string.notification_default_sender);
        }
        if (messageText == null) {
            messageText = "";
        }

        int priority = parsePriority(data.get("priority"));
        final String finalSender = senderName;
        final String finalText = messageText;

        if (!isBusyModeEnabled()) {
            showNotification(finalSender, finalText);
        } else {
            NotiFlyAI.shouldNotifyBusyUser(priority, finalText, result -> {
                if (result != null && result.trim().toUpperCase().startsWith("YES")) {
                    showNotification(finalSender, finalText);
                } else {
                    Log.d(TAG, "AI suppressed notification in Busy Mode.");
                }
            });
        }
    }

    private int parsePriority(String rawPriority) {
        if (rawPriority == null || rawPriority.trim().isEmpty()) {
            return 3;
        }
        try {
            return UiHelper.clampPriority(Integer.parseInt(rawPriority.trim()));
        } catch (NumberFormatException e) {
            return 3;
        }
    }

    private boolean isBusyModeEnabled() {
        SharedPreferences prefs = getSharedPreferences("NotiFlyPrefs", MODE_PRIVATE);
        return prefs.getBoolean("IS_BUSY_MODE", false);
    }

    private void showNotification(String title, String body) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "POST_NOTIFICATIONS permission not granted, skipping notification.");
            return;
        }

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_messages),
                NotificationManager.IMPORTANCE_HIGH
        );
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }

        Intent openIntent = new Intent(this, UsersActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(getApplicationContext(), CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notifications)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true);

        NotificationManagerCompat.from(getApplicationContext())
                .notify((int) (System.currentTimeMillis() & 0x7fffffff), builder.build());
    }
}
