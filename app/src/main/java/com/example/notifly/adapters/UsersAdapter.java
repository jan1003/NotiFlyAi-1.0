package com.example.notifly.adapters;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.notifly.ProfileActivity;
import com.example.notifly.R;
import com.example.notifly.UiHelper;
import com.example.notifly.databinding.ItemUserBinding;
import com.example.notifly.models.ChatMetadata;
import com.example.notifly.models.User;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class UsersAdapter extends RecyclerView.Adapter<UsersAdapter.UserViewHolder> {

    public interface OnUserClickListener {
        void onUserClick(User user);
    }

    private final List<User> userList;
    private final Map<String, Integer> priorityMap;
    private final Map<String, ChatMetadata> chatMetadataMap;
    private final OnUserClickListener onUserClickListener;

    public UsersAdapter(List<User> userList, Map<String, Integer> priorityMap, Map<String, ChatMetadata> chatMetadataMap, OnUserClickListener listener) {
        this.userList = userList;
        this.priorityMap = priorityMap;
        this.chatMetadataMap = chatMetadataMap;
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
        ChatMetadata metadata = user.getUserId() != null ? chatMetadataMap.get(user.getUserId()) : null;
        holder.bind(user, priority, metadata, onUserClickListener);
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

        void bind(final User user, final int priority, final ChatMetadata metadata, final OnUserClickListener listener) {
            Context context = binding.getRoot().getContext();
            String displayName = (user.getName() != null && !user.getName().trim().isEmpty())
                    ? user.getName()
                    : context.getString(R.string.default_user_name);
            String email = user.getEmail() != null ? user.getEmail() : "";

            // Всегда показываем имя пользователя
            binding.tvUserName.setText(displayName);
            binding.tvUserName.setTextColor(UiHelper.themeColor(context, 0)); // Стандартный цвет
            binding.tvUserName.setTypeface(binding.tvUserName.getTypeface(), android.graphics.Typeface.NORMAL);

            binding.tvPriority.setText(context.getString(R.string.users_priority_short, priority));
            binding.tvPriority.setTextColor(UiHelper.getPriorityFgColor(context, priority));
            binding.tvPriority.setBackgroundTintList(
                    ColorStateList.valueOf(UiHelper.getPriorityBgColor(context, priority))
            );

            // Отображаем статус "последний раз в сети" и непрочитанные сообщения
            if (metadata != null) {
                // Показываем время последнего сообщения
                if (metadata.getLastMessageTime() != null && metadata.getLastMessageTime() > 0) {
                    String timeText = formatMessageTime(context, metadata.getLastMessageTime());
                    binding.tvUserEmail.setText(timeText);
                } else {
                    binding.tvUserEmail.setText(email);
                }
                
                // Показываем бейдж с количеством непрочитанных сообщений
                if (metadata.isHasUnread() && metadata.getUnreadCount() > 0) {
                    binding.tvUnreadBadge.setVisibility(View.VISIBLE);
                    binding.tvUnreadBadge.setText(String.valueOf(metadata.getUnreadCount()));
                    // Делаем имя жирным для непрочитанных
                    binding.tvUserName.setTypeface(binding.tvUserName.getTypeface(), android.graphics.Typeface.BOLD);
                } else {
                    binding.tvUnreadBadge.setVisibility(View.GONE);
                }
            } else {
                // Если нет метаданных, показываем email
                binding.tvUserEmail.setText(email);
                binding.tvUnreadBadge.setVisibility(View.GONE);
            }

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
        
        /**
         * Форматирует время последнего сообщения для отображения в списке чатов.
         */
        private String formatMessageTime(Context context, long timestamp) {
            long now = System.currentTimeMillis();
            long diff = now - timestamp;
            
            // Если сообщение сегодня, показываем время
            if (diff < 86400000) { // менее 24 часов
                SimpleDateFormat sdf = new SimpleDateFormat("HH:mm", Locale.getDefault());
                return sdf.format(new Date(timestamp));
            }
            // Если вчера, показываем "Вчера"
            else if (diff < 172800000) { // менее 48 часов
                return context.getString(R.string.last_message_yesterday);
            }
            // Иначе показываем дату
            else {
                SimpleDateFormat sdf = new SimpleDateFormat("dd.MM.yy", Locale.getDefault());
                return sdf.format(new Date(timestamp));
            }
        }
    }
}
