package com.example.notifly;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

public final class CallNotificationHelper {

    private static final String TAG = "CallNotifHelper";
    private static final String CHANNEL_ID = "NotiFlyCalls";

    private CallNotificationHelper() { }

    public static void showIncomingCallNotification(Context context, String callId, String callerId,
                                                    String callerName, String callerAvatar,
                                                    String chatId, boolean isVideo) {
        if (callId == null || callId.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted");
            return;
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_calls),
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription(context.getString(R.string.notification_channel_calls));
            channel.enableVibration(true);
            channel.setLockscreenVisibility(NotificationCompat.VISIBILITY_PUBLIC);
            manager.createNotificationChannel(channel);
        }

        int notifId = callId.hashCode();
        String safeName = (callerName != null && !callerName.trim().isEmpty())
                ? callerName
                : context.getString(R.string.default_user_name);

        Intent incomingIntent = new Intent(context, IncomingCallActivity.class);
        incomingIntent.putExtra(CallActivity.EXTRA_CALL_ID, callId);
        incomingIntent.putExtra(CallActivity.EXTRA_PEER_ID, callerId);
        incomingIntent.putExtra(CallActivity.EXTRA_PEER_NAME, safeName);
        incomingIntent.putExtra(CallActivity.EXTRA_PEER_AVATAR, callerAvatar);
        incomingIntent.putExtra(CallActivity.EXTRA_CHAT_ID, chatId);
        incomingIntent.putExtra(CallActivity.EXTRA_IS_VIDEO, isVideo);
        incomingIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);

        PendingIntent fullScreenPi = PendingIntent.getActivity(
                context, notifId, incomingIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent acceptIntent = new Intent(context, CallActivity.class);
        acceptIntent.putExtra(CallActivity.EXTRA_CALL_ID, callId);
        acceptIntent.putExtra(CallActivity.EXTRA_PEER_ID, callerId);
        acceptIntent.putExtra(CallActivity.EXTRA_PEER_NAME, safeName);
        acceptIntent.putExtra(CallActivity.EXTRA_PEER_AVATAR, callerAvatar);
        acceptIntent.putExtra(CallActivity.EXTRA_CHAT_ID, chatId);
        acceptIntent.putExtra(CallActivity.EXTRA_IS_VIDEO, isVideo);
        acceptIntent.putExtra(CallActivity.EXTRA_IS_CALLER, false);
        acceptIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);

        PendingIntent acceptPi = PendingIntent.getActivity(
                context, notifId + 1, acceptIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent declineIntent = new Intent(context, CallActionReceiver.class);
        declineIntent.setAction(CallActionReceiver.ACTION_DECLINE);
        declineIntent.putExtra(CallActivity.EXTRA_CALL_ID, callId);
        PendingIntent declinePi = PendingIntent.getBroadcast(
                context, notifId + 2, declineIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String callType = context.getString(isVideo ? R.string.call_incoming_video : R.string.call_incoming_audio);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(isVideo ? R.drawable.ic_videocam : R.drawable.ic_call)
                .setContentTitle(safeName)
                .setContentText(callType)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(fullScreenPi)
                .setFullScreenIntent(fullScreenPi, true)
                .addAction(R.drawable.ic_call_end, context.getString(R.string.call_decline), declinePi)
                .addAction(R.drawable.ic_call, context.getString(R.string.call_accept), acceptPi);

        NotificationManagerCompat.from(context).notify(notifId, builder.build());
    }

    public static void cancelCallNotification(Context context, String callId) {
        if (callId == null || callId.isEmpty()) return;
        NotificationManagerCompat.from(context).cancel(callId.hashCode());
    }
}
