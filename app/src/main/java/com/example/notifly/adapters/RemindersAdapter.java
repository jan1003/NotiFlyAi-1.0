package com.example.notifly.adapters;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.notifly.UiHelper;
import com.example.notifly.databinding.ItemReminderBinding;
import com.example.notifly.models.Reminder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class RemindersAdapter extends RecyclerView.Adapter<RemindersAdapter.ReminderViewHolder> {

    public interface OnReminderActionListener {
        void onEdit(Reminder reminder);
        void onDelete(Reminder reminder);
    }

    private final List<Reminder> reminderList;
    private final OnReminderActionListener listener;

    public RemindersAdapter(List<Reminder> reminderList, OnReminderActionListener listener) {
        this.reminderList = reminderList;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ReminderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemReminderBinding binding = ItemReminderBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new ReminderViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ReminderViewHolder holder, int position) {
        Reminder reminder = reminderList.get(position);
        holder.bind(reminder, listener);
    }

    @Override
    public int getItemCount() {
        return reminderList.size();
    }

    static class ReminderViewHolder extends RecyclerView.ViewHolder {
        private final ItemReminderBinding binding;
        private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.getDefault());

        ReminderViewHolder(ItemReminderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            UiHelper.applyPressEffect(binding.btnEditReminder);
            UiHelper.applyPressEffect(binding.btnDeleteReminder);
        }

        void bind(Reminder reminder, OnReminderActionListener listener) {
            binding.tvReminderTitle.setText(reminder.getTitle() != null ? reminder.getTitle() : "");
            binding.tvReminderTime.setText(dateFormat.format(new Date(reminder.getEventTimeMillis())));
            binding.btnEditReminder.setOnClickListener(v -> listener.onEdit(reminder));
            binding.btnDeleteReminder.setOnClickListener(v -> listener.onDelete(reminder));
        }
    }
}
