package com.example.notifly;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.common.util.concurrent.ListenableFuture;

import com.bumptech.glide.Glide;
import com.example.notifly.adapters.MessagesAdapter;
import com.example.notifly.databinding.ActivityChatBinding;
import com.example.notifly.models.Message;
import com.example.notifly.models.Reminder;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageMetadata;
import com.google.firebase.storage.StorageReference;
import com.google.firebase.storage.UploadTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChatActivity extends BaseActivity {

    private ActivityChatBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private FirebaseStorage storage;
    private ReminderManager reminderManager;
    private final ExecutorService mediaExecutor = Executors.newSingleThreadExecutor();

    private String myUid;
    private String receiverId;
    private String receiverName;
    private String receiverEmail;
    private String receiverAvatar;
    private int receiverPriority;

    private String chatId;

    private final List<Message> messageList = new ArrayList<>();
    private final List<Message> pendingUploads = new ArrayList<>();
    private final List<Message> remoteMessages = new ArrayList<>();
    private MessagesAdapter messagesAdapter;
    private ListenerRegistration messagesRegistration;

    private boolean isInitialSnapshot = true;
    private String lastProcessedMessageId = null;

    // Состояние камеры / выбора медиа
    private enum PendingCameraAction { NONE, PHOTO, VIDEO }
    private PendingCameraAction pendingCameraAction = PendingCameraAction.NONE;
    private Uri currentCameraUri = null;
    private File currentCameraFile = null;

    // Голосовые сообщения и кружки (Telegram style)
    private final VoiceAudioPlayer voicePlayer = new VoiceAudioPlayer();
    private enum RecordMode { VOICE, VIDEO_NOTE }
    private RecordMode currentRecordMode = RecordMode.VOICE;

    private boolean isRecordingMedia = false;
    private boolean isRecordLocked = false;
    private boolean isRecordCancelled = false;
    private long mediaRecordStartMs = 0L;

    private float mediaDownRawX = 0f;
    private float mediaDownRawY = 0f;
    private boolean isTouchActive = false;

    // CameraX Video Note
    private ProcessCameraProvider cameraProvider;
    private VideoCapture<Recorder> videoCapture;
    private Recording activeVideoRecording;
    private File currentVideoNoteFile;
    private boolean isFrontCamera = true;

    // MediaRecorder Voice
    private MediaRecorder voiceRecorder;
    private File currentVoiceFile;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable mediaTimerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRecordingMedia) return;
            long elapsed = System.currentTimeMillis() - mediaRecordStartMs;

            String timeStr = MediaCompressor.formatDuration(elapsed);
            binding.tvRecTimer.setText(timeStr);

            if (currentRecordMode == RecordMode.VIDEO_NOTE) {
                binding.tvVideoNoteTimerChat.setText(getString(R.string.video_note_timer_format, timeStr));
                int progress = (int) Math.min(600, (elapsed / 100L));
                binding.progressVideoNoteChat.setProgressCompat(progress, true);
            } else if (voiceRecorder != null) {
                try {
                    int maxAmp = voiceRecorder.getMaxAmplitude();
                    int norm = Math.min(100, Math.max(5, maxAmp / 350));
                    binding.progressVolumeAmplitude.setProgress(norm);
                } catch (Exception ignored) { }
            }

            float dotAlpha = ((elapsed / 500) % 2 == 0) ? 1f : 0.35f;
            binding.viewRecDot.setAlpha(dotAlpha);

            if (elapsed >= 60_000L) {
                stopMediaRecording(false);
                return;
            }

            uiHandler.postDelayed(this, 100);
        }
    };

    private final ActivityResultLauncher<String> micPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    toast(getString(R.string.voice_permission_mic));
                }
            });

    private final ActivityResultLauncher<String[]> videoNotePermissionsLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean cam = Boolean.TRUE.equals(result.get(Manifest.permission.CAMERA));
                boolean mic = Boolean.TRUE.equals(result.get(Manifest.permission.RECORD_AUDIO));
                if (!cam || !mic) {
                    toast(getString(R.string.video_note_permissions));
                }
            });

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    if (pendingCameraAction == PendingCameraAction.PHOTO) {
                        launchCameraPhoto();
                    } else if (pendingCameraAction == PendingCameraAction.VIDEO) {
                        launchCameraVideo();
                    }
                } else {
                    toast(getString(R.string.media_permission_camera));
                }
                pendingCameraAction = PendingCameraAction.NONE;
            });

    private final ActivityResultLauncher<Uri> takePhotoLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (Boolean.TRUE.equals(success) && currentCameraUri != null) {
                    prepareAndPreviewMedia(currentCameraUri, Message.TYPE_IMAGE);
                }
            });

    private final ActivityResultLauncher<Intent> recordVideoLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && currentCameraUri != null) {
                    prepareAndPreviewMedia(currentCameraUri, Message.TYPE_VIDEO);
                }
            });

    private final ActivityResultLauncher<String[]> galleryPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                String mime = MediaCompressor.getMimeType(this, uri);
                String type = (mime != null && mime.startsWith("video/")) ? Message.TYPE_VIDEO : Message.TYPE_IMAGE;
                prepareAndPreviewMedia(uri, type);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        storage = FirebaseStorage.getInstance();
        reminderManager = new ReminderManager(this);

        if (mAuth.getCurrentUser() == null) {
            finish();
            return;
        }

        myUid = mAuth.getCurrentUser().getUid();
        receiverId = getIntent().getStringExtra("receiverId");
        receiverName = getIntent().getStringExtra("receiverName");
        receiverEmail = getIntent().getStringExtra("receiverEmail");
        receiverAvatar = getIntent().getStringExtra("receiverAvatar");
        receiverPriority = UiHelper.clampPriority(getIntent().getIntExtra("receiverPriority", 3));

        if (receiverId == null || receiverId.trim().isEmpty()) {
            toast(getString(R.string.error_user_not_found));
            finish();
            return;
        }

        if (receiverName == null || receiverName.trim().isEmpty()) {
            receiverName = getString(R.string.default_user_name);
        }

        chatId = (myUid.compareTo(receiverId) < 0)
                ? myUid + "_" + receiverId
                : receiverId + "_" + myUid;

        setupHeader();
        setupMessagesAdapter();
        setupMediaRecordControls();
        listenMessagesUpdates();

        UiHelper.applyPressEffect(binding.btnSend);
        UiHelper.applyPressEffect(binding.btnQuickReply);
        UiHelper.applyPressEffect(binding.btnAttach);

        binding.btnSend.setOnClickListener(view -> {
            String text = binding.etMessage.getText() != null ? binding.etMessage.getText().toString().trim() : "";
            if (!text.isEmpty()) {
                sendMessageToFirestore(text);
            }
        });

        binding.btnQuickReply.setOnClickListener(view -> showAiReplyInputDialog());
        binding.btnAttach.setOnClickListener(view -> showAttachBottomSheet());
        binding.btnRetryMessages.setOnClickListener(view -> listenMessagesUpdates());
        
        // Обновляем lastSeen при входе в чат
        updateLastSeen();
    }
    
    @Override
    protected void onResume() {
        super.onResume();
        // Отмечаем сообщения как прочитанные при открытии чата
        markMessagesAsRead();
    }
    
    /**
     * Отмечает входящие сообщения как прочитанные.
     */
    private void markMessagesAsRead() {
        if (myUid == null || myUid.isEmpty()) return;
        
        // Отмечаем все сообщения от собеседника, которые не прочитаны
        db.collection("chats")
                .document(chatId)
                .collection("messages")
                .whereEqualTo("senderId", receiverId)
                .whereEqualTo("readAt", null)
                .get()
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    
                    if (task.isSuccessful() && task.getResult() != null) {
                        for (com.google.firebase.firestore.DocumentSnapshot doc : task.getResult()) {
                            // Отмечаем сообщение как прочитанное
                            doc.getReference().update("readAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
                        }
                    }
                });
    }
    
    /**
     * Обновляет время последней активности пользователя.
     */
    private void updateLastSeen() {
        if (myUid == null || myUid.isEmpty()) return;
        
        db.collection("users")
                .document(myUid)
                .update("lastSeen", System.currentTimeMillis())
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    // Не показываем ошибку, если не удалось обновить
                });
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Обновляем lastSeen при выходе из чата
        updateLastSeen();
        if (isRecordingMedia) {
            isRecordCancelled = true;
            stopMediaRecording(true);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        voicePlayer.release();
        if (isRecordingMedia) {
            isRecordCancelled = true;
            stopMediaRecording(true);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        voicePlayer.release();
        uiHandler.removeCallbacks(mediaTimerRunnable);
        if (isRecordingMedia) {
            isRecordCancelled = true;
            stopMediaRecording(true);
        }
        if (messagesRegistration != null) {
            messagesRegistration.remove();
            messagesRegistration = null;
        }
        mediaExecutor.shutdownNow();
    }

    private void setupHeader() {
        binding.toolbarChat.setNavigationOnClickListener(v -> {
            finish();
            UiHelper.applyCloseTransition(this);
        });

        updateHeaderUi();
        binding.btnAudioCall.setOnClickListener(v -> startOutgoingCall(false));
        binding.btnVideoCall.setOnClickListener(v -> startOutgoingCall(true));
        UiHelper.applyPressEffect(binding.btnAudioCall);
        UiHelper.applyPressEffect(binding.btnVideoCall);
        binding.layoutChatHeader.setOnClickListener(v -> {
            Intent intent = new Intent(this, ProfileActivity.class);
            intent.putExtra("userId", receiverId);
            intent.putExtra("name", receiverName);
            intent.putExtra("email", receiverEmail);
            intent.putExtra("avatar", receiverAvatar);
            intent.putExtra("priority", receiverPriority);
            intent.putExtra("fromChat", true);
            startActivity(intent);
            UiHelper.applyOpenTransition(this);
        });

        if (receiverEmail == null || receiverAvatar == null) {
            db.collection("users").document(receiverId).get()
                    .addOnSuccessListener(this, doc -> {
                        if (!doc.exists() || isFinishing() || isDestroyed()) return;
                        String name = doc.getString("name");
                        if (name != null && !name.trim().isEmpty()) receiverName = name;
                        receiverEmail = doc.getString("email");
                        receiverAvatar = doc.getString("avatarUrl");
                        updateHeaderUi();
                    });
        }
    }

    private void startOutgoingCall(boolean isVideo) {
        Intent intent = new Intent(this, CallActivity.class);
        intent.putExtra(CallActivity.EXTRA_PEER_ID, receiverId);
        intent.putExtra(CallActivity.EXTRA_PEER_NAME, receiverName);
        intent.putExtra(CallActivity.EXTRA_PEER_AVATAR, receiverAvatar);
        intent.putExtra(CallActivity.EXTRA_CHAT_ID, chatId);
        intent.putExtra(CallActivity.EXTRA_IS_VIDEO, isVideo);
        intent.putExtra(CallActivity.EXTRA_IS_CALLER, true);
        startActivity(intent);
        UiHelper.applyOpenTransition(this);
    }

    private void updateHeaderUi() {
        binding.tvChatName.setText(receiverName);
        binding.tvChatSubtitle.setText(getString(
                R.string.chat_online_subtitle,
                receiverPriority,
                UiHelper.getPriorityLabel(this, receiverPriority)
        ));
        
        // Показываем "последний раз в сети"
        loadLastSeenStatus();

        if (receiverAvatar != null && !receiverAvatar.isEmpty()) {
            Glide.with(this)
                    .load(receiverAvatar)
                    .circleCrop()
                    .placeholder(R.drawable.default_avatar)
                    .error(R.drawable.default_avatar)
                    .into(binding.ivChatAvatar);
        } else {
            Glide.with(this)
                    .load(R.drawable.default_avatar)
                    .circleCrop()
                    .into(binding.ivChatAvatar);
        }
    }
    
    /**
     * Загружает и отображает статус "последний раз в сети" для собеседника.
     */
    private void loadLastSeenStatus() {
        if (receiverId == null || receiverId.isEmpty()) return;
        
        db.collection("users")
                .document(receiverId)
                .get()
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    
                    if (task.isSuccessful() && task.getResult() != null) {
                        com.example.notifly.models.User user = task.getResult().toObject(com.example.notifly.models.User.class);
                        
                        if (user != null && user.getLastSeen() != null) {
                            // Показываем время последнего визита
                            String lastSeenText = formatLastSeen(user.getLastSeen());
                            binding.tvChatSubtitle.setText(lastSeenText);
                        } else {
                            // Если нет информации о последнем визите, показываем стандартный текст
                            binding.tvChatSubtitle.setText(getString(
                                    R.string.chat_online_subtitle,
                                    receiverPriority,
                                    UiHelper.getPriorityLabel(this, receiverPriority)
                            ));
                        }
                    }
                });
    }
    
    /**
     * Форматирует время последнего визита для отображения.
     */
    private String formatLastSeen(long lastSeen) {
        long now = System.currentTimeMillis();
        long diff = now - lastSeen;
        
        // Если был в сети менее 5 минут назад - показываем "в сети"
        if (diff < 300000) { // 5 минут
            return getString(R.string.last_seen_online);
        }
        // Если сегодня - показываем время
        else if (diff < 86400000) { // менее 24 часов
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
            return getString(R.string.last_seen_offline, sdf.format(new java.util.Date(lastSeen)));
        }
        // Если вчера - показываем "вчера"
        else if (diff < 172800000) { // менее 48 часов
            return getString(R.string.last_seen_offline, getString(R.string.last_message_yesterday));
        }
        // Иначе показываем дату
        else {
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd.MM.yy", java.util.Locale.getDefault());
            return getString(R.string.last_seen_offline, sdf.format(new java.util.Date(lastSeen)));
        }
    }

    private void setupMessagesAdapter() {
        voicePlayer.setListener(new VoiceAudioPlayer.Listener() {
            @Override
            public void onStateChanged(String messageId, boolean isPlaying, int currentMs, int durationMs) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    messagesAdapter.refreshVoiceMessage(messageId);
                });
            }

            @Override
            public void onError(String messageId) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    messagesAdapter.refreshVoiceMessage(messageId);
                    toast(getString(R.string.voice_play_error));
                });
            }
        });

        messagesAdapter = new MessagesAdapter(messageList, myUid, voicePlayer, new MessagesAdapter.OnMessageActionListener() {
            @Override
            public void onMessageLongClick(Message message) {
                if (Message.TYPE_TEXT.equals(message.getEffectiveType())) {
                    showEditMessageDialog(message);
                }
            }

            @Override
            public void onMediaClick(Message message) {
                Intent i = new Intent(ChatActivity.this, MediaViewerActivity.class);
                i.putExtra("mediaUrl", message.getMediaUrl());
                i.putExtra("mediaType", message.getEffectiveType());
                i.putExtra("caption", message.getText());
                startActivity(i);
                UiHelper.applyOpenTransition(ChatActivity.this);
            }

            @Override
            public void onRetryUpload(Message message) {
                retryMediaUpload(message);
            }

            @Override
            public void onVoicePlayClick(Message message) {
                voicePlayer.togglePlay(message.getMessageId(), message.getMediaUrl());
            }

            @Override
            public void onVoiceSeek(Message message, int positionMs) {
                voicePlayer.seekTo(message.getMessageId(), positionMs);
            }
        });
        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        binding.rvMessages.setLayoutManager(lm);
        binding.rvMessages.setAdapter(messagesAdapter);
    }

    // region Media recording (Telegram style voice & video note)

    @SuppressLint("ClickableViewAccessibility")
    private void setupMediaRecordControls() {
        SharedPreferences prefs = getSharedPreferences("NotiFlyPrefs", MODE_PRIVATE);
        String savedMode = prefs.getString("PREF_MEDIA_RECORD_MODE", "VOICE");
        currentRecordMode = "VIDEO_NOTE".equals(savedMode) ? RecordMode.VIDEO_NOTE : RecordMode.VOICE;
        updateRecordButtonIcon();

        binding.etMessage.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean hasText = s != null && s.toString().trim().length() > 0;
                binding.btnSend.setVisibility(hasText ? View.VISIBLE : View.GONE);
                binding.btnVoiceRecord.setVisibility(hasText ? View.GONE : View.VISIBLE);
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        binding.btnCancelLockedRec.setOnClickListener(v -> {
            isRecordCancelled = true;
            stopMediaRecording(true);
        });

        binding.btnSendLockedRec.setOnClickListener(v -> {
            stopMediaRecording(false);
        });

        binding.btnSwitchCamLockedRec.setOnClickListener(v -> toggleCameraDirection());
        binding.btnSwitchCamVideoNoteChat.setOnClickListener(v -> toggleCameraDirection());

        float cancelThresholdPx = UiHelper.dp(this, 100);
        float lockThresholdPx = UiHelper.dp(this, 100);

        binding.btnVoiceRecord.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mediaDownRawX = event.getRawX();
                    mediaDownRawY = event.getRawY();
                    isTouchActive = true;
                    isRecordLocked = false;
                    isRecordCancelled = false;

                    uiHandler.postDelayed(startRecordRunnable, 200);
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (!isRecordingMedia || isRecordLocked) return true;
                    float dx = event.getRawX() - mediaDownRawX;
                    float dy = event.getRawY() - mediaDownRawY;

                    if (dx < -cancelThresholdPx) {
                        isRecordCancelled = true;
                        uiHandler.removeCallbacks(startRecordRunnable);
                        stopMediaRecording(true);
                        toast(getString(R.string.voice_cancelled));
                        v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    } else if (dy < -lockThresholdPx) {
                        isRecordLocked = true;
                        uiHandler.removeCallbacks(startRecordRunnable);
                        v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                        showLockedRecordingUi();
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isTouchActive = false;
                    uiHandler.removeCallbacks(startRecordRunnable);
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();

                    if (!isRecordingMedia) {
                        currentRecordMode = (currentRecordMode == RecordMode.VOICE) ? RecordMode.VIDEO_NOTE : RecordMode.VOICE;
                        getSharedPreferences("NotiFlyPrefs", MODE_PRIVATE)
                                .edit()
                                .putString("PREF_MEDIA_RECORD_MODE", currentRecordMode.name())
                                .apply();

                        v.animate().rotationBy(360f).setDuration(220).withEndAction(this::updateRecordButtonIcon).start();
                    } else if (!isRecordLocked) {
                        stopMediaRecording(false);
                    }
                    return true;

                default:
                    return false;
            }
        });
    }

    private final Runnable startRecordRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isTouchActive || isRecordingMedia) return;
            if (currentRecordMode == RecordMode.VOICE) {
                if (ContextCompat.checkSelfPermission(ChatActivity.this, Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
                    return;
                }
            } else {
                boolean hasCam = ContextCompat.checkSelfPermission(ChatActivity.this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
                boolean hasMic = ContextCompat.checkSelfPermission(ChatActivity.this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                if (!hasCam || !hasMic) {
                    videoNotePermissionsLauncher.launch(new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO});
                    return;
                }
            }
            startMediaRecording();
            binding.btnVoiceRecord.animate().scaleX(1.22f).scaleY(1.22f).setDuration(120).start();
        }
    };

    private void updateRecordButtonIcon() {
        if (currentRecordMode == RecordMode.VOICE) {
            binding.btnVoiceRecord.setImageResource(R.drawable.ic_mic);
            binding.btnVoiceRecord.setContentDescription(getString(R.string.voice_record_desc));
        } else {
            binding.btnVoiceRecord.setImageResource(R.drawable.ic_videocam);
            binding.btnVoiceRecord.setContentDescription(getString(R.string.video_note_title));
        }
    }

    private void startMediaRecording() {
        voicePlayer.release();
        isRecordingMedia = true;
        isRecordCancelled = false;
        isRecordLocked = false;
        mediaRecordStartMs = System.currentTimeMillis();

        binding.layoutComposer.setVisibility(View.GONE);
        binding.layoutRecordingBar.setVisibility(View.VISIBLE);
        binding.layoutLockedControls.setVisibility(View.GONE);
        binding.tvSwipeCancel.setVisibility(View.VISIBLE);
        binding.tvSwipeCancel.setText(R.string.record_swipe_hint);

        if (currentRecordMode == RecordMode.VOICE) {
            binding.progressVolumeAmplitude.setVisibility(View.VISIBLE);
            binding.layoutVideoNoteOverlay.setVisibility(View.GONE);
            startVoiceRecordingInternal();
        } else {
            binding.progressVolumeAmplitude.setVisibility(View.GONE);
            binding.layoutVideoNoteOverlay.setVisibility(View.VISIBLE);
            binding.progressVideoNoteChat.setProgress(0);
            binding.tvVideoNoteTimerChat.setText(R.string.video_note_timer_default);
            startVideoNoteRecordingInternal();
        }

        uiHandler.post(mediaTimerRunnable);
    }

    private void showLockedRecordingUi() {
        binding.tvSwipeCancel.setVisibility(View.GONE);
        binding.layoutLockedControls.setVisibility(View.VISIBLE);
        binding.btnSwitchCamLockedRec.setVisibility(currentRecordMode == RecordMode.VIDEO_NOTE ? View.VISIBLE : View.GONE);
    }

    private void stopMediaRecording(boolean cancel) {
        if (!isRecordingMedia && activeVideoRecording == null && voiceRecorder == null) return;
        isRecordingMedia = false;
        uiHandler.removeCallbacks(mediaTimerRunnable);

        binding.layoutRecordingBar.setVisibility(View.GONE);
        binding.layoutVideoNoteOverlay.setVisibility(View.GONE);
        binding.layoutComposer.setVisibility(View.VISIBLE);

        if (currentRecordMode == RecordMode.VOICE) {
            stopVoiceRecordingInternal(cancel);
        } else {
            stopVideoNoteRecordingInternal(cancel);
        }
    }

    private void startVoiceRecordingInternal() {
        try {
            currentVoiceFile = new File(MediaCompressor.getMediaCacheDir(this), "voice_" + UUID.randomUUID() + ".m4a");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                voiceRecorder = new MediaRecorder(this);
            } else {
                //noinspection deprecation
                voiceRecorder = new MediaRecorder();
            }
            voiceRecorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            voiceRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            voiceRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            voiceRecorder.setAudioEncodingBitRate(64000);
            voiceRecorder.setAudioSamplingRate(44100);
            voiceRecorder.setOutputFile(currentVoiceFile.getAbsolutePath());
            voiceRecorder.prepare();
            voiceRecorder.start();
        } catch (Exception e) {
            releaseVoiceRecorder();
            stopMediaRecording(true);
            toast(getString(R.string.voice_record_error));
        }
    }

    private void stopVoiceRecordingInternal(boolean cancel) {
        long durationMs = System.currentTimeMillis() - mediaRecordStartMs;
        try {
            if (voiceRecorder != null) {
                voiceRecorder.stop();
            }
        } catch (RuntimeException e) {
            cancel = true;
        } finally {
            releaseVoiceRecorder();
        }

        if (cancel || currentVoiceFile == null || !currentVoiceFile.exists()) {
            if (currentVoiceFile != null && currentVoiceFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                currentVoiceFile.delete();
            }
            return;
        }

        if (durationMs < 1000L) {
            //noinspection ResultOfMethodCallIgnored
            currentVoiceFile.delete();
            toast(getString(R.string.voice_too_short));
            return;
        }

        File voiceFile = currentVoiceFile;
        currentVoiceFile = null;
        startMediaUpload(voiceFile, null, Message.TYPE_VOICE, "audio/mp4", durationMs, voiceFile.length(), "");
    }

    private void startVideoNoteRecordingInternal() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            // Провайдер мог прийти уже после остановки записи (onPause/onStop или свайп-отмена):
            // биндить камеру бессмысленно и опасно на уничтоженной Activity.
            if (!isRecordingMedia || isRecordCancelled || isFinishing() || isDestroyed()) return;
            try {
                cameraProvider = future.get();
                bindVideoNoteCamera();
            } catch (Exception e) {
                toast(getString(R.string.video_note_error));
                stopMediaRecording(true);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void toggleCameraDirection() {
        isFrontCamera = !isFrontCamera;
        bindVideoNoteCamera();
    }

    @SuppressLint("MissingPermission")
    private void bindVideoNoteCamera() {
        if (cameraProvider == null) return;
        try {
            Preview preview = new Preview.Builder().build();
            preview.setSurfaceProvider(binding.previewViewVideoNoteChat.getSurfaceProvider());

            Recorder recorder = new Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.SD))
                    .build();
            videoCapture = VideoCapture.withOutput(recorder);

            CameraSelector cameraSelector = isFrontCamera
                    ? CameraSelector.DEFAULT_FRONT_CAMERA
                    : CameraSelector.DEFAULT_BACK_CAMERA;

            cameraProvider.unbindAll();
            cameraProvider.bindToLifecycle(this, cameraSelector, preview, videoCapture);

            currentVideoNoteFile = new File(MediaCompressor.getMediaCacheDir(this), "vnote_" + UUID.randomUUID() + ".mp4");
            FileOutputOptions options = new FileOutputOptions.Builder(currentVideoNoteFile).build();

            Recording recording = videoCapture.getOutput()
                    .prepareRecording(this, options)
                    .withAudioEnabled()
                    .start(ContextCompat.getMainExecutor(this), event -> {
                        if (event instanceof VideoRecordEvent.Finalize) {
                            VideoRecordEvent.Finalize fin = (VideoRecordEvent.Finalize) event;
                            long durationMs = System.currentTimeMillis() - mediaRecordStartMs;
                            boolean cancel = isRecordCancelled || fin.hasError() || currentVideoNoteFile == null || !currentVideoNoteFile.exists();

                            if (cancel || durationMs < 1000L) {
                                if (currentVideoNoteFile != null && currentVideoNoteFile.exists()) {
                                    //noinspection ResultOfMethodCallIgnored
                                    currentVideoNoteFile.delete();
                                }
                                if (!cancel && durationMs < 1000L) {
                                    toast(getString(R.string.video_note_too_short));
                                }
                                return;
                            }

                            File videoFile = currentVideoNoteFile;
                            currentVideoNoteFile = null;
                            mediaExecutor.execute(() -> {
                                File thumb = MediaCompressor.generateVideoThumbnail(getApplicationContext(), Uri.fromFile(videoFile));
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    startMediaUpload(videoFile, thumb, Message.TYPE_VIDEO_NOTE, "video/mp4",
                                            durationMs, videoFile.length(), "");
                                });
                            });
                        }
                    });
            activeVideoRecording = recording;
        } catch (Exception e) {
            toast(getString(R.string.video_note_error));
            stopMediaRecording(true);
        }
    }

    private void stopVideoNoteRecordingInternal(boolean cancel) {
        if (activeVideoRecording != null) {
            isRecordCancelled = cancel;
            activeVideoRecording.stop();
            activeVideoRecording = null;
        }
        if (cameraProvider != null) {
            try {
                cameraProvider.unbindAll();
            } catch (Exception ignored) { }
        }
    }

    private void releaseVoiceRecorder() {
        if (voiceRecorder != null) {
            try {
                voiceRecorder.release();
            } catch (Exception ignored) { }
            voiceRecorder = null;
        }
    }

    // endregion

    // region Attach & Camera / Gallery

    private void showAttachBottomSheet() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.sheet_attach_media, null);
        sheet.setContentView(view);

        view.findViewById(R.id.optCameraPhoto).setOnClickListener(v -> {
            sheet.dismiss();
            requestCameraOrRun(PendingCameraAction.PHOTO);
        });
        view.findViewById(R.id.optCameraVideo).setOnClickListener(v -> {
            sheet.dismiss();
            requestCameraOrRun(PendingCameraAction.VIDEO);
        });
        view.findViewById(R.id.optGallery).setOnClickListener(v -> {
            sheet.dismiss();
            galleryPickerLauncher.launch(new String[]{"image/*", "video/*"});
        });

        sheet.show();
    }

    private void requestCameraOrRun(PendingCameraAction action) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            if (action == PendingCameraAction.PHOTO) {
                launchCameraPhoto();
            } else {
                launchCameraVideo();
            }
        } else {
            pendingCameraAction = action;
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private void launchCameraPhoto() {
        try {
            currentCameraFile = new File(MediaCompressor.getCameraCapturesDir(this), "photo_" + System.currentTimeMillis() + ".jpg");
            currentCameraUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", currentCameraFile);
            takePhotoLauncher.launch(currentCameraUri);
        } catch (Exception e) {
            toast(getString(R.string.media_prepare_error));
        }
    }

    private void launchCameraVideo() {
        try {
            currentCameraFile = new File(MediaCompressor.getCameraCapturesDir(this), "video_" + System.currentTimeMillis() + ".mp4");
            currentCameraUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", currentCameraFile);
            Intent intent = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, currentCameraUri);
            intent.putExtra(MediaStore.EXTRA_VIDEO_QUALITY, 0);
            intent.putExtra(MediaStore.EXTRA_DURATION_LIMIT, 60);
            intent.putExtra(MediaStore.EXTRA_SIZE_LIMIT, MediaCompressor.MAX_VIDEO_BYTES);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            recordVideoLauncher.launch(intent);
        } catch (Exception e) {
            toast(getString(R.string.media_prepare_error));
        }
    }

    private void prepareAndPreviewMedia(Uri sourceUri, String mediaType) {
        AlertDialog preparing = new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.media_compressing)
                .setView(createCenteredProgress())
                .setCancelable(false)
                .show();

        mediaExecutor.execute(() -> {
            try {
                File preparedFile;
                File thumbFile = null;
                long durationMs = 0L;
                String mimeType;

                if (Message.TYPE_IMAGE.equals(mediaType)) {
                    preparedFile = MediaCompressor.compressImageToFile(getApplicationContext(), sourceUri);
                    mimeType = "image/jpeg";
                } else {
                    long knownSize = MediaCompressor.getFileSize(getApplicationContext(), sourceUri);
                    if (knownSize > MediaCompressor.MAX_VIDEO_BYTES) {
                        throw new IOException("FILE_TOO_LARGE");
                    }
                    preparedFile = MediaCompressor.copyUriToTempFile(getApplicationContext(), sourceUri, "mp4");
                    durationMs = MediaCompressor.getMediaDurationMs(getApplicationContext(), Uri.fromFile(preparedFile));
                    thumbFile = MediaCompressor.generateVideoThumbnail(getApplicationContext(), Uri.fromFile(preparedFile));
                    mimeType = "video/mp4";
                }

                long fileSize = preparedFile.length();
                File finalThumb = thumbFile;
                long finalDuration = durationMs;

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    preparing.dismiss();
                    showMediaPreviewDialog(preparedFile, finalThumb, mediaType, mimeType, finalDuration, fileSize);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    preparing.dismiss();
                    if ("FILE_TOO_LARGE".equals(e.getMessage())) {
                        toast(getString(R.string.media_too_large, MediaCompressor.MAX_VIDEO_MB));
                    } else {
                        toast(getString(R.string.media_prepare_error));
                    }
                });
            }
        });
    }

    private void showMediaPreviewDialog(File file, File thumbFile, String mediaType,
                                        String mimeType, long durationMs, long fileSize) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_media_preview, null);
        ImageView ivPreview = view.findViewById(R.id.ivPreviewThumb);
        ImageView ivPlay = view.findViewById(R.id.ivPreviewPlayBadge);
        TextView tvMeta = view.findViewById(R.id.tvPreviewMeta);
        TextInputEditText etCaption = view.findViewById(R.id.etPreviewCaption);

        boolean isVideo = Message.TYPE_VIDEO.equals(mediaType);
        Object thumbModel = (isVideo && thumbFile != null) ? thumbFile : file;
        Glide.with(this).load(thumbModel).centerCrop().into(ivPreview);

        ivPlay.setVisibility(isVideo ? View.VISIBLE : View.GONE);
        String sizeStr = MediaCompressor.formatFileSize(fileSize);
        if (isVideo && durationMs > 0) {
            tvMeta.setText(MediaCompressor.formatDuration(durationMs) + " · " + sizeStr);
            tvMeta.setVisibility(View.VISIBLE);
        } else if (!sizeStr.isEmpty()) {
            tvMeta.setText(sizeStr);
            tvMeta.setVisibility(View.VISIBLE);
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.media_preview_title)
                .setView(view)
                .setPositiveButton(R.string.action_send, (d, w) -> {
                    String caption = etCaption.getText() != null ? etCaption.getText().toString().trim() : "";
                    startMediaUpload(file, thumbFile, mediaType, mimeType, durationMs, fileSize, caption);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void startMediaUpload(File file, File thumbFile, String mediaType, String mimeType,
                                  long durationMs, long fileSize, String caption) {
        String msgId = db.collection("chats").document(chatId).collection("messages").document().getId();
        String ext;
        String folder;
        if (Message.TYPE_IMAGE.equals(mediaType)) {
            ext = ".jpg";
            folder = "media";
        } else if (Message.TYPE_VOICE.equals(mediaType)) {
            ext = ".m4a";
            folder = "voice";
        } else if (Message.TYPE_VIDEO_NOTE.equals(mediaType)) {
            ext = ".mp4";
            folder = "video_notes";
        } else {
            ext = ".mp4";
            folder = "media";
        }
        String storagePath = "chats/" + chatId + "/" + folder + "/" + msgId + ext;

        Message pending = new Message(msgId, myUid, receiverId, caption, null);
        pending.setType(mediaType);
        pending.setMimeType(mimeType);
        pending.setFileName(file.getName());
        pending.setFileSize(fileSize);
        pending.setDurationMs(durationMs);
        pending.setStoragePath(storagePath);
        pending.setLocalUri(Uri.fromFile(file).toString());
        if (thumbFile != null) {
            pending.setLocalThumbPath(thumbFile.getAbsolutePath());
        }
        pending.setPendingLocal(true);
        pending.setUploadProgress(0);
        pending.setUploadFailed(false);

        pendingUploads.add(pending);
        rebuildDisplayedMessages(true);
        uploadPendingMedia(pending, file, thumbFile);
    }

    private void retryMediaUpload(Message pending) {
        if (pending == null || pending.getLocalUri() == null) return;
        File file = new File(Uri.parse(pending.getLocalUri()).getPath() != null ? Uri.parse(pending.getLocalUri()).getPath() : "");
        if (!file.exists()) {
            toast(getString(R.string.media_prepare_error));
            return;
        }
        File thumbFile = (pending.getLocalThumbPath() != null && !pending.getLocalThumbPath().isEmpty())
                ? new File(pending.getLocalThumbPath())
                : null;
        if (thumbFile != null && !thumbFile.exists()) thumbFile = null;

        pending.setUploadFailed(false);
        pending.setUploadProgress(0);
        messagesAdapter.notifyDataSetChanged();
        uploadPendingMedia(pending, file, thumbFile);
    }

    private void uploadPendingMedia(Message pending, File file, File thumbFile) {
        StorageReference mediaRef = storage.getReference(pending.getStoragePath());
        StorageMetadata metadata = new StorageMetadata.Builder()
                .setContentType(pending.getMimeType())
                .build();

        UploadTask uploadTask = mediaRef.putFile(Uri.fromFile(file), metadata);
        uploadTask.addOnProgressListener(this, snapshot -> {
            if (isFinishing() || isDestroyed()) return;
            long total = snapshot.getTotalByteCount();
            int pct = total > 0 ? (int) ((100L * snapshot.getBytesTransferred()) / total) : 0;
            pending.setUploadProgress(Math.min(99, pct));
            messagesAdapter.notifyDataSetChanged();
        }).addOnFailureListener(this, e -> {
            if (isFinishing() || isDestroyed()) return;
            pending.setUploadFailed(true);
            pending.setUploadProgress(-1);
            messagesAdapter.notifyDataSetChanged();
            toast(getString(R.string.media_upload_failed));
        }).addOnSuccessListener(this, taskSnapshot ->
                mediaRef.getDownloadUrl()
                        .addOnSuccessListener(this, downloadUri -> {
                            pending.setMediaUrl(downloadUri.toString());
                            if (thumbFile != null && thumbFile.exists()) {
                                uploadThumbnailThenSaveMessage(pending, thumbFile);
                            } else {
                                saveUploadedMessageToFirestore(pending);
                            }
                        })
                        .addOnFailureListener(this, e -> {
                            pending.setUploadFailed(true);
                            pending.setUploadProgress(-1);
                            messagesAdapter.notifyDataSetChanged();
                        })
        );
    }

    private void uploadThumbnailThenSaveMessage(Message pending, File thumbFile) {
        String thumbPath = "chats/" + chatId + "/media/" + pending.getMessageId() + "_thumb.jpg";
        StorageReference thumbRef = storage.getReference(thumbPath);
        StorageMetadata meta = new StorageMetadata.Builder().setContentType("image/jpeg").build();

        thumbRef.putFile(Uri.fromFile(thumbFile), meta)
                .addOnSuccessListener(this, ts -> thumbRef.getDownloadUrl()
                        .addOnSuccessListener(this, uri -> {
                            pending.setThumbnailUrl(uri.toString());
                            pending.setThumbnailStoragePath(thumbPath);
                            saveUploadedMessageToFirestore(pending);
                        })
                        .addOnFailureListener(this, e -> saveUploadedMessageToFirestore(pending)))
                .addOnFailureListener(this, e -> saveUploadedMessageToFirestore(pending));
    }

    private void saveUploadedMessageToFirestore(Message pending) {
        pending.setUploadProgress(100);
        Map<String, Object> data = pending.toFirestoreMap();
        data.put("timestamp", com.google.firebase.firestore.FieldValue.serverTimestamp());

        db.collection("chats")
                .document(chatId)
                .collection("messages")
                .document(pending.getMessageId())
                .set(data)
                .addOnSuccessListener(this, unused -> {
                    pending.setUploadProgress(-1);
                    pending.setUploadFailed(false);
                })
                .addOnFailureListener(this, e -> {
                    if (isFinishing() || isDestroyed()) return;
                    pending.setUploadFailed(true);
                    pending.setUploadProgress(-1);
                    messagesAdapter.notifyDataSetChanged();
                    toast(getString(R.string.chat_error_send, UiHelper.safeErrorMessage(this, e)));
                });
    }

    // endregion

    private void showState(State state, String errorMsg) {
        binding.progressMessages.setVisibility(state == State.LOADING ? View.VISIBLE : View.GONE);
        binding.layoutChatEmpty.setVisibility(state == State.EMPTY ? View.VISIBLE : View.GONE);
        binding.layoutChatError.setVisibility(state == State.ERROR ? View.VISIBLE : View.GONE);
        binding.rvMessages.setVisibility(state == State.CONTENT ? View.VISIBLE : View.GONE);
        if (state == State.ERROR && errorMsg != null) {
            binding.tvChatErrorMessage.setText(errorMsg);
        }
    }

    private void listenMessagesUpdates() {
        if (messagesRegistration != null) {
            messagesRegistration.remove();
        }
        if (messageList.isEmpty()) {
            showState(State.LOADING, null);
        }
        isInitialSnapshot = true;

        messagesRegistration = db.collection("chats")
                .document(chatId)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener(this, (value, error) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (error != null) {
                        if (messageList.isEmpty()) {
                            showState(State.ERROR, UiHelper.safeErrorMessage(this, error));
                        } else {
                            toast(getString(R.string.error_load_prefix, UiHelper.safeErrorMessage(this, error)));
                        }
                        return;
                    }
                    if (value == null) return;

                    int previousRemoteSize = remoteMessages.size();
                    remoteMessages.clear();
                    for (DocumentSnapshot doc : value.getDocuments()) {
                        Message msg = doc.toObject(Message.class);
                        if (msg != null) {
                            if (msg.getMessageId() == null || msg.getMessageId().isEmpty()) {
                                msg.setMessageId(doc.getId());
                            }
                            remoteMessages.add(msg);
                        }
                    }

                    // Убираем локальные pending-элементы, которые уже пришли из Firestore
                    Iterator<Message> it = pendingUploads.iterator();
                    while (it.hasNext()) {
                        Message p = it.next();
                        for (Message r : remoteMessages) {
                            if (p.getMessageId() != null && p.getMessageId().equals(r.getMessageId())) {
                                it.remove();
                                break;
                            }
                        }
                    }

                    boolean shouldScroll = isInitialSnapshot || remoteMessages.size() > previousRemoteSize;
                    rebuildDisplayedMessages(shouldScroll);

                    if (!remoteMessages.isEmpty()) {
                        Message lastMsg = remoteMessages.get(remoteMessages.size() - 1);
                        String lastId = lastMsg.getMessageId();
                        boolean isNewMessage = !isInitialSnapshot
                                && remoteMessages.size() > previousRemoteSize
                                && lastId != null
                                && !lastId.equals(lastProcessedMessageId);

                        if (isInitialSnapshot) {
                            lastProcessedMessageId = lastId;
                            isInitialSnapshot = false;
                        } else if (isNewMessage) {
                            lastProcessedMessageId = lastId;
                            // AI-анализ запускаем только для ВХОДЯЩИХ сообщений (не своих)
                            if (Message.TYPE_TEXT.equals(lastMsg.getEffectiveType())
                                    && !myUid.equals(lastMsg.getSenderId())) {
                                sendToAI();
                            }
                        }
                    } else {
                        isInitialSnapshot = false;
                    }
                });
    }

    private void rebuildDisplayedMessages(boolean scrollToBottom) {
        messageList.clear();
        messageList.addAll(remoteMessages);
        messageList.addAll(pendingUploads);

        if (messageList.isEmpty()) {
            messagesAdapter.notifyDataSetChanged();
            showState(State.EMPTY, null);
            return;
        }

        showState(State.CONTENT, null);
        if (isInitialSnapshot) {
            messagesAdapter.markAllExistingAsAnimated();
        }
        messagesAdapter.notifyDataSetChanged();
        if (scrollToBottom) {
            binding.rvMessages.scrollToPosition(messageList.size() - 1);
        }
    }

    private void sendMessageToFirestore(String text) {
        String msgId = db.collection("chats")
                .document(chatId)
                .collection("messages")
                .document().getId();
        Message newMsg = new Message(msgId, myUid, receiverId, text, null);

        binding.btnSend.setEnabled(false);
        // Используем Java-объект для корректной работы @ServerTimestamp
        db.collection("chats")
                .document(chatId)
                .collection("messages")
                .document(msgId)
                .set(newMsg)
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    binding.btnSend.setEnabled(true);
                    if (!task.isSuccessful()) {
                        toast(getString(R.string.chat_error_send, UiHelper.safeErrorMessage(this, task.getException())));
                    } else {
                        binding.etMessage.setText("");
                    }
                });
    }

    private void showEditMessageDialog(Message message) {
        if (message == null || message.getMessageId() == null) return;
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_input, null);
        TextInputLayout til = dialogView.findViewById(R.id.tilDialogInput);
        TextInputEditText et = dialogView.findViewById(R.id.etDialogInput);
        til.setHint(getString(R.string.chat_message_hint));
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if (message.getText() != null) {
            et.setText(message.getText());
            et.setSelection(message.getText().length());
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.chat_edit_message_title)
                .setView(dialogView)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String updatedText = et.getText() != null ? et.getText().toString().trim() : "";
                    if (updatedText.isEmpty()) {
                        toast(getString(R.string.chat_empty_message));
                        return;
                    }
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("text", updatedText);
                    updates.put("isEdited", true);
                    db.collection("chats")
                            .document(chatId)
                            .collection("messages")
                            .document(message.getMessageId())
                            .update(updates)
                            .addOnSuccessListener(this, unused -> toast(getString(R.string.chat_message_updated)))
                            .addOnFailureListener(this, e ->
                                    toast(getString(R.string.chat_error_send, UiHelper.safeErrorMessage(this, e))));
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void showAiReplyInputDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_input, null);
        TextInputLayout til = dialogView.findViewById(R.id.tilDialogInput);
        TextInputEditText et = dialogView.findViewById(R.id.etDialogInput);
        til.setHint(getString(R.string.chat_ai_reply_hint));
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        String draftFromComposer = binding.etMessage.getText() != null
                ? binding.etMessage.getText().toString().trim()
                : "";
        if (!draftFromComposer.isEmpty()) {
            et.setText(draftFromComposer);
            et.setSelection(draftFromComposer.length());
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.chat_ai_reply_title)
                .setView(dialogView)
                .setPositiveButton(R.string.chat_ai_generate, (dialog, which) -> {
                    String userInput = et.getText() != null ? et.getText().toString().trim() : "";
                    if (!userInput.isEmpty()) {
                        generateAndPreviewAiReply(userInput);
                    } else {
                        toast(getString(R.string.chat_empty_message));
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void generateAndPreviewAiReply(String shortDraft) {
        AlertDialog loadingDialog = new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.chat_ai_generating)
                .setView(createCenteredProgress())
                .setCancelable(false)
                .show();

        NotiFlyAI.generateExpandedReply(shortDraft, new NotiFlyAI.AIResultCallback() {
            @Override
            public void onSuccess(String expanded) {
                runOnUiThread(() -> {
                    // Всегда закрываем диалог загрузки, даже если активность уничтожена
                    if (loadingDialog.isShowing()) {
                        loadingDialog.dismiss();
                    }
                    if (isFinishing() || isDestroyed()) return;
                    new MaterialAlertDialogBuilder(ChatActivity.this)
                            .setTitle(R.string.chat_ai_preview_title)
                            .setMessage(expanded)
                            .setPositiveButton(R.string.chat_ai_send_now, (d, w) -> sendMessageToFirestore(expanded))
                            .setNeutralButton(R.string.chat_ai_use_in_field, (d, w) -> {
                                binding.etMessage.setText(expanded);
                                binding.etMessage.setSelection(expanded.length());
                                binding.etMessage.requestFocus();
                            })
                            .setNegativeButton(R.string.action_cancel, null)
                            .show();
                });
            }

            @Override
            public void onError(String errorMessage) {
                runOnUiThread(() -> {
                    // Всегда закрываем диалог загрузки, даже если активность уничтожена
                    if (loadingDialog.isShowing()) {
                        loadingDialog.dismiss();
                    }
                    if (isFinishing() || isDestroyed()) return;
                    toast(getString(R.string.chat_ai_error));
                });
            }
        });
    }

    private View createCenteredProgress() {
        ProgressBar pb = new ProgressBar(this);
        int pad = (int) UiHelper.dp(this, 16);
        pb.setPadding(pad, pad, pad, pad);
        return pb;
    }

    private void sendToAI() {
        if (remoteMessages.isEmpty()) return;
        StringBuilder context = new StringBuilder();
        int startIndex = Math.max(0, remoteMessages.size() - 5);
        for (int i = startIndex; i < remoteMessages.size(); i++) {
            Message msg = remoteMessages.get(i);
            String sender = (msg.getSenderId() != null && msg.getSenderId().equals(myUid)) ? "Me" : receiverName;
            context.append(sender).append(": ").append(msg.getText() != null ? msg.getText() : "").append("\n");
        }

        NotiFlyAI.shouldSetReminder(context.toString(), myUid, receiverId, (setReminder, title, eventTimeMillis) -> {
            if (!setReminder || eventTimeMillis <= System.currentTimeMillis()) return;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (reminderManager.hasSimilarReminder(title, eventTimeMillis)) return;

                Reminder myReminder = new Reminder(
                        UUID.randomUUID().toString(),
                        myUid,
                        title,
                        eventTimeMillis
                );
                reminderManager.addReminder(myReminder);

                Reminder receiverReminder = new Reminder(
                        UUID.randomUUID().toString(),
                        receiverId,
                        title,
                        eventTimeMillis
                );
                Map<String, Object> reminderMap = new HashMap<>();
                reminderMap.put("id", receiverReminder.getId());
                reminderMap.put("userId", receiverReminder.getUserId());
                reminderMap.put("title", receiverReminder.getTitle());
                reminderMap.put("eventTimeMillis", receiverReminder.getEventTimeMillis());
                db.collection("reminders").document(receiverReminder.getId()).set(reminderMap);

                toast(getString(R.string.chat_reminder_created, title));
            });
        });
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private enum State {
        LOADING, CONTENT, EMPTY, ERROR
    }
}
