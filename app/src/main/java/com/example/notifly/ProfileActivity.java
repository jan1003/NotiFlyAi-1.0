package com.example.notifly;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.example.notifly.databinding.ActivityProfileBinding;
import com.example.notifly.models.Contact;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

public class ProfileActivity extends AppCompatActivity {

    private ActivityProfileBinding binding;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private String userId;
    private String name;
    private String email;
    private String avatarUrl;
    private int priority;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        userId = getIntent().getStringExtra("userId");
        name = getIntent().getStringExtra("name");
        email = getIntent().getStringExtra("email");
        avatarUrl = getIntent().getStringExtra("avatar");
        priority = UiHelper.clampPriority(getIntent().getIntExtra("priority", 3));
        boolean fromChat = getIntent().getBooleanExtra("fromChat", false);

        if (name == null || name.trim().isEmpty()) {
            name = getString(R.string.default_user_name);
        }
        if (email == null || email.trim().isEmpty()) {
            email = "—";
        }

        binding.toolbarProfile.setNavigationOnClickListener(v -> {
            finish();
            UiHelper.applyCloseTransition(this);
        });

        binding.tvProfileName.setText(name);
        binding.tvProfileEmail.setText(email);
        updatePriorityUi();

        if (avatarUrl != null && !avatarUrl.isEmpty()) {
            Glide.with(this)
                    .load(avatarUrl)
                    .circleCrop()
                    .placeholder(R.drawable.default_avatar)
                    .error(R.drawable.default_avatar)
                    .into(binding.ivProfileAvatar);
        } else {
            Glide.with(this)
                    .load(R.drawable.default_avatar)
                    .circleCrop()
                    .into(binding.ivProfileAvatar);
        }

        boolean hasUserId = userId != null && !userId.isEmpty() && mAuth.getCurrentUser() != null;
        if (!hasUserId) {
            binding.dividerPriority.setVisibility(View.GONE);
            binding.rowChangePriority.setVisibility(View.GONE);
            binding.btnOpenChat.setVisibility(View.GONE);
        } else {
            binding.tvProfilePriorityBadge.setVisibility(View.VISIBLE);
            binding.rowChangePriority.setOnClickListener(v -> showPriorityDialog());
            binding.btnOpenChat.setVisibility(fromChat ? View.GONE : View.VISIBLE);
            binding.btnOpenChat.setOnClickListener(v -> {
                Intent i = new Intent(this, ChatActivity.class);
                i.putExtra("receiverId", userId);
                i.putExtra("receiverName", name);
                i.putExtra("receiverEmail", email);
                i.putExtra("receiverAvatar", avatarUrl);
                i.putExtra("receiverPriority", priority);
                startActivity(i);
                UiHelper.applyOpenTransition(this);
            });
            UiHelper.applyPressEffect(binding.btnOpenChat);
        }

        UiHelper.animateFadeSlideIn(binding.ivProfileAvatar, 0);
        UiHelper.animateFadeSlideIn(binding.tvProfileName, 50);
        UiHelper.animateFadeSlideIn(binding.cardProfileInfo, 90);
        if (binding.btnOpenChat.getVisibility() == View.VISIBLE) {
            UiHelper.animateFadeSlideIn(binding.btnOpenChat, 130);
        }
    }

    private void updatePriorityUi() {
        String label = UiHelper.getPriorityLabel(this, priority);
        String formatted = getString(R.string.users_priority_format, priority, label);
        binding.tvProfilePriorityBadge.setText(formatted);
        binding.tvProfilePriorityBadge.setTextColor(UiHelper.getPriorityFgColor(this, priority));
        binding.tvProfilePriorityBadge.setBackgroundTintList(
                ColorStateList.valueOf(UiHelper.getPriorityBgColor(this, priority))
        );
        binding.tvProfilePriorityValue.setText(formatted);
    }

    private void showPriorityDialog() {
        if (mAuth.getCurrentUser() == null || userId == null) return;
        String myUid = mAuth.getCurrentUser().getUid();

        View view = LayoutInflater.from(this).inflate(R.layout.dialog_priority_picker, null);
        Slider slider = view.findViewById(R.id.sliderPriority);
        TextView tvPreview = view.findViewById(R.id.tvPriorityPreview);

        slider.setValue(priority);
        updateDialogPreview(tvPreview, priority);
        slider.addOnChangeListener((s, value, fromUser) -> updateDialogPreview(tvPreview, (int) value));

        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.dialog_priority_title, name))
                .setView(view)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    int newPriority = UiHelper.clampPriority((int) slider.getValue());
                    db.collection("contacts")
                            .document(myUid)
                            .collection("list")
                            .document(userId)
                            .set(new Contact(userId, newPriority))
                            .addOnSuccessListener(this, unused -> {
                                priority = newPriority;
                                updatePriorityUi();
                                Toast.makeText(this, R.string.priority_saved, Toast.LENGTH_SHORT).show();
                            })
                            .addOnFailureListener(this, e ->
                                    Toast.makeText(this, getString(R.string.error_load_prefix, UiHelper.safeErrorMessage(this, e)), Toast.LENGTH_SHORT).show());
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void updateDialogPreview(TextView tv, int p) {
        tv.setText(getString(R.string.users_priority_format, p, UiHelper.getPriorityLabel(this, p)));
        tv.setTextColor(UiHelper.getPriorityFgColor(this, p));
        tv.setBackgroundTintList(ColorStateList.valueOf(UiHelper.getPriorityBgColor(this, p)));
    }
}
