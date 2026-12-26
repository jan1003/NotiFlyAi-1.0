package com.example.notifly;

import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;

public class VoiceAudioPlayer {

    public interface Listener {
        void onStateChanged(String messageId, boolean isPlaying, int currentMs, int durationMs);
        void onError(String messageId);
    }

    private MediaPlayer mediaPlayer;
    private String currentMessageId;
    private boolean isPlaying;
    private int currentDurationMs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Listener listener;

    private final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            if (mediaPlayer != null && isPlaying) {
                try {
                    int pos = mediaPlayer.getCurrentPosition();
                    if (listener != null) {
                        listener.onStateChanged(currentMessageId, true, pos, currentDurationMs);
                    }
                    handler.postDelayed(this, 100);
                } catch (IllegalStateException ignored) { }
            }
        }
    };

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public String getCurrentMessageId() {
        return currentMessageId;
    }

    public boolean isPlayingMessage(String messageId) {
        return isPlaying && messageId != null && messageId.equals(currentMessageId);
    }

    public int getCurrentPositionMs(String messageId) {
        if (mediaPlayer != null && messageId != null && messageId.equals(currentMessageId)) {
            try {
                return mediaPlayer.getCurrentPosition();
            } catch (IllegalStateException ignored) { }
        }
        return 0;
    }

    public void togglePlay(String messageId, String audioUrl) {
        if (messageId == null || audioUrl == null || audioUrl.isEmpty()) return;

        if (messageId.equals(currentMessageId) && mediaPlayer != null) {
            try {
                if (isPlaying) {
                    mediaPlayer.pause();
                    isPlaying = false;
                    handler.removeCallbacks(progressRunnable);
                    if (listener != null) {
                        listener.onStateChanged(messageId, false, mediaPlayer.getCurrentPosition(), currentDurationMs);
                    }
                } else {
                    mediaPlayer.start();
                    isPlaying = true;
                    handler.post(progressRunnable);
                    if (listener != null) {
                        listener.onStateChanged(messageId, true, mediaPlayer.getCurrentPosition(), currentDurationMs);
                    }
                }
            } catch (IllegalStateException e) {
                release();
                if (listener != null) listener.onError(messageId);
            }
            return;
        }

        release();
        currentMessageId = messageId;
        mediaPlayer = new MediaPlayer();
        mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build());

        try {
            mediaPlayer.setDataSource(audioUrl);
            mediaPlayer.setOnPreparedListener(mp -> {
                currentDurationMs = Math.max(0, mp.getDuration());
                mp.start();
                isPlaying = true;
                handler.post(progressRunnable);
                if (listener != null) {
                    listener.onStateChanged(currentMessageId, true, 0, currentDurationMs);
                }
            });
            mediaPlayer.setOnCompletionListener(mp -> {
                isPlaying = false;
                handler.removeCallbacks(progressRunnable);
                String finishedId = currentMessageId;
                try {
                    mp.seekTo(0);
                } catch (IllegalStateException ignored) { }
                if (listener != null) {
                    listener.onStateChanged(finishedId, false, 0, currentDurationMs);
                }
            });
            mediaPlayer.setOnErrorListener((mp, what, extra) -> {
                String errId = currentMessageId;
                release();
                if (listener != null) listener.onError(errId);
                return true;
            });
            mediaPlayer.prepareAsync();
        } catch (IOException | IllegalStateException e) {
            release();
            if (listener != null) listener.onError(messageId);
        }
    }

    public void seekTo(String messageId, int positionMs) {
        if (mediaPlayer != null && messageId != null && messageId.equals(currentMessageId)) {
            try {
                mediaPlayer.seekTo(positionMs);
            } catch (IllegalStateException ignored) { }
        }
    }

    public void release() {
        handler.removeCallbacks(progressRunnable);
        String oldId = currentMessageId;
        boolean wasPlaying = isPlaying;
        isPlaying = false;
        currentMessageId = null;
        if (mediaPlayer != null) {
            try {
                mediaPlayer.release();
            } catch (Exception ignored) { }
            mediaPlayer = null;
        }
        if (wasPlaying && oldId != null && listener != null) {
            listener.onStateChanged(oldId, false, 0, currentDurationMs);
        }
    }
}
