package com.example.notifly;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.bumptech.glide.Glide;
import com.example.notifly.adapters.RemindersAdapter;
import com.example.notifly.databinding.ActivitySettingsBinding;
import com.example.notifly.models.Reminder;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SettingsActivity extends BaseActivity implements RemindersAdapter.OnReminderActionListener {

    private ActivitySettingsBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private FirebaseStorage storage;
    private String myUid;
    private ReminderManager reminderManager;
    private RemindersAdapter remindersAdapter;
    private List<Reminder> reminderList;

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::uploadAvatar);

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    toast(getString(R.string.settings_notification_permission_denied));
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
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

        binding.toolbarSettings.setNavigationOnClickListener(v -> {
            finish();
            UiHelper.applyCloseTransition(this);
        });

        UiHelper.animateFadeSlideIn(binding.cardProfile, 0);
        UiHelper.animateFadeSlideIn(binding.cardNotifications, 50);
        UiHelper.animateFadeSlideIn(binding.cardReminders, 100);
        UiHelper.animateFadeSlideIn(binding.cardAppearance, 150);
        UiHelper.animateFadeSlideIn(binding.cardLanguage, 200);
        UiHelper.applyPressEffect(binding.btnSaveName);
        UiHelper.applyPressEffect(binding.btnSignOut);

        setupThemePicker();
        setupLanguagePicker();

        loadProfile();
        setupReminders();
        syncRemindersFromFirestore();
        setupListeners();
    }

    private void setupThemePicker() {
        int checkedId;
        switch (ThemeManager.getTheme(this)) {
            case ThemeManager.GREEN:
                checkedId = R.id.radioThemeGreen;
                break;
            case ThemeManager.PURPLE:
                checkedId = R.id.radioThemePurple;
                break;
            case ThemeManager.ORANGE:
                checkedId = R.id.radioThemeOrange;
                break;
            case ThemeManager.RED:
                checkedId = R.id.radioThemeRed;
                break;
            case ThemeManager.BLUE:
            default:
                checkedId = R.id.radioThemeBlue;
                break;
        }
        binding.radioTheme.check(checkedId);

        binding.radioTheme.setOnCheckedChangeListener((group, id) -> {
            String selected;
            if (id == R.id.radioThemeGreen) {
                selected = ThemeManager.GREEN;
            } else if (id == R.id.radioThemePurple) {
                selected = ThemeManager.PURPLE;
            } else if (id == R.id.radioThemeOrange) {
                selected = ThemeManager.ORANGE;
            } else if (id == R.id.radioThemeRed) {
                selected = ThemeManager.RED;
            } else {
                selected = ThemeManager.BLUE;
            }

            if (selected.equals(ThemeManager.getTheme(this))) {
                return;
            }

            ThemeManager.setTheme(this, selected);
            // Пересоздаём и настройки, и все остальные экраны в стеке,
            // чтобы новая тема применилась везде, включая окно чатов.
            recreateAllExcept(this);
            recreate();
        });
    }

    private void setupLanguagePicker() {
        String current = LocaleManager.getLanguage(this);
        int checkedId;
        switch (current) {
            case LocaleManager.ENGLISH:
                checkedId = R.id.radioLangEnglish;
                break;
            case LocaleManager.GERMAN:
                checkedId = R.id.radioLangGerman;
                break;
            case LocaleManager.ARMENIAN:
                checkedId = R.id.radioLangArmenian;
                break;
            case LocaleManager.RUSSIAN:
            default:
                checkedId = R.id.radioLangRussian;
                break;
        }
        binding.radioLanguage.check(checkedId);

        binding.radioLanguage.setOnCheckedChangeListener((group, id) -> {
            String selected;
            if (id == R.id.radioLangEnglish) {
                selected = LocaleManager.ENGLISH;
            } else if (id == R.id.radioLangGerman) {
                selected = LocaleManager.GERMAN;
            } else if (id == R.id.radioLangArmenian) {
                selected = LocaleManager.ARMENIAN;
            } else {
                selected = LocaleManager.RUSSIAN;
            }

            if (selected.equals(LocaleManager.getLanguage(this))) {
                return;
            }

            LocaleManager.setLanguage(this, selected);
            // Пересоздаём все экраны в стеке, чтобы новый язык применился везде.
            recreateAllExcept(this);
            recreate();
        });
    }

    private void loadProfile() {
        db.collection("users").document(myUid).get()
                .addOnSuccessListener(this, doc -> {
                    if (isFinishing() || isDestroyed() || !doc.exists()) return;
                    String name = doc.getString("name");
                    String avatar = doc.getString("avatarUrl");
                    if (name != null) {
                        binding.etDisplayName.setText(name);
                    }
                    loadAvatar(avatar);
                })
                .addOnFailureListener(this, e ->
                        toast(getString(R.string.error_load_prefix, UiHelper.safeErrorMessage(this, e))));
    }

    private void loadAvatar(String avatarUrl) {
        if (avatarUrl != null && !avatarUrl.isEmpty()) {
            Glide.with(this)
                    .load(avatarUrl)
                    .circleCrop()
                    .placeholder(R.drawable.default_avatar)
                    .error(R.drawable.default_avatar)
                    .into(binding.ivMyAvatar);
        } else {
            Glide.with(this)
                    .load(R.drawable.default_avatar)
                    .circleCrop()
                    .into(binding.ivMyAvatar);
        }
    }

    private void setupReminders() {
        reminderList = reminderManager.getAllReminders();
        remindersAdapter = new RemindersAdapter(reminderList, this);
        binding.rvReminders.setLayoutManager(new LinearLayoutManager(this));
        binding.rvReminders.setAdapter(remindersAdapter);
        updateRemindersEmptyState();
    }

    private void syncRemindersFromFirestore() {
        db.collection("reminders")
                .whereEqualTo("userId", myUid)
                .get()
                .addOnSuccessListener(this, snapshot -> {
                    if (isFinishing() || isDestroyed()) return;
                    boolean changed = false;
                    for (DocumentSnapshot doc : snapshot.getDocuments()) {
                        String id = doc.getString("id");
                        if (id == null || id.isEmpty()) id = doc.getId();
                        String title = doc.getString("title");
                        Long eventTime = doc.getLong("eventTimeMillis");
                        if (title == null || eventTime == null || eventTime <= 0L) continue;
                        if (!reminderManager.hasReminderId(id)) {
                            reminderManager.addReminder(new Reminder(id, myUid, title, eventTime));
                            changed = true;
                        }
                    }
                    if (changed) {
                        refreshReminders();
                    }
                });
    }

    private void setupListeners() {
        binding.avatarContainer.setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        binding.btnSaveName.setOnClickListener(v -> {
            String newName = binding.etDisplayName.getText() != null
                    ? binding.etDisplayName.getText().toString().trim()
                    : "";
            if (newName.isEmpty()) {
                binding.tilDisplayName.setError(getString(R.string.error_empty_name));
                return;
            }
            binding.tilDisplayName.setError(null);
            binding.btnSaveName.setEnabled(false);

            db.collection("users").document(myUid)
                    .update("name", newName)
                    .addOnSuccessListener(this, unused -> {
                        if (isFinishing() || isDestroyed()) return;
                        binding.btnSaveName.setEnabled(true);
                        toast(getString(R.string.settings_name_updated));
                    })
                    .addOnFailureListener(this, e -> {
                        if (isFinishing() || isDestroyed()) return;
                        binding.btnSaveName.setEnabled(true);
                        toast(getString(R.string.settings_name_error, UiHelper.safeErrorMessage(this, e)));
                    });
        });

        SharedPreferences prefs = getSharedPreferences("NotiFlyPrefs", MODE_PRIVATE);
        binding.switchBusyMode.setChecked(prefs.getBoolean("IS_BUSY_MODE", false));
        binding.switchBusyMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean("IS_BUSY_MODE", isChecked).apply();
            if (isChecked) {
                requestNotificationPermissionIfNeeded();
            }
            toast(getString(isChecked ? R.string.settings_busy_mode_on : R.string.settings_busy_mode_off));
        });

        binding.btnSignOut.setOnClickListener(view ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.settings_sign_out_title)
                        .setMessage(R.string.settings_sign_out_message)
                        .setPositiveButton(R.string.settings_sign_out, (dialog, which) -> {
                            mAuth.signOut();
                            Intent intent = new Intent(this, LoginActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            UiHelper.applyCloseTransition(this);
                            finishAffinity();
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show()
        );
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }

    private void uploadAvatar(Uri selected) {
        if (selected == null) return;
        binding.progressAvatar.setVisibility(View.VISIBLE);
        binding.avatarContainer.setEnabled(false);

        Glide.with(this).load(selected).circleCrop().into(binding.ivMyAvatar);

        StorageReference ref = storage.getReference("avatars/" + myUid);
        ref.putFile(selected)
                .addOnSuccessListener(this, taskSnapshot ->
                        ref.getDownloadUrl()
                                .addOnSuccessListener(this, uri -> {
                                    Map<String, Object> update = new HashMap<>();
                                    update.put("avatarUrl", uri.toString());
                                    db.collection("users").document(myUid).update(update)
                                            .addOnSuccessListener(this, unused -> {
                                                if (isFinishing() || isDestroyed()) return;
                                                binding.progressAvatar.setVisibility(View.GONE);
                                                binding.avatarContainer.setEnabled(true);
                                                toast(getString(R.string.settings_avatar_updated));
                                            })
                                            .addOnFailureListener(this, this::handleAvatarError);
                                })
                                .addOnFailureListener(this, this::handleAvatarError))
                .addOnFailureListener(this, this::handleAvatarError);
    }

    private void handleAvatarError(Exception e) {
        if (isFinishing() || isDestroyed()) return;
        binding.progressAvatar.setVisibility(View.GONE);
        binding.avatarContainer.setEnabled(true);
        toast(getString(R.string.settings_avatar_error, UiHelper.safeErrorMessage(this, e)));
    }

    @Override
    public void onEdit(Reminder reminder) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_single_input, null);
        TextInputLayout til = dialogView.findViewById(R.id.tilDialogInput);
        TextInputEditText etTitle = dialogView.findViewById(R.id.etDialogInput);
        til.setHint(getString(R.string.settings_reminder_title_hint));
        etTitle.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etTitle.setText(reminder.getTitle());
        if (reminder.getTitle() != null) {
            etTitle.setSelection(reminder.getTitle().length());
        }

        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(reminder.getEventTimeMillis());

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_reminder_edit_title)
                .setView(dialogView)
                .setPositiveButton(R.string.action_continue, (dialog, which) -> {
                    String newTitle = etTitle.getText() != null ? etTitle.getText().toString().trim() : "";
                    if (newTitle.isEmpty()) {
                        toast(getString(R.string.error_fill_all_fields));
                        return;
                    }
                    DatePickerDialog datePickerDialog = new DatePickerDialog(this,
                            (view, year, month, dayOfMonth) -> {
                                calendar.set(year, month, dayOfMonth);
                                TimePickerDialog timePickerDialog = new TimePickerDialog(this,
                                        (view1, hourOfDay, minute) -> {
                                            calendar.set(Calendar.HOUR_OF_DAY, hourOfDay);
                                            calendar.set(Calendar.MINUTE, minute);
                                            calendar.set(Calendar.SECOND, 0);
                                            calendar.set(Calendar.MILLISECOND, 0);

                                            Reminder newReminder = new Reminder(
                                                    reminder.getId(),
                                                    reminder.getUserId(),
                                                    newTitle,
                                                    calendar.getTimeInMillis()
                                            );
                                            boolean exact = reminderManager.updateReminder(reminder, newReminder);
                                            refreshReminders();
                                            toast(getString(exact
                                                    ? R.string.settings_reminder_updated
                                                    : R.string.settings_exact_alarm_note));
                                        },
                                        calendar.get(Calendar.HOUR_OF_DAY),
                                        calendar.get(Calendar.MINUTE),
                                        true);
                                timePickerDialog.show();
                            },
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH),
                            calendar.get(Calendar.DAY_OF_MONTH));
                    datePickerDialog.show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @Override
    public void onDelete(Reminder reminder) {
        reminderManager.deleteReminder(reminder);
        db.collection("reminders").document(reminder.getId()).delete();
        refreshReminders();
        toast(getString(R.string.settings_reminder_deleted));
    }

    private void refreshReminders() {
        reminderList.clear();
        reminderList.addAll(reminderManager.getAllReminders());
        remindersAdapter.notifyDataSetChanged();
        updateRemindersEmptyState();
    }

    private void updateRemindersEmptyState() {
        boolean isEmpty = reminderList == null || reminderList.isEmpty();
        binding.layoutRemindersEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        binding.rvReminders.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
