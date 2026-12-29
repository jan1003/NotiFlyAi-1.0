package com.example.notifly;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.example.notifly.UiHelper;
import com.example.notifly.databinding.ActivityCallBinding;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import org.webrtc.AudioSource;
import org.webrtc.AudioTrack;
import org.webrtc.Camera2Enumerator;
import org.webrtc.CameraEnumerator;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.DataChannel;
import org.webrtc.DefaultVideoDecoderFactory;
import org.webrtc.DefaultVideoEncoderFactory;
import org.webrtc.EglBase;
import org.webrtc.IceCandidate;
import org.webrtc.MediaConstraints;
import org.webrtc.MediaStream;
import org.webrtc.PeerConnection;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpReceiver;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.VideoSource;
import org.webrtc.VideoTrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CallActivity extends BaseActivity {

    public static final String EXTRA_CALL_ID = "call_id";
    public static final String EXTRA_PEER_ID = "peer_id";
    public static final String EXTRA_PEER_NAME = "peer_name";
    public static final String EXTRA_PEER_AVATAR = "peer_avatar";
    public static final String EXTRA_CHAT_ID = "chat_id";
    public static final String EXTRA_IS_VIDEO = "is_video";
    public static final String EXTRA_IS_CALLER = "is_caller";

    private static final String TAG = "CallActivity";

    private ActivityCallBinding binding;
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;
    private AudioManager audioManager;
    private int previousAudioMode = AudioManager.MODE_NORMAL;
    private boolean previousSpeakerState = false;

    private String callId;
    private String peerId;
    private String peerName;
    private String peerAvatar;
    private String chatId;
    private boolean isVideo;
    private boolean isCaller;
    private String myUid;

    private EglBase eglBase;
    private PeerConnectionFactory peerConnectionFactory;
    private PeerConnection peerConnection;
    private CameraVideoCapturer videoCapturer;
    private SurfaceTextureHelper surfaceTextureHelper;
    private VideoSource videoSource;
    private AudioSource audioSource;
    private VideoTrack localVideoTrack;
    private AudioTrack localAudioTrack;

    private boolean isMicEnabled = true;
    private boolean isCamEnabled = true;
    private boolean isSpeakerOn = false;
    private boolean callStarted = false;
    private boolean callEnded = false;
    private boolean remoteDescriptionSet = false;
    private final List<IceCandidate> pendingIceCandidates = new ArrayList<>();
    private long connectedStartMs = 0L;

    private DocumentReference callDoc;
    private ListenerRegistration callListener;
    private ListenerRegistration candidatesListener;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable callTimerRunnable = new Runnable() {
        @Override
        public void run() {
            if (callEnded || connectedStartMs == 0L) return;
            long elapsed = System.currentTimeMillis() - connectedStartMs;
            String formatted = MediaCompressor.formatDuration(elapsed);
            binding.tvCallStatus.setText(formatted);
            binding.tvVideoStatusPill.setText(peerName + " · " + formatted);
            handler.postDelayed(this, 1000);
        }
    };

    private final ActivityResultLauncher<String[]> callPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean micOk = Boolean.TRUE.equals(result.get(Manifest.permission.RECORD_AUDIO));
                boolean camOk = !isVideo || Boolean.TRUE.equals(result.get(Manifest.permission.CAMERA));
                if (micOk && camOk) {
                    startWebRtcCall();
                } else {
                    Toast.makeText(this, R.string.call_permission_needed, Toast.LENGTH_SHORT).show();
                    endCall("rejected");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCallBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        if (mAuth.getCurrentUser() == null) {
            finish();
            return;
        }
        myUid = mAuth.getCurrentUser().getUid();

        callId = getIntent().getStringExtra(EXTRA_CALL_ID);
        peerId = getIntent().getStringExtra(EXTRA_PEER_ID);
        peerName = getIntent().getStringExtra(EXTRA_PEER_NAME);
        peerAvatar = getIntent().getStringExtra(EXTRA_PEER_AVATAR);
        chatId = getIntent().getStringExtra(EXTRA_CHAT_ID);
        isVideo = getIntent().getBooleanExtra(EXTRA_IS_VIDEO, false);
        isCaller = getIntent().getBooleanExtra(EXTRA_IS_CALLER, true);

        if (peerId == null || peerId.isEmpty()) {
            finish();
            return;
        }
        if (peerName == null || peerName.trim().isEmpty()) {
            peerName = getString(R.string.default_user_name);
        }
        if (callId == null || callId.isEmpty()) {
            callId = db.collection("calls").document().getId();
        }
        callDoc = db.collection("calls").document(callId);
        CallNotificationHelper.cancelCallNotification(this, callId);

        setupUi();
        requestPermissionsAndStart();
    }

    private void setupUi() {
        binding.tvCallPeerName.setText(peerName);
        binding.tvCallStatus.setText(isCaller ? R.string.call_calling : R.string.call_connecting);
        binding.tvVideoStatusPill.setText(peerName);

        if (peerAvatar != null && !peerAvatar.isEmpty()) {
            Glide.with(this)
                    .load(peerAvatar)
                    .circleCrop()
                    .placeholder(R.drawable.default_avatar)
                    .error(R.drawable.default_avatar)
                    .into(binding.ivCallPeerAvatar);
        } else {
            Glide.with(this).load(R.drawable.default_avatar).circleCrop().into(binding.ivCallPeerAvatar);
        }

        binding.btnToggleCam.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        binding.btnSwitchCam.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        binding.remoteView.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        binding.cardLocalView.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        binding.tvVideoStatusPill.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        if (isVideo) {
            binding.layoutAudioPeer.setVisibility(View.GONE);
        }

        isSpeakerOn = isVideo;
        updateControlTints();

        binding.btnToggleMic.setOnClickListener(v -> {
            isMicEnabled = !isMicEnabled;
            if (localAudioTrack != null) localAudioTrack.setEnabled(isMicEnabled);
            binding.btnToggleMic.setImageResource(isMicEnabled ? R.drawable.ic_mic : R.drawable.ic_mic_off);
            updateControlTints();
        });

        binding.btnToggleCam.setOnClickListener(v -> {
            isCamEnabled = !isCamEnabled;
            if (localVideoTrack != null) localVideoTrack.setEnabled(isCamEnabled);
            binding.btnToggleCam.setImageResource(isCamEnabled ? R.drawable.ic_videocam : R.drawable.ic_videocam_off);
            updateControlTints();
        });

        binding.btnSwitchCam.setOnClickListener(v -> {
            if (videoCapturer != null) {
                videoCapturer.switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
                    @Override
                    public void onCameraSwitchDone(boolean isFrontCamera) {
                        runOnUiThread(() -> {
                            if (binding != null && binding.localView != null) {
                                binding.localView.setMirror(isFrontCamera);
                            }
                        });
                    }

                    @Override
                    public void onCameraSwitchError(String errorDescription) {
                        Log.e(TAG, "Camera switch error: " + errorDescription);
                    }
                });
            }
        });

        binding.btnToggleSpeaker.setOnClickListener(v -> {
            isSpeakerOn = !isSpeakerOn;
            applySpeakerState();
            updateControlTints();
        });

        binding.btnHangUp.setOnClickListener(v -> endCall("ended"));
        UiHelper.applyPressEffect(binding.btnHangUp);
    }

    private void updateControlTints() {
        int active = UiHelper.themeColor(this, R.attr.colorPrimary);
        int neutral = 0x33FFFFFF;
        int muted = UiHelper.themeColor(this, R.attr.colorError);

        binding.btnToggleMic.setBackgroundTintList(ColorStateList.valueOf(isMicEnabled ? neutral : muted));
        binding.btnToggleCam.setBackgroundTintList(ColorStateList.valueOf(isCamEnabled ? neutral : muted));
        binding.btnToggleSpeaker.setBackgroundTintList(ColorStateList.valueOf(isSpeakerOn ? active : neutral));
    }

    private void requestPermissionsAndStart() {
        List<String> needed = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (isVideo && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA);
        }
        if (needed.isEmpty()) {
            startWebRtcCall();
        } else {
            callPermissionLauncher.launch(needed.toArray(new String[0]));
        }
    }

    private void applySpeakerState() {
        if (audioManager == null) return;
        audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
        audioManager.setSpeakerphoneOn(isSpeakerOn);
    }

    private void startWebRtcCall() {
        if (callStarted || callEnded) return;
        callStarted = true;

        if (audioManager != null) {
            previousAudioMode = audioManager.getMode();
            previousSpeakerState = audioManager.isSpeakerphoneOn();
            applySpeakerState();
        }

        eglBase = EglBase.create();
        PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(getApplicationContext())
                        .createInitializationOptions()
        );

        peerConnectionFactory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(eglBase.getEglBaseContext(), true, true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(eglBase.getEglBaseContext()))
                .createPeerConnectionFactory();

        if (isVideo) {
            binding.localView.init(eglBase.getEglBaseContext(), null);
            binding.localView.setMirror(true);
            binding.localView.setZOrderMediaOverlay(true);

            binding.remoteView.init(eglBase.getEglBaseContext(), null);
            binding.remoteView.setMirror(false);
        }

        List<PeerConnection.IceServer> iceServers = buildIceServers();
        PeerConnection.RTCConfiguration rtcConfig = new PeerConnection.RTCConfiguration(iceServers);
        rtcConfig.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN;

        peerConnection = peerConnectionFactory.createPeerConnection(rtcConfig, new PeerConnection.Observer() {
            @Override
            public void onSignalingChange(PeerConnection.SignalingState signalingState) { }

            @Override
            public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || callEnded) return;
                    if (state == PeerConnection.IceConnectionState.CONNECTED
                            || state == PeerConnection.IceConnectionState.COMPLETED) {
                        if (connectedStartMs == 0L) {
                            connectedStartMs = System.currentTimeMillis();
                            handler.post(callTimerRunnable);
                        }
                    } else if (state == PeerConnection.IceConnectionState.FAILED) {
                        Toast.makeText(CallActivity.this, R.string.call_failed, Toast.LENGTH_SHORT).show();
                        endCall("ended");
                    }
                });
            }

            @Override
            public void onIceConnectionReceivingChange(boolean b) { }

            @Override
            public void onIceGatheringChange(PeerConnection.IceGatheringState iceGatheringState) { }

            @Override
            public void onIceCandidate(IceCandidate iceCandidate) {
                if (callEnded) return;
                Map<String, Object> cand = new HashMap<>();
                cand.put("sdpMid", iceCandidate.sdpMid);
                cand.put("sdpMLineIndex", iceCandidate.sdpMLineIndex);
                cand.put("candidate", iceCandidate.sdp);
                String collection = isCaller ? "offerCandidates" : "answerCandidates";
                callDoc.collection(collection).add(cand);
            }

            @Override
            public void onIceCandidatesRemoved(IceCandidate[] iceCandidates) { }

            @Override
            public void onAddStream(MediaStream mediaStream) {
                if (isVideo && mediaStream.videoTracks != null && !mediaStream.videoTracks.isEmpty()) {
                    VideoTrack remoteVideo = mediaStream.videoTracks.get(0);
                    runOnUiThread(() -> {
                        if (!callEnded && !isDestroyed()) {
                            remoteVideo.addSink(binding.remoteView);
                        }
                    });
                }
            }

            @Override
            public void onRemoveStream(MediaStream mediaStream) { }

            @Override
            public void onDataChannel(DataChannel dataChannel) { }

            @Override
            public void onRenegotiationNeeded() { }

            @Override
            public void onAddTrack(RtpReceiver rtpReceiver, MediaStream[] mediaStreams) {
                if (isVideo && rtpReceiver.track() instanceof VideoTrack) {
                    VideoTrack remoteVideo = (VideoTrack) rtpReceiver.track();
                    runOnUiThread(() -> {
                        if (!callEnded && !isDestroyed()) {
                            remoteVideo.addSink(binding.remoteView);
                        }
                    });
                }
            }
        });

        audioSource = peerConnectionFactory.createAudioSource(new MediaConstraints());
        localAudioTrack = peerConnectionFactory.createAudioTrack("AUDIO_" + myUid, audioSource);
        peerConnection.addTrack(localAudioTrack, Collections.singletonList("STREAM_" + myUid));

        if (isVideo) {
            videoCapturer = createCameraCapturer();
            if (videoCapturer != null) {
                surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglBase.getEglBaseContext());
                videoSource = peerConnectionFactory.createVideoSource(false);
                videoCapturer.initialize(surfaceTextureHelper, getApplicationContext(), videoSource.getCapturerObserver());
                videoCapturer.startCapture(640, 480, 24);
                localVideoTrack = peerConnectionFactory.createVideoTrack("VIDEO_" + myUid, videoSource);
                localVideoTrack.addSink(binding.localView);
                peerConnection.addTrack(localVideoTrack, Collections.singletonList("STREAM_" + myUid));
            }
        }

        if (isCaller) {
            initiateCallerSignaling();
        } else {
            initiateCalleeSignaling();
        }
    }

    /**
     * Используются только бесплатные публичные STUN-серверы Google.
     * Для звонков через строгие мобильные NAT при необходимости можно добавить TURN сюда.
     */
    private List<PeerConnection.IceServer> buildIceServers() {
        List<PeerConnection.IceServer> list = new ArrayList<>();
        list.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer());
        list.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer());
        return list;
    }

    private CameraVideoCapturer createCameraCapturer() {
        CameraEnumerator enumerator = new Camera2Enumerator(this);
        for (String name : enumerator.getDeviceNames()) {
            if (enumerator.isFrontFacing(name)) {
                return enumerator.createCapturer(name, null);
            }
        }
        for (String name : enumerator.getDeviceNames()) {
            if (!enumerator.isFrontFacing(name)) {
                return enumerator.createCapturer(name, null);
            }
        }
        return null;
    }

    private void initiateCallerSignaling() {
        MediaConstraints constraints = new MediaConstraints();
        constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
        constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", isVideo ? "true" : "false"));

        peerConnection.createOffer(new SimpleSdpObserver() {
            @Override
            public void onCreateSuccess(SessionDescription sdp) {
                peerConnection.setLocalDescription(new SimpleSdpObserver(), sdp);

                db.collection("users").document(myUid).get().addOnSuccessListener(userDoc -> {
                    if (callEnded) return;
                    String myName = userDoc.getString("name");
                    String myAvatar = userDoc.getString("avatarUrl");

                    Map<String, Object> offerMap = new HashMap<>();
                    offerMap.put("type", sdp.type.canonicalForm());
                    offerMap.put("sdp", sdp.description);

                    Map<String, Object> callData = new HashMap<>();
                    callData.put("callId", callId);
                    callData.put("callerId", myUid);
                    callData.put("callerName", myName != null ? myName : getString(R.string.default_user_name));
                    callData.put("callerAvatar", myAvatar != null ? myAvatar : "");
                    callData.put("calleeId", peerId);
                    callData.put("calleeName", peerName);
                    callData.put("calleeAvatar", peerAvatar != null ? peerAvatar : "");
                    callData.put("chatId", chatId != null ? chatId : "");
                    callData.put("isVideo", isVideo);
                    callData.put("status", "ringing");
                    callData.put("offer", offerMap);
                    callData.put("createdAt", FieldValue.serverTimestamp());

                    callDoc.set(callData).addOnFailureListener(e -> {
                        Log.e(TAG, "Failed to create call doc", e);
                        endCall("ended");
                    });
                });
            }
        }, constraints);

        listenRemoteCandidates("answerCandidates");
        callListener = callDoc.addSnapshotListener(this, (snapshot, error) -> {
            if (isFinishing() || isDestroyed() || callEnded || snapshot == null || !snapshot.exists()) return;
            String status = snapshot.getString("status");
            if ("rejected".equals(status)) {
                Toast.makeText(this, R.string.call_rejected, Toast.LENGTH_SHORT).show();
                finishCallLocally();
                return;
            }
            if ("ended".equals(status)) {
                Toast.makeText(this, R.string.call_ended, Toast.LENGTH_SHORT).show();
                finishCallLocally();
                return;
            }
            Object rawAnswer = snapshot.get("answer");
            if (!remoteDescriptionSet && rawAnswer instanceof Map) {
                //noinspection unchecked
                Map<String, Object> answerMap = (Map<String, Object>) rawAnswer;
                String sdpStr = (String) answerMap.get("sdp");
                if (sdpStr != null) {
                    remoteDescriptionSet = true;
                    SessionDescription answer = new SessionDescription(SessionDescription.Type.ANSWER, sdpStr);
                    peerConnection.setRemoteDescription(new SimpleSdpObserver() {
                        @Override
                        public void onSetSuccess() {
                            drainPendingIceCandidates();
                        }
                    }, answer);
                }
            }
        });
    }

    private void initiateCalleeSignaling() {
        callDoc.update("status", "accepted");
        callDoc.get().addOnSuccessListener(this, snapshot -> {
            if (isFinishing() || isDestroyed() || callEnded || !snapshot.exists()) {
                finishCallLocally();
                return;
            }
            Object rawOffer = snapshot.get("offer");
            if (!(rawOffer instanceof Map)) {
                endCall("ended");
                return;
            }
            //noinspection unchecked
            Map<String, Object> offerMap = (Map<String, Object>) rawOffer;
            String sdpStr = (String) offerMap.get("sdp");
            if (sdpStr == null) {
                endCall("ended");
                return;
            }

            remoteDescriptionSet = true;
            SessionDescription offer = new SessionDescription(SessionDescription.Type.OFFER, sdpStr);
            peerConnection.setRemoteDescription(new SimpleSdpObserver() {
                @Override
                public void onSetSuccess() {
                    drainPendingIceCandidates();
                    MediaConstraints constraints = new MediaConstraints();
                    constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"));
                    constraints.mandatory.add(new MediaConstraints.KeyValuePair("OfferToReceiveVideo", isVideo ? "true" : "false"));

                    peerConnection.createAnswer(new SimpleSdpObserver() {
                        @Override
                        public void onCreateSuccess(SessionDescription answerSdp) {
                            peerConnection.setLocalDescription(new SimpleSdpObserver(), answerSdp);
                            Map<String, Object> answerMap = new HashMap<>();
                            answerMap.put("type", answerSdp.type.canonicalForm());
                            answerMap.put("sdp", answerSdp.description);
                            callDoc.update("answer", answerMap);
                        }
                    }, constraints);
                }
            }, offer);
        });

        listenRemoteCandidates("offerCandidates");
        callListener = callDoc.addSnapshotListener(this, (snapshot, error) -> {
            if (isFinishing() || isDestroyed() || callEnded || snapshot == null || !snapshot.exists()) return;
            String status = snapshot.getString("status");
            if ("ended".equals(status) || "rejected".equals(status)) {
                Toast.makeText(this, R.string.call_ended, Toast.LENGTH_SHORT).show();
                finishCallLocally();
            }
        });
    }

    private void listenRemoteCandidates(String collectionName) {
        candidatesListener = callDoc.collection(collectionName)
                .addSnapshotListener(this, (snapshots, error) -> {
                    if (snapshots == null || callEnded || peerConnection == null) return;
                    for (DocumentChange dc : snapshots.getDocumentChanges()) {
                        if (dc.getType() == DocumentChange.Type.ADDED) {
                            String sdpMid = dc.getDocument().getString("sdpMid");
                            Long lineIdx = dc.getDocument().getLong("sdpMLineIndex");
                            String candStr = dc.getDocument().getString("candidate");
                            if (candStr != null && lineIdx != null) {
                                IceCandidate ice = new IceCandidate(sdpMid, lineIdx.intValue(), candStr);
                                if (remoteDescriptionSet) {
                                    peerConnection.addIceCandidate(ice);
                                } else {
                                    synchronized (pendingIceCandidates) {
                                        pendingIceCandidates.add(ice);
                                    }
                                }
                            }
                        }
                    }
                });
    }

    private void drainPendingIceCandidates() {
        synchronized (pendingIceCandidates) {
            for (IceCandidate cand : pendingIceCandidates) {
                if (peerConnection != null) {
                    peerConnection.addIceCandidate(cand);
                }
            }
            pendingIceCandidates.clear();
        }
    }

    private void endCall(String status) {
        if (callEnded) return;
        if (callDoc != null) {
            callDoc.update("status", status);
        }
        finishCallLocally();
    }

    private void finishCallLocally() {
        if (callEnded) return;
        callEnded = true;
        CallNotificationHelper.cancelCallNotification(this, callId);
        finish();
        UiHelper.applyCloseTransition(this);
    }

    @Override
    public void onBackPressed() {
        endCall("ended");
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (!callEnded && callDoc != null) {
            callDoc.update("status", "ended");
        }
        super.onDestroy();
        callEnded = true;
        handler.removeCallbacks(callTimerRunnable);
        if (callListener != null) {
            callListener.remove();
            callListener = null;
        }
        if (candidatesListener != null) {
            candidatesListener.remove();
            candidatesListener = null;
        }
        if (videoCapturer != null) {
            try {
                videoCapturer.stopCapture();
            } catch (InterruptedException ignored) { }
            videoCapturer.dispose();
            videoCapturer = null;
        }
        if (surfaceTextureHelper != null) {
            surfaceTextureHelper.dispose();
            surfaceTextureHelper = null;
        }
        if (localVideoTrack != null) {
            localVideoTrack.dispose();
            localVideoTrack = null;
        }
        if (localAudioTrack != null) {
            localAudioTrack.dispose();
            localAudioTrack = null;
        }
        if (videoSource != null) {
            videoSource.dispose();
            videoSource = null;
        }
        if (audioSource != null) {
            audioSource.dispose();
            audioSource = null;
        }
        if (peerConnection != null) {
            peerConnection.close();
            peerConnection = null;
        }
        if (isVideo) {
            try {
                binding.localView.release();
                binding.remoteView.release();
            } catch (Exception ignored) { }
        }
        if (peerConnectionFactory != null) {
            peerConnectionFactory.dispose();
            peerConnectionFactory = null;
        }
        if (eglBase != null) {
            eglBase.release();
            eglBase = null;
        }
        if (audioManager != null) {
            audioManager.setSpeakerphoneOn(previousSpeakerState);
            audioManager.setMode(previousAudioMode);
        }
    }

    private static class SimpleSdpObserver implements SdpObserver {
        @Override
        public void onCreateSuccess(SessionDescription sessionDescription) { }

        @Override
        public void onSetSuccess() { }

        @Override
        public void onCreateFailure(String s) {
            Log.w(TAG, "SDP create failure: " + s);
        }

        @Override
        public void onSetFailure(String s) {
            Log.w(TAG, "SDP set failure: " + s);
        }
    }
}
