package com.example.notifly;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.example.notifly.databinding.ActivityIncomingCallBinding;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

public class IncomingCallActivity extends AppCompatActivity {

    private ActivityIncomingCallBinding binding;
    private FirebaseFirestore db;
    private ListenerRegistration callListener;

    private String callId;
    private String callerId;
    private String callerName;
    private String callerAvatar;
    private String chatId;
    private boolean isVideo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityIncomingCallBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        db = FirebaseFirestore.getInstance();
        callId = getIntent().getStringExtra(CallActivity.EXTRA_CALL_ID);
        callerId = getIntent().getStringExtra(CallActivity.EXTRA_PEER_ID);
        callerName = getIntent().getStringExtra(CallActivity.EXTRA_PEER_NAME);
        callerAvatar = getIntent().getStringExtra(CallActivity.EXTRA_PEER_AVATAR);
        chatId = getIntent().getStringExtra(CallActivity.EXTRA_CHAT_ID);
        isVideo = getIntent().getBooleanExtra(CallActivity.EXTRA_IS_VIDEO, false);

        if (callId == null || callId.isEmpty()) {
            finish();
            return;
        }

        if (callerName == null || callerName.trim().isEmpty()) {
            callerName = getString(R.string.default_user_name);
        }

        binding.tvIncomingCallerName.setText(callerName);
        binding.tvIncomingCallType.setText(isVideo ? R.string.call_incoming_video : R.string.call_incoming_audio);

        if (callerAvatar != null && !callerAvatar.isEmpty()) {
            Glide.with(this)
                    .load(callerAvatar)
                    .circleCrop()
                    .placeholder(R.drawable.default_avatar)
                    .error(R.drawable.default_avatar)
                    .into(binding.ivIncomingAvatar);
        } else {
            Glide.with(this).load(R.drawable.default_avatar).circleCrop().into(binding.ivIncomingAvatar);
        }

        UiHelper.applyPressEffect(binding.btnAcceptCall);
        UiHelper.applyPressEffect(binding.btnDeclineCall);

        binding.btnAcceptCall.setOnClickListener(v -> acceptCall());
        binding.btnDeclineCall.setOnClickListener(v -> declineCall());

        listenForCallCancellation();
    }

    private void listenForCallCancellation() {
        callListener = db.collection("calls").document(callId)
                .addSnapshotListener(this, (doc, error) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (doc == null || !doc.exists()) {
                        CallNotificationHelper.cancelCallNotification(this, callId);
                        finish();
                        return;
                    }
                    String status = doc.getString("status");
                    if (status != null && !"ringing".equals(status)) {
                        CallNotificationHelper.cancelCallNotification(this, callId);
                        finish();
                    }
                });
    }

    private void acceptCall() {
        if (callListener != null) {
            callListener.remove();
            callListener = null;
        }
        CallNotificationHelper.cancelCallNotification(this, callId);
        Intent intent = new Intent(this, CallActivity.class);
        intent.putExtra(CallActivity.EXTRA_CALL_ID, callId);
        intent.putExtra(CallActivity.EXTRA_PEER_ID, callerId);
        intent.putExtra(CallActivity.EXTRA_PEER_NAME, callerName);
        intent.putExtra(CallActivity.EXTRA_PEER_AVATAR, callerAvatar);
        intent.putExtra(CallActivity.EXTRA_CHAT_ID, chatId);
        intent.putExtra(CallActivity.EXTRA_IS_VIDEO, isVideo);
        intent.putExtra(CallActivity.EXTRA_IS_CALLER, false);
        startActivity(intent);
        UiHelper.applyOpenTransition(this);
        finish();
    }

    private void declineCall() {
        CallNotificationHelper.cancelCallNotification(this, callId);
        db.collection("calls").document(callId).update("status", "rejected");
        finish();
        UiHelper.applyCloseTransition(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (callListener != null) {
            callListener.remove();
            callListener = null;
        }
    }
}
