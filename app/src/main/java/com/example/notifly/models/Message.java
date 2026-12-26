package com.example.notifly.models;

import com.google.firebase.firestore.Exclude;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class Message {
    public static final String TYPE_TEXT = "text";
    public static final String TYPE_IMAGE = "image";
    public static final String TYPE_VIDEO = "video";
    public static final String TYPE_VOICE = "voice";
    public static final String TYPE_VIDEO_NOTE = "video_note";

    private String messageId;
    private String senderId;
    private String receiverId;
    private String text;
    @ServerTimestamp
    private Date timestamp;
    private boolean isEdited;

    // Необязательные поля медиа (обратная совместимость со старыми сообщениями)
    private String type;
    private String mediaUrl;
    private String storagePath;
    private String thumbnailUrl;
    private String thumbnailStoragePath;
    private String fileName;
    private String mimeType;
    private long durationMs;
    private long fileSize;

    // Поля ответов, реакций, прочтения и удаления
    private String replyToId;
    private String replyToText;
    private String replyToSenderName;
    private String replyToType;
    private Map<String, String> reactions;
    private Date readAt;
    private boolean isDeleted;

    // Локальные поля для отображения прогресса/повтора загрузки (не сохраняются в Firestore)
    @Exclude
    private int uploadProgress = -1;
    @Exclude
    private boolean uploadFailed;
    @Exclude
    private String localUri;
    @Exclude
    private String localThumbPath;
    @Exclude
    private boolean isPendingLocal;

    public Message() { }

    public Message(String messageId, String senderId, String receiverId, String text, Date timestamp) {
        this.messageId = messageId;
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.text = text;
        this.timestamp = timestamp;
        this.isEdited = false;
        this.type = TYPE_TEXT;
    }

    @Exclude
    public String getEffectiveType() {
        if (type == null || type.trim().isEmpty()) {
            return TYPE_TEXT;
        }
        return type;
    }

    public String getMessageId() { return messageId; }
    public String getSenderId() { return senderId; }
    public String getReceiverId() { return receiverId; }
    public String getText() { return text; }
    public Date getTimestamp() { return timestamp; }
    public boolean getIsEdited() { return isEdited; }

    public String getType() { return type; }
    public String getMediaUrl() { return mediaUrl; }
    public String getStoragePath() { return storagePath; }
    public String getThumbnailUrl() { return thumbnailUrl; }
    public String getThumbnailStoragePath() { return thumbnailStoragePath; }
    public String getFileName() { return fileName; }
    public String getMimeType() { return mimeType; }
    public long getDurationMs() { return durationMs; }
    public long getFileSize() { return fileSize; }

    public String getReplyToId() { return replyToId; }
    public String getReplyToText() { return replyToText; }
    public String getReplyToSenderName() { return replyToSenderName; }
    public String getReplyToType() { return replyToType; }
    public Map<String, String> getReactions() { return reactions; }
    public Date getReadAt() { return readAt; }
    public boolean getIsDeleted() { return isDeleted; }

    public void setMessageId(String messageId) { this.messageId = messageId; }
    public void setSenderId(String senderId) { this.senderId = senderId; }
    public void setReceiverId(String receiverId) { this.receiverId = receiverId; }
    public void setText(String text) { this.text = text; }
    public void setTimestamp(Date timestamp) { this.timestamp = timestamp; }
    public void setIsEdited(boolean isEdited) { this.isEdited = isEdited; }

    public void setType(String type) { this.type = type; }
    public void setMediaUrl(String mediaUrl) { this.mediaUrl = mediaUrl; }
    public void setStoragePath(String storagePath) { this.storagePath = storagePath; }
    public void setThumbnailUrl(String thumbnailUrl) { this.thumbnailUrl = thumbnailUrl; }
    public void setThumbnailStoragePath(String thumbnailStoragePath) { this.thumbnailStoragePath = thumbnailStoragePath; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }

    public void setReplyToId(String replyToId) { this.replyToId = replyToId; }
    public void setReplyToText(String replyToText) { this.replyToText = replyToText; }
    public void setReplyToSenderName(String replyToSenderName) { this.replyToSenderName = replyToSenderName; }
    public void setReplyToType(String replyToType) { this.replyToType = replyToType; }
    public void setReactions(Map<String, String> reactions) { this.reactions = reactions; }
    public void setReadAt(Date readAt) { this.readAt = readAt; }
    public void setIsDeleted(boolean isDeleted) { this.isDeleted = isDeleted; }

    @Exclude
    public int getUploadProgress() { return uploadProgress; }
    @Exclude
    public void setUploadProgress(int uploadProgress) { this.uploadProgress = uploadProgress; }

    @Exclude
    public boolean isUploadFailed() { return uploadFailed; }
    @Exclude
    public void setUploadFailed(boolean uploadFailed) { this.uploadFailed = uploadFailed; }

    @Exclude
    public String getLocalUri() { return localUri; }
    @Exclude
    public void setLocalUri(String localUri) { this.localUri = localUri; }

    @Exclude
    public String getLocalThumbPath() { return localThumbPath; }
    @Exclude
    public void setLocalThumbPath(String localThumbPath) { this.localThumbPath = localThumbPath; }

    @Exclude
    public boolean isPendingLocal() { return isPendingLocal; }
    @Exclude
    public void setPendingLocal(boolean pendingLocal) { isPendingLocal = pendingLocal; }

    @Exclude
    public Map<String, Object> toFirestoreMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("messageId", messageId);
        map.put("senderId", senderId);
        map.put("receiverId", receiverId);
        map.put("text", text != null ? text : "");
        map.put("isEdited", isEdited);
        map.put("isDeleted", isDeleted);
        map.put("type", getEffectiveType());
        if (mediaUrl != null) map.put("mediaUrl", mediaUrl);
        if (storagePath != null) map.put("storagePath", storagePath);
        if (thumbnailUrl != null) map.put("thumbnailUrl", thumbnailUrl);
        if (thumbnailStoragePath != null) map.put("thumbnailStoragePath", thumbnailStoragePath);
        if (fileName != null) map.put("fileName", fileName);
        if (mimeType != null) map.put("mimeType", mimeType);
        if (durationMs > 0) map.put("durationMs", durationMs);
        if (fileSize > 0) map.put("fileSize", fileSize);
        if (replyToId != null) map.put("replyToId", replyToId);
        if (replyToText != null) map.put("replyToText", replyToText);
        if (replyToSenderName != null) map.put("replyToSenderName", replyToSenderName);
        if (replyToType != null) map.put("replyToType", replyToType);
        if (reactions != null && !reactions.isEmpty()) map.put("reactions", reactions);
        if (readAt != null) map.put("readAt", readAt);
        return map;
    }
}
