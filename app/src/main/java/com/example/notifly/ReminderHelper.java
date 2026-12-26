package com.example.notifly;

import android.util.Log;

import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class ReminderHelper {

    public static void saveReminder(String userId, String title, long eventTimeMillis) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();

        Map<String, Object> reminder = new HashMap<>();
        reminder.put("userId", userId);
        reminder.put("title", title);
        reminder.put("eventTime", eventTimeMillis);
        reminder.put("createdAt", System.currentTimeMillis());

        db.collection("reminders")
                .add(reminder)
                .addOnSuccessListener(documentReference -> Log.d("ReminderHelper", "Напоминание сохранено"))
                .addOnFailureListener(e -> Log.e("ReminderHelper", "Ошибка при сохранении", e));
    }
}