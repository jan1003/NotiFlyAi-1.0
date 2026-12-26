package com.example.notifly.models;

public class Reminder {
    private String id;
    private String userId;
    private String title;
    private long eventTimeMillis;
    private long remindAt30min;
    private long remindAt10min;

    public Reminder() { }

    public Reminder(String id, String userId, String title, long eventTimeMillis) {
        this.id = id;
        this.userId = userId;
        this.title = title;
        this.eventTimeMillis = eventTimeMillis;
        this.remindAt30min = eventTimeMillis - 30 * 60 * 1000;
        this.remindAt10min = eventTimeMillis - 10 * 60 * 1000;
    }

    public String getId() { return id; }
    public String getUserId() { return userId; }
    public String getTitle() { return title; }
    public long getEventTimeMillis() { return eventTimeMillis; }
    public long getRemindAt30min() { return remindAt30min; }
    public long getRemindAt10min() { return remindAt10min; }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setEventTimeMillis(long eventTimeMillis) {
        this.eventTimeMillis = eventTimeMillis;
        this.remindAt30min = eventTimeMillis - 30 * 60 * 1000;
        this.remindAt10min = eventTimeMillis - 10 * 60 * 1000;
    }
}