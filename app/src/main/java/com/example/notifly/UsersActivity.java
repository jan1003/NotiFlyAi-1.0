package com.example.notifly;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.notifly.adapters.UsersAdapter;
import com.example.notifly.databinding.ActivityUsersBinding;
import com.example.notifly.models.ChatMetadata;
import com.example.notifly.models.Contact;
import com.example.notifly.models.User;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentChange;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class UsersActivity extends BaseActivity {

    private ActivityUsersBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private UsersAdapter usersAdapter;
    private final List<User> userList = new ArrayList<>();
    private final Map<String, Integer> priorityMap = new HashMap<>();
    private final Map<String, ChatMetadata> chatMetadataMap = new HashMap<>();

    private String myUid = "";
    private boolean hasAnimatedInitialList = false;
    private ListenerRegistration incomingCallListener;
    private final Set<String> shownCallIds = new HashSet<>();

    // Защита от параллельных/зацикленных загрузок (например, после пересоздания
    // Activity при смене темы/языка onCreate и onResume могут запустить загрузку одновременно).
    private int loadGeneration = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityUsersBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        if (mAuth.getCurrentUser() == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        myUid = mAuth.getCurrentUser().getUid();

        UiHelper.applyPressEffect(binding.btnStartChat);
        binding.btnSettings.setOnClickListener(v -> {
            startActivity(new Intent(UsersActivity.this, SettingsActivity.class));
            UiHelper.applyOpenTransition(this);
        });
        binding.btnStartChat.setOnClickListener(v -> showNewChatDialog());
        binding.btnRetryUsers.setOnClickListener(v -> loadPrioritiesThenUsers());

        setupUsersAdapter();
        // Загрузку списка запускаем только в onResume, чтобы избежать
        // параллельных загрузок при пересоздании Activity (onCreate + onResume).
        listenIncomingCalls();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (incomingCallListener != null) {
            incomingCallListener.remove();
            incomingCallListener = null;
        }
    }

    private void listenIncomingCalls() {
        if (incomingCallListener != null) {
            incomingCallListener.remove();
        }
        incomingCallListener = db.collection("calls")
                .whereEqualTo("calleeId", myUid)
                .whereEqualTo("status", "ringing")
                .addSnapshotListener(this, (snapshots, error) -> {
                    if (snapshots == null || isFinishing() || isDestroyed()) return;
                    long now = System.currentTimeMillis();
                    for (DocumentChange dc : snapshots.getDocumentChanges()) {
                        if (dc.getType() != DocumentChange.Type.ADDED) continue;
                        DocumentSnapshot doc = dc.getDocument();
                        String callId = doc.getId();
                        if (shownCallIds.contains(callId)) continue;

                        java.util.Date createdAt = doc.getDate("createdAt");
                        if (createdAt != null && (now - createdAt.getTime()) > 60_000L) {
                            continue;
                        }
                        shownCallIds.add(callId);

                        String callerId = doc.getString("callerId");
                        String callerName = doc.getString("callerName");
                        String callerAvatar = doc.getString("callerAvatar");
                        String chatId = doc.getString("chatId");
                        boolean isVideo = Boolean.TRUE.equals(doc.getBoolean("isVideo"));

                        CallNotificationHelper.showIncomingCallNotification(
                                this, callId, callerId, callerName, callerAvatar, chatId, isVideo
                        );
                        Intent intent = new Intent(this, IncomingCallActivity.class);
                        intent.putExtra(CallActivity.EXTRA_CALL_ID, callId);
                        intent.putExtra(CallActivity.EXTRA_PEER_ID, callerId);
                        intent.putExtra(CallActivity.EXTRA_PEER_NAME, callerName);
                        intent.putExtra(CallActivity.EXTRA_PEER_AVATAR, callerAvatar);
                        intent.putExtra(CallActivity.EXTRA_CHAT_ID, chatId);
                        intent.putExtra(CallActivity.EXTRA_IS_VIDEO, isVideo);
                        startActivity(intent);
                    }
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mAuth != null && mAuth.getCurrentUser() == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        // Загружаем/обновляем список при каждом возврате на экран.
        // loadGeneration-защита отбрасывает колбэки устаревших загрузок,
        // а showState(LOADING) показывается только если список пуст.
        loadPrioritiesThenUsers();
    }

    private void setupUsersAdapter() {
        usersAdapter = new UsersAdapter(userList, priorityMap, chatMetadataMap, this::openChatWithUser);
        binding.rvUsers.setLayoutManager(new LinearLayoutManager(this));
        binding.rvUsers.setAdapter(usersAdapter);
    }

    private void showState(State state, String errorMessage) {
        binding.layoutLoading.setVisibility(state == State.LOADING ? View.VISIBLE : View.GONE);
        binding.layoutEmpty.setVisibility(state == State.EMPTY ? View.VISIBLE : View.GONE);
        binding.layoutError.setVisibility(state == State.ERROR ? View.VISIBLE : View.GONE);
        binding.rvUsers.setVisibility(state == State.CONTENT ? View.VISIBLE : View.GONE);
        if (state == State.ERROR && errorMessage != null) {
            binding.tvErrorMessage.setText(errorMessage);
        }
    }

    private void loadPrioritiesThenUsers() {
        // Каждая загрузка получает новый generation; колбэки устаревших
        // загрузок отбрасываются generation-проверкой ниже. Поэтому
        // пересоздание Activity при смене языка не оставляет LOADING навсегда.
        final int generation = ++loadGeneration;

        if (userList.isEmpty()) {
            showState(State.LOADING, null);
        }

        db.collection("contacts").document(myUid).collection("list").get()
                .addOnSuccessListener(this, snapshot -> {
                    if (generation != loadGeneration || isFinishing() || isDestroyed()) {
                        return;
                    }
                    priorityMap.clear();
                    List<String> contactIds = new ArrayList<>();
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        Long raw = doc.getLong("priority");
                        int p = raw != null ? UiHelper.clampPriority(raw.intValue()) : 3;
                        priorityMap.put(doc.getId(), p);
                        contactIds.add(doc.getId());
                    }
                    loadUsersByIds(generation, contactIds);
                })
                .addOnFailureListener(this, e -> {
                    if (generation != loadGeneration || isFinishing() || isDestroyed()) return;
                    if (userList.isEmpty()) {
                        showState(State.ERROR, UiHelper.safeErrorMessage(this, e));
                    } else {
                        toast(getString(R.string.error_load_prefix, UiHelper.safeErrorMessage(this, e)));
                    }
                });
    }

    /**
     * Загружает метаданные чатов (последнее сообщение, время, статус прочтения).
     */
    private void loadChatMetadata(int generation, List<String> contactIds) {
        chatMetadataMap.clear();
        final java.util.concurrent.atomic.AtomicInteger remaining =
                new java.util.concurrent.atomic.AtomicInteger(contactIds.size());

        for (String contactId : contactIds) {
            String chatId = myUid.compareTo(contactId) < 0 ? myUid + "_" + contactId : contactId + "_" + myUid;
            
            // Создаём метаданные сразу, чтобы они были доступны
            ChatMetadata metadata = new ChatMetadata(chatId, null, null, null, null);
            chatMetadataMap.put(contactId, metadata);
            
            // Загружаем последнее сообщение из чата
            db.collection("chats")
                    .document(chatId)
                    .collection("messages")
                    .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(1)
                    .get()
                    .addOnCompleteListener(this, task -> {
                        if (generation != loadGeneration || isFinishing() || isDestroyed()) {
                            remaining.decrementAndGet();
                            return;
                        }
                        
                        if (task.isSuccessful() && task.getResult() != null && !task.getResult().isEmpty()) {
                            com.example.notifly.models.Message lastMsg = 
                                    task.getResult().getDocuments().get(0).toObject(com.example.notifly.models.Message.class);
                            
                            if (lastMsg != null) {
                                metadata.setLastMessage(lastMsg.getText());
                                metadata.setLastMessageType(lastMsg.getEffectiveType());
                                metadata.setLastSenderId(lastMsg.getSenderId());
                                
                                // Получаем timestamp как Long
                                if (lastMsg.getTimestamp() != null) {
                                    metadata.setLastMessageTime(lastMsg.getTimestamp().getTime());
                                } else {
                                    // Если timestamp null, используем текущее время
                                    metadata.setLastMessageTime(System.currentTimeMillis());
                                }
                                
                                // Подсчитываем непрочитанные сообщения
                                countUnreadMessages(chatId, contactId, metadata);
                            }
                        } else {
                            // Если чата нет или сообщений нет, устанавливаем время в 0
                            metadata.setLastMessageTime(0L);
                        }
                        
                        if (remaining.decrementAndGet() == 0) {
                            runOnUiThread(() -> {
                                if (generation != loadGeneration || isFinishing() || isDestroyed()) {
                                    return;
                                }
                                // После загрузки метаданных обновляем список
                                refreshUserListWithMetadata();
                            });
                        }
                    });
        }
    }
    
    /**
     * Подсчитывает количество непрочитанных сообщений от пользователя.
     */
    private void countUnreadMessages(String chatId, String senderId, ChatMetadata metadata) {
        db.collection("chats")
                .document(chatId)
                .collection("messages")
                .whereEqualTo("senderId", senderId)
                .whereEqualTo("readAt", null)
                .get()
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful() && task.getResult() != null) {
                        metadata.setUnreadCount(task.getResult().size());
                    }
                });
    }
    
    /**
     * Обновляет список пользователей с учётом метаданных чатов.
     */
    private void refreshUserListWithMetadata() {
        if (userList.isEmpty()) return;
        
        // Сортируем по времени последнего сообщения (новые сверху)
        userList.sort((u1, u2) -> {
            ChatMetadata meta1 = chatMetadataMap.get(u1.getUserId());
            ChatMetadata meta2 = chatMetadataMap.get(u2.getUserId());
            
            Long time1 = (meta1 != null && meta1.getLastMessageTime() != null) ? meta1.getLastMessageTime() : 0L;
            Long time2 = (meta2 != null && meta2.getLastMessageTime() != null) ? meta2.getLastMessageTime() : 0L;
            
            // Сортировка по убыванию (новые сообщения сверху)
            return Long.compare(time2, time1);
        });
        
        usersAdapter.notifyDataSetChanged();
    }

    /**
     * Загружает карточки пользователей только для тех, кого добавили в контакты.
     */
    private void loadUsersByIds(int generation, List<String> contactIds) {
        if (contactIds.isEmpty()) {
            userList.clear();
            usersAdapter.notifyDataSetChanged();
            showState(State.EMPTY, null);
            return;
        }

        final Map<String, User> fetched = new HashMap<>();
        final java.util.concurrent.atomic.AtomicInteger remaining =
                new java.util.concurrent.atomic.AtomicInteger(contactIds.size());
        final boolean[] hasError = {false};

        for (String contactId : contactIds) {
            db.collection("users").document(contactId).get()
                    .addOnCompleteListener(this, task -> {
                        if (generation != loadGeneration || isFinishing() || isDestroyed()) {
                            // Generation устарел или активность уничтожена —
                            // просто уменьшаем счётчик, UI обновит более свежая загрузка.
                            remaining.decrementAndGet();
                            return;
                        }
                        if (task.isSuccessful() && task.getResult() != null) {
                            DocumentSnapshot doc = task.getResult();
                            User user = doc.toObject(User.class);
                            if (user != null) {
                                if (user.getUserId() == null || user.getUserId().isEmpty()) {
                                    user.setUserId(doc.getId());
                                }
                                fetched.put(doc.getId(), user);
                            }
                        } else {
                            hasError[0] = true;
                        }

                        if (remaining.decrementAndGet() != 0) return;
                        runOnUiThread(() -> {
                            if (generation != loadGeneration || isFinishing() || isDestroyed()) {
                                return;
                            }

                            userList.clear();
                            for (User user : fetched.values()) {
                                if (user.getUserId() == null || user.getUserId().equals(myUid)) continue;
                                Integer savedPriority = priorityMap.get(user.getUserId());
                                user.setPriority(savedPriority != null ? savedPriority : 3);
                                userList.add(user);
                            }

                            // Временная сортировка по имени (будет обновлена после загрузки метаданных)
                            userList.sort(Comparator.comparing(
                                    u -> u.getName() != null ? u.getName().toLowerCase(Locale.getDefault()) : ""
                            ));
                            
                            // Загружаем метаданные чатов для сортировки по последнему сообщению
                            loadChatMetadata(generation, contactIds);

                            if (userList.isEmpty()) {
                                usersAdapter.notifyDataSetChanged();
                                if (hasError[0]) {
                                    showState(State.ERROR, getString(R.string.error_load_prefix,
                                            UiHelper.safeErrorMessage(this, null)));
                                } else {
                                    showState(State.EMPTY, null);
                                }
                            } else {
                                showState(State.CONTENT, null);
                                usersAdapter.notifyDataSetChanged();
                                if (!hasAnimatedInitialList && UiHelper.areAnimationsEnabled(this)) {
                                    binding.rvUsers.setLayoutAnimation(
                                            AnimationUtils.loadLayoutAnimation(this, R.anim.layout_anim_list)
                                    );
                                    binding.rvUsers.scheduleLayoutAnimation();
                                }
                                hasAnimatedInitialList = true;
                            }
                        });
                    });
        }
    }

    private void showNewChatDialog() {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_input, null);
        TextInputLayout til = dialogView.findViewById(R.id.tilDialogInput);
        TextInputEditText et = dialogView.findViewById(R.id.etDialogInput);
        til.setHint(getString(R.string.dialog_new_chat_hint));
        et.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dialog_new_chat_title)
                .setView(dialogView)
                .setPositiveButton(R.string.dialog_new_chat_action, (dialog, which) -> {
                    String enteredEmail = et.getText() != null ? et.getText().toString().trim() : "";
                    if (!enteredEmail.isEmpty()) {
                        findUserByEmail(enteredEmail);
                    } else {
                        toast(getString(R.string.error_empty_email));
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void findUserByEmail(String email) {
        String myEmail = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getEmail() : null;
        if (myEmail != null && myEmail.equalsIgnoreCase(email)) {
            toast(getString(R.string.error_self_chat));
            return;
        }

        // Сначала ищем в уже загруженном списке без учёта регистра
        for (User cached : userList) {
            if (cached.getEmail() != null && cached.getEmail().equalsIgnoreCase(email)) {
                openChatWithUser(cached);
                return;
            }
        }

        db.collection("users")
                .whereEqualTo("email", email)
                .get()
                .addOnCompleteListener(this, task -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (task.isSuccessful() && task.getResult() != null) {
                        List<DocumentSnapshot> docs = task.getResult().getDocuments();
                        if (!docs.isEmpty()) {
                            DocumentSnapshot first = docs.get(0);
                            User user = first.toObject(User.class);
                            if (user != null) {
                                if (user.getUserId() == null || user.getUserId().isEmpty()) {
                                    user.setUserId(first.getId());
                                }
                                if (user.getUserId().equals(myUid)) {
                                    toast(getString(R.string.error_self_chat));
                                    return;
                                }
                                openChatWithUser(user);
                            }
                        } else {
                            toast(getString(R.string.error_user_not_found));
                        }
                    } else {
                        toast(getString(R.string.error_search_prefix, UiHelper.safeErrorMessage(this, task.getException())));
                    }
                });
    }

    private void openChatWithUser(User user) {
        if (user == null || user.getUserId() == null) return;
        Integer cached = priorityMap.get(user.getUserId());
        if (cached != null) {
            goToChat(user, cached);
            return;
        }

        db.collection("contacts")
                .document(myUid)
                .collection("list")
                .document(user.getUserId())
                .get()
                .addOnSuccessListener(this, doc -> {
                    if (doc.exists() && doc.contains("priority")) {
                        Long raw = doc.getLong("priority");
                        int savedPriority = raw != null ? UiHelper.clampPriority(raw.intValue()) : 3;
                        priorityMap.put(user.getUserId(), savedPriority);
                        user.setPriority(savedPriority);
                        usersAdapter.notifyDataSetChanged();
                        goToChat(user, savedPriority);
                    } else {
                        askPriorityAndStartChat(user);
                    }
                })
                .addOnFailureListener(this, e ->
                        toast(getString(R.string.error_load_prefix, UiHelper.safeErrorMessage(this, e))));
    }

    private void askPriorityAndStartChat(User user) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_priority_picker, null);
        Slider slider = view.findViewById(R.id.sliderPriority);
        TextView tvPreview = view.findViewById(R.id.tvPriorityPreview);

        updatePriorityPreview(tvPreview, (int) slider.getValue());
        slider.addOnChangeListener((s, value, fromUser) -> updatePriorityPreview(tvPreview, (int) value));

        String displayName = (user.getName() != null && !user.getName().isEmpty())
                ? user.getName()
                : getString(R.string.default_user_name);

        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.dialog_priority_title, displayName))
                .setView(view)
                .setPositiveButton(R.string.action_continue, (dialog, which) -> {
                    int priority = UiHelper.clampPriority((int) slider.getValue());
                    priorityMap.put(user.getUserId(), priority);
                    user.setPriority(priority);
                    usersAdapter.notifyDataSetChanged();

                    db.collection("contacts")
                            .document(myUid)
                            .collection("list")
                            .document(user.getUserId())
                            .set(new Contact(user.getUserId(), priority))
                            .addOnSuccessListener(unused -> {
                                addContactToList(user, priority);
                                goToChat(user, priority);
                            })
                            .addOnFailureListener(e -> {
                                toast(getString(R.string.error_load_prefix, UiHelper.safeErrorMessage(this, e)));
                                goToChat(user, priority);
                            });
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Добавляет только что созданный контакт в отображаемый список. */
    private void addContactToList(User user, int priority) {
        if (user == null || user.getUserId() == null || user.getUserId().equals(myUid)) return;
        for (User existing : userList) {
            if (user.getUserId().equals(existing.getUserId())) return;
        }
        priorityMap.put(user.getUserId(), priority);
        user.setPriority(priority);
        userList.add(user);
        userList.sort(Comparator.comparing(
                u -> u.getName() != null ? u.getName().toLowerCase(Locale.getDefault()) : ""
        ));
        usersAdapter.notifyDataSetChanged();
        showState(State.CONTENT, null);
        hasAnimatedInitialList = true;
    }

    private void updatePriorityPreview(TextView tv, int priority) {
        tv.setText(getString(R.string.users_priority_format, priority, UiHelper.getPriorityLabel(this, priority)));
        tv.setTextColor(UiHelper.getPriorityFgColor(this, priority));
        tv.setBackgroundTintList(ColorStateList.valueOf(UiHelper.getPriorityBgColor(this, priority)));
    }

    private void goToChat(User user, int priority) {
        Intent i = new Intent(UsersActivity.this, ChatActivity.class);
        i.putExtra("receiverId", user.getUserId());
        i.putExtra("receiverName", user.getName());
        i.putExtra("receiverEmail", user.getEmail());
        i.putExtra("receiverAvatar", user.getAvatarUrl());
        i.putExtra("receiverPriority", priority);
        startActivity(i);
        UiHelper.applyOpenTransition(this);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private enum State {
        LOADING, CONTENT, EMPTY, ERROR
    }
}
