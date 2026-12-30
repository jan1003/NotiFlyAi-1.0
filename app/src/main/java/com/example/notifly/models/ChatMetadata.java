package com.example.notifly.models;

/**
 * Метаданные чата для отображения в списке чатов
 */
public class ChatMetadata {
    private String chatId;
    private String lastMessage;
    private Long lastMessageTime;
    private String lastSenderId;
    private String lastMessageType;
    private int unreadCount;
    private boolean hasUnread;

    public ChatMetadata() {}

    public ChatMetadata(String chatId, String lastMessage, Long lastMessageTime, String lastSenderId, String lastMessageType) {
        this.chatId = chatId;
        this.lastMessage = lastMessage;
        this.lastMessageTime = lastMessageTime;
        this.lastSenderId = lastSenderId;
        this.lastMessageType = lastMessageType;
        this.unreadCount = 0;
        this.hasUnread = false;
    }

    public String getChatId() {
        return chatId;
    }

    public void setChatId(String chatId) {
        this.chatId = chatId;
    }

    public String getLastMessage() {
        return lastMessage;
    }

    public void setLastMessage(String lastMessage) {
        this.lastMessage = lastMessage;
    }

    public Long getLastMessageTime() {
        return lastMessageTime;
    }

    public void setLastMessageTime(Long lastMessageTime) {
        this.lastMessageTime = lastMessageTime;
    }

    public String getLastSenderId() {
        return lastSenderId;
    }

    public void setLastSenderId(String lastSenderId) {
        this.lastSenderId = lastSenderId;
    }

    public String getLastMessageType() {
        return lastMessageType;
    }

    public void setLastMessageType(String lastMessageType) {
        this.lastMessageType = lastMessageType;
    }

    public int getUnreadCount() {
        return unreadCount;
    }

    public void setUnreadCount(int unreadCount) {
        this.unreadCount = unreadCount;
        this.hasUnread = unreadCount > 0;
    }

    public boolean isHasUnread() {
        return hasUnread;
    }

    public void setHasUnread(boolean hasUnread) {
        this.hasUnread = hasUnread;
    }
}