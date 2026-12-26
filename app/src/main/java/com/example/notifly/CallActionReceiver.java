package com.example.notifly;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.google.firebase.firestore.FirebaseFirestore;

public class CallActionReceiver extends BroadcastReceiver {

    public static final String ACTION_DECLINE = "com.example.notifly.ACTION_DECLINE_CALL";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_DECLINE.equals(intent.getAction())) return;
        String callId = intent.getStringExtra(CallActivity.EXTRA_CALL_ID);
        if (callId == null || callId.isEmpty()) return;

        CallNotificationHelper.cancelCallNotification(context, callId);
        FirebaseFirestore.getInstance()
                .collection("calls")
                .document(callId)
                .update("status", "rejected");
    }
}
