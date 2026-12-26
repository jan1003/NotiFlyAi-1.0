package com.example.notifly.adapters;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.notifly.ProfileActivity;
import com.example.notifly.R;
import com.example.notifly.UiHelper;
import com.example.notifly.databinding.ItemUserBinding;
import com.example.notifly.models.User;

import java.util.List;
import java.util.Map;

public class UsersAdapter extends RecyclerView.Adapter<UsersAdapter.UserViewHolder> {

    public interface OnUserClickListener {
        void onUserClick(User user);
    }

    private final List<User> userList;
    private final Map<String, Integer> priorityMap;
    private final OnUserClickListener onUserClickListener;

    public UsersAdapter(List<User> userList, Map<String, Integer> priorityMap, OnUserClickListener listener) {
        this.userList = userList;
        this.priorityMap = priorityMap;
        this.onUserClickListener = listener;
    }

    @NonNull
    @Override
    public UserViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemUserBinding binding = ItemUserBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new UserViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull UserViewHolder holder, int position) {
        User user = userList.get(position);
        Integer mapped = user.getUserId() != null ? priorityMap.get(user.getUserId()) : null;
        int priority = UiHelper.clampPriority(mapped != null ? mapped : (user.getPriority() > 0 ? user.getPriority() : 3));
        holder.bind(user, priority, onUserClickListener);
    }

    @Override
    public int getItemCount() {
        return userList.size();
    }

    static class UserViewHolder extends RecyclerView.ViewHolder {
        private final ItemUserBinding binding;

        UserViewHolder(ItemUserBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            UiHelper.applyPressEffect(binding.getRoot());
        }

        void bind(final User user, final int priority, final OnUserClickListener listener) {
            Context context = binding.getRoot().getContext();
            String displayName = (user.getName() != null && !user.getName().trim().isEmpty())
                    ? user.getName()
                    : context.getString(R.string.default_user_name);
            String email = user.getEmail() != null ? user.getEmail() : "";

            binding.tvUserName.setText(displayName);
            binding.tvUserEmail.setText(email);

            binding.tvPriority.setText(context.getString(R.string.users_priority_short, priority));
            binding.tvPriority.setTextColor(UiHelper.getPriorityFgColor(context, priority));
            binding.tvPriority.setBackgroundTintList(
                    ColorStateList.valueOf(UiHelper.getPriorityBgColor(context, priority))
            );

            if (user.getAvatarUrl() != null && !user.getAvatarUrl().isEmpty()) {
                Glide.with(context)
                        .load(user.getAvatarUrl())
                        .circleCrop()
                        .placeholder(R.drawable.default_avatar)
                        .error(R.drawable.default_avatar)
                        .into(binding.ivAvatar);
            } else {
                Glide.with(context)
                        .load(R.drawable.default_avatar)
                        .circleCrop()
                        .into(binding.ivAvatar);
            }

            binding.getRoot().setOnClickListener(v -> listener.onUserClick(user));
            binding.ivAvatar.setOnClickListener(v -> {
                Intent i = new Intent(context, ProfileActivity.class);
                i.putExtra("userId", user.getUserId());
                i.putExtra("name", displayName);
                i.putExtra("email", email);
                i.putExtra("avatar", user.getAvatarUrl());
                i.putExtra("priority", priority);
                context.startActivity(i);
                if (context instanceof android.app.Activity) {
                    UiHelper.applyOpenTransition((android.app.Activity) context);
                }
            });
        }
    }
}
