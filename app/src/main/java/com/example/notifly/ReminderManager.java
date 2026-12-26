package com.example.notifly;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import com.example.notifly.models.Reminder;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ReminderManager {

    private static final String TAG = "ReminderManager";
    private static final String PREF_NAME = "ReminderPrefs";
    private static final String KEY_REMINDERS = "reminders";

    private final SharedPreferences prefs;
    private final Context context;

    public ReminderManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean addReminder(Reminder reminder) {
        if (reminder == null || reminder.getId() == null) return true;
        Set<String> existing = prefs.getStringSet(KEY_REMINDERS, new HashSet<>());
        Set<String> updated = new HashSet<>(existing);
        updated.removeIf(s -> {
            Reminder r = deserialize(s);
            return r != null && reminder.getId().equals(r.getId());
        });
        updated.add(serialize(reminder));
        prefs.edit().putStringSet(KEY_REMINDERS, updated).apply();
        return scheduleReminderNotifications(reminder);
    }

    public void deleteReminder(Reminder reminder) {
        if (reminder == null || reminder.getId() == null) return;
        Set<String> existing = prefs.getStringSet(KEY_REMINDERS, new HashSet<>());
        Set<String> updated = new HashSet<>();
        for (String s : existing) {
            Reminder r = deserialize(s);
            if (r == null || !reminder.getId().equals(r.getId())) {
                updated.add(s);
            }
        }
        prefs.edit().putStringSet(KEY_REMINDERS, updated).apply();
        cancelReminderNotifications(reminder);
    }

    public List<Reminder> getAllReminders() {
        Set<String> stored = prefs.getStringSet(KEY_REMINDERS, new HashSet<>());
        List<Reminder> list = new ArrayList<>();
        for (String s : stored) {
            Reminder r = deserialize(s);
            if (r != null) list.add(r);
        }
        list.sort(Comparator.comparingLong(Reminder::getEventTimeMillis));
        return list;
    }

    public boolean hasSimilarReminder(String title, long eventTimeMillis) {
        if (title == null) return false;
        long fiveMinutes = 5 * 60 * 1000L;
        for (Reminder r : getAllReminders()) {
            if (r.getTitle() != null
                    && r.getTitle().equalsIgnoreCase(title.trim())
                    && Math.abs(r.getEventTimeMillis() - eventTimeMillis) <= fiveMinutes) {
                return true;
            }
        }
        return false;
    }

    public boolean hasReminderId(String id) {
        if (id == null) return false;
        for (Reminder r : getAllReminders()) {
            if (id.equals(r.getId())) return true;
        }
        return false;
    }

    public boolean updateReminder(Reminder oldReminder, Reminder newReminder) {
        deleteReminder(oldReminder);
        return addReminder(newReminder);
    }

    private String serialize(Reminder reminder) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("id", reminder.getId());
            obj.put("userId", reminder.getUserId() != null ? reminder.getUserId() : "");
            obj.put("title", reminder.getTitle() != null ? reminder.getTitle() : "");
            obj.put("eventTimeMillis", reminder.getEventTimeMillis());
            return obj.toString();
        } catch (JSONException e) {
            return reminder.getId() + ";" + reminder.getUserId() + ";" + reminder.getTitle() + ";" + reminder.getEventTimeMillis();
        }
    }

    private Reminder deserialize(String data) {
        if (data == null || data.trim().isEmpty()) return null;
        if (data.trim().startsWith("{")) {
            try {
                JSONObject obj = new JSONObject(data);
                String id = obj.optString("id", "");
                if (id.isEmpty()) return null;
                return new Reminder(
                        id,
                        obj.optString("userId", ""),
                        obj.optString("title", ""),
                        obj.optLong("eventTimeMillis", 0L)
                );
            } catch (Exception e) {
                return null;
            }
        }
        // Обратная совместимость со старым форматом "id;userId;title;time"
        try {
            String[] parts = data.split(";", 4);
            if (parts.length < 4) return null;
            return new Reminder(parts[0], parts[1], parts[2], Long.parseLong(parts[3]));
        } catch (Exception e) {
            return null;
        }
    }

    private boolean scheduleReminderNotifications(Reminder reminder) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return false;

        boolean canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms();
        long now = System.currentTimeMillis();

        if (reminder.getRemindAt30min() > now) {
            scheduleSingleAlarm(alarmManager, reminder, "_30min", reminder.getRemindAt30min(), canExact);
        }
        if (reminder.getRemindAt10min() > now) {
            scheduleSingleAlarm(alarmManager, reminder, "_10min", reminder.getRemindAt10min(), canExact);
        }
        return canExact;
    }

    private void scheduleSingleAlarm(AlarmManager alarmManager, Reminder reminder, String suffix, long triggerAt, boolean canExact) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.putExtra("title", reminder.getTitle());
        intent.putExtra("id", reminder.getId());
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context,
                (reminder.getId() + suffix).hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Exact alarm permission denied, falling back to inexact alarm", e);
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
        }
    }

    private void cancelReminderNotifications(Reminder reminder) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        cancelSingleAlarm(alarmManager, reminder, "_30min");
        cancelSingleAlarm(alarmManager, reminder, "_10min");
    }

    private void cancelSingleAlarm(AlarmManager alarmManager, Reminder reminder, String suffix) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context,
                (reminder.getId() + suffix).hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        alarmManager.cancel(pendingIntent);
    }
}
