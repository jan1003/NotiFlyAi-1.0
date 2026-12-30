package com.example.notifly.models;

import com.google.firebase.firestore.ServerTimestamp;
import java.util.Date;

public class User {
    private String userId;
    private String name;
    private String email;
    private String avatarUrl;
    private int priority;
    
    // Поля для отслеживания активности
    private Long lastSeen; // timestamp в миллисекундах
    private Boolean isOnline;

    public User() {}

    public User(String userId, String name, String email) {
        this.userId = userId;
        this.name = name;
        this.email = email;
    }

    public User(String userId, String name, String email, String avatarUrl) {
        this.userId = userId;
        this.name = name;
        this.email = email;
        this.avatarUrl = avatarUrl;
    }

    // Геттеры
    public String getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public int getPriority() {
        return priority;
    }
    
    public Long getLastSeen() {
        return lastSeen;
    }
    
    public Boolean getIsOnline() {
        return isOnline;
    }

    // Сеттеры
    public void setUserId(String userId) {
        this.userId = userId;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }
    
    public void setLastSeen(Long lastSeen) {
        this.lastSeen = lastSeen;
    }
    
    public void setIsOnline(Boolean isOnline) {
        this.isOnline = isOnline;
    }
}
