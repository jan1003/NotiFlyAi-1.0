package com.example.notifly.adapters;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.notifly.MediaCompressor;
import com.example.notifly.R;
import com.example.notifly.UiHelper;
import com.example.notifly.VoiceAudioPlayer;
import com.example.notifly.databinding.ItemMessageBinding;
import com.example.notifly.models.Message;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class MessagesAdapter extends RecyclerView.Adapter<MessagesAdapter.MsgViewHolder> {

    public interface OnMessageActionListener {
        void onMessageLongClick(Message message);
        void onMediaClick(Message message);
        void onRetryUpload(Message message);
        void onVoicePlayClick(Message message);
        void onVoiceSeek(Message message, int positionMs);
    }

    private final List<Message> messageList;
    private final String currentUserId;
    private final OnMessageActionListener actionListener;
    private final VoiceAudioPlayer voicePlayer;
    private int lastAnimatedPosition = -1;

    public MessagesAdapter(List<Message> messageList, String currentUserId,
                           VoiceAudioPlayer voicePlayer, OnMessageActionListener actionListener) {
        this.messageList = messageList;
        this.currentUserId = currentUserId;
        this.voicePlayer = voicePlayer;
        this.actionListener = actionListener;
    }

    public void markAllExistingAsAnimated() {
        lastAnimatedPosition = messageList.size() - 1;
    }

    public void refreshVoiceMessage(String messageId) {
        if (messageId == null) return;
        for (int i = 0; i < messageList.size(); i++) {
            if (messageId.equals(messageList.get(i).getMessageId())) {
                notifyItemChanged(i);
                return;
            }
        }
    }

    @NonNull
    @Override
    public MsgViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemMessageBinding binding = ItemMessageBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new MsgViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull MsgViewHolder holder, int position) {
        Message msg = messageList.get(position);
        holder.bind(msg, currentUserId, voicePlayer, actionListener);

        int adapterPos = holder.getBindingAdapterPosition();
        if (adapterPos != RecyclerView.NO_POSITION && adapterPos > lastAnimatedPosition) {
            UiHelper.animateMessageIn(holder.itemView);
            lastAnimatedPosition = adapterPos;
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull MsgViewHolder holder) {
        super.onViewDetachedFromWindow(holder);
        holder.itemView.clearAnimation();
    }

    @Override
    public int getItemCount() {
        return messageList.size();
    }

    static class MsgViewHolder extends RecyclerView.ViewHolder {
        private final ItemMessageBinding binding;
        private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());

        MsgViewHolder(ItemMessageBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(Message msg, String currentUid, VoiceAudioPlayer voicePlayer, OnMessageActionListener listener) {
            Context context = binding.getRoot().getContext();
            boolean isSent = msg.getSenderId() != null && msg.getSenderId().equals(currentUid);
            String type = msg.getEffectiveType();
            String text = msg.getText() != null ? msg.getText() : "";

            // Текст / подпись
            if (!text.isEmpty()) {
                binding.tvMessageText.setText(text);
                binding.tvMessageText.setVisibility(View.VISIBLE);
            } else {
                binding.tvMessageText.setVisibility(View.GONE);
            }

            // Медиа (фото / видео)
            boolean isImage = Message.TYPE_IMAGE.equals(type);
            boolean isVideo = Message.TYPE_VIDEO.equals(type);
            if (isImage || isVideo) {
                binding.layoutMedia.setVisibility(View.VISIBLE);
                String previewSource;
                if (isVideo) {
                    if (msg.getLocalThumbPath() != null && !msg.getLocalThumbPath().isEmpty()) {
                        previewSource = msg.getLocalThumbPath();
                    } else if (msg.getThumbnailUrl() != null && !msg.getThumbnailUrl().isEmpty()) {
                        previewSource = msg.getThumbnailUrl();
                    } else if (msg.getLocalUri() != null && !msg.getLocalUri().isEmpty()) {
                        previewSource = msg.getLocalUri();
                    } else {
                        previewSource = msg.getMediaUrl();
                    }
                } else {
                    previewSource = (msg.getLocalUri() != null && !msg.getLocalUri().isEmpty())
                            ? msg.getLocalUri()
                            : msg.getMediaUrl();
                }

                Glide.with(context)
                        .load(previewSource)
                        .centerCrop()
                        .placeholder(UiHelper.themeColor(context, R.attr.colorSurfaceVariant))
                        .error(UiHelper.themeColor(context, R.attr.colorSurfaceVariant))
                        .into(binding.ivMessageMedia);

                if (msg.isUploadFailed()) {
                    binding.layoutUploadOverlay.setVisibility(View.GONE);
                    binding.layoutRetryOverlay.setVisibility(View.VISIBLE);
                    binding.ivVideoPlay.setVisibility(View.GONE);
                    binding.layoutRetryOverlay.setOnClickListener(v -> {
                        if (listener != null) listener.onRetryUpload(msg);
                    });
                } else if (msg.getUploadProgress() >= 0 && msg.getUploadProgress() < 100) {
                    binding.layoutRetryOverlay.setVisibility(View.GONE);
                    binding.layoutUploadOverlay.setVisibility(View.VISIBLE);
                    binding.progressUpload.setProgressCompat(msg.getUploadProgress(), true);
                    binding.tvUploadPercent.setText(
                            context.getString(R.string.media_uploading_percent, msg.getUploadProgress())
                    );
                    binding.ivVideoPlay.setVisibility(View.GONE);
                } else {
                    binding.layoutUploadOverlay.setVisibility(View.GONE);
                    binding.layoutRetryOverlay.setVisibility(View.GONE);
                    binding.ivVideoPlay.setVisibility(isVideo ? View.VISIBLE : View.GONE);
                    binding.layoutMedia.setOnClickListener(v -> {
                        if (listener != null && msg.getMediaUrl() != null && !msg.getMediaUrl().isEmpty()) {
                            listener.onMediaClick(msg);
                        }
                    });
                }

                if (isVideo && msg.getDurationMs() > 0) {
                    binding.tvMediaDuration.setText(MediaCompressor.formatDuration(msg.getDurationMs()));
                    binding.tvMediaDuration.setVisibility(View.VISIBLE);
                } else {
                    binding.tvMediaDuration.setVisibility(View.GONE);
                }
            } else {
                binding.layoutMedia.setVisibility(View.GONE);
                binding.layoutUploadOverlay.setVisibility(View.GONE);
                binding.layoutRetryOverlay.setVisibility(View.GONE);
                binding.ivVideoPlay.setVisibility(View.GONE);
                binding.tvMediaDuration.setVisibility(View.GONE);
                binding.layoutMedia.setOnClickListener(null);
                binding.layoutRetryOverlay.setOnClickListener(null);
            }

            // Голосовое сообщение
            boolean isVoice = Message.TYPE_VOICE.equals(type);
            if (isVoice) {
                binding.layoutVoice.setVisibility(View.VISIBLE);
                int accentFg = isSent
                        ? UiHelper.themeColor(context, R.attr.colorOnPrimary)
                        : UiHelper.themeColor(context, R.attr.colorPrimary);
                int accentBg = isSent
                        ? UiHelper.themeColor(context, R.attr.colorPrimaryContainer)
                        : UiHelper.themeColor(context, R.attr.colorPrimary);
                int metaColor = isSent
                        ? UiHelper.themeColor(context, R.attr.colorOnPrimaryContainer)
                        : UiHelper.themeColor(context, R.attr.colorOnSurfaceVariant);

                binding.btnVoicePlay.setBackgroundTintList(ColorStateList.valueOf(accentBg));
                binding.btnVoicePlay.setImageTintList(ColorStateList.valueOf(accentFg));
                binding.seekVoice.setProgressTintList(ColorStateList.valueOf(accentBg));
                binding.seekVoice.setThumbTintList(ColorStateList.valueOf(accentBg));
                binding.tvVoiceDuration.setTextColor(metaColor);
                binding.progressVoiceUpload.setIndicatorColor(accentBg);

                long totalMs = Math.max(1000L, msg.getDurationMs());
                binding.seekVoice.setMax((int) totalMs);

                if (msg.isUploadFailed()) {
                    binding.progressVoiceUpload.setVisibility(View.GONE);
                    binding.btnVoicePlay.setImageResource(R.drawable.ic_refresh);
                    binding.btnVoicePlay.setBackgroundTintList(ColorStateList.valueOf(UiHelper.themeColor(context, R.attr.colorError)));
                    binding.btnVoicePlay.setImageTintList(ColorStateList.valueOf(UiHelper.themeColor(context, R.attr.colorOnError)));
                    binding.tvVoiceDuration.setText(R.string.media_retry);
                    binding.btnVoicePlay.setOnClickListener(v -> {
                        if (listener != null) listener.onRetryUpload(msg);
                    });
                    binding.seekVoice.setEnabled(false);
                } else if (msg.getUploadProgress() >= 0 && msg.getUploadProgress() < 100) {
                    binding.progressVoiceUpload.setVisibility(View.VISIBLE);
                    binding.progressVoiceUpload.setProgressCompat(msg.getUploadProgress(), true);
                    binding.btnVoicePlay.setImageResource(R.drawable.ic_mic);
                    binding.tvVoiceDuration.setText(
                            context.getString(R.string.media_uploading_percent, msg.getUploadProgress())
                    );
                    binding.btnVoicePlay.setOnClickListener(null);
                    binding.seekVoice.setEnabled(false);
                } else {
                    binding.progressVoiceUpload.setVisibility(View.GONE);
                    boolean playing = voicePlayer != null && voicePlayer.isPlayingMessage(msg.getMessageId());
                    int pos = (voicePlayer != null && msg.getMessageId() != null
                            && msg.getMessageId().equals(voicePlayer.getCurrentMessageId()))
                            ? voicePlayer.getCurrentPositionMs(msg.getMessageId())
                            : 0;
                    binding.btnVoicePlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                    binding.seekVoice.setProgress(pos);
                    binding.seekVoice.setEnabled(true);
                    String durLabel = (playing || pos > 0)
                            ? MediaCompressor.formatDuration(pos) + " / " + MediaCompressor.formatDuration(msg.getDurationMs())
                            : MediaCompressor.formatDuration(msg.getDurationMs());
                    binding.tvVoiceDuration.setText(durLabel);
                    binding.btnVoicePlay.setOnClickListener(v -> {
                        if (listener != null) listener.onVoicePlayClick(msg);
                    });
                    binding.seekVoice.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                            if (fromUser && listener != null) {
                                listener.onVoiceSeek(msg, progress);
                            }
                        }

                        @Override
                        public void onStartTrackingTouch(SeekBar seekBar) { }

                        @Override
                        public void onStopTrackingTouch(SeekBar seekBar) { }
                    });
                }
            } else {
                binding.layoutVoice.setVisibility(View.GONE);
                binding.btnVoicePlay.setOnClickListener(null);
                binding.seekVoice.setOnSeekBarChangeListener(null);
            }

            // Видеокружок
            boolean isVideoNote = Message.TYPE_VIDEO_NOTE.equals(type);
            if (isVideoNote) {
                binding.layoutVideoNote.setVisibility(View.VISIBLE);
                String thumbSrc;
                if (msg.getLocalThumbPath() != null && !msg.getLocalThumbPath().isEmpty()) {
                    thumbSrc = msg.getLocalThumbPath();
                } else if (msg.getThumbnailUrl() != null && !msg.getThumbnailUrl().isEmpty()) {
                    thumbSrc = msg.getThumbnailUrl();
                } else if (msg.getLocalUri() != null && !msg.getLocalUri().isEmpty()) {
                    thumbSrc = msg.getLocalUri();
                } else {
                    thumbSrc = msg.getMediaUrl();
                }
                Glide.with(context)
                        .load(thumbSrc)
                        .circleCrop()
                        .placeholder(UiHelper.themeColor(context, R.attr.colorSurfaceVariant))
                        .error(UiHelper.themeColor(context, R.attr.colorSurfaceVariant))
                        .into(binding.ivVideoNoteThumb);

                binding.tvVideoNoteDuration.setText(MediaCompressor.formatDuration(msg.getDurationMs()));
                if (msg.isUploadFailed()) {
                    binding.progressVideoNoteUpload.setVisibility(View.GONE);
                    binding.ivVideoNotePlay.setVisibility(View.GONE);
                    binding.ivVideoNoteRetry.setVisibility(View.VISIBLE);
                    binding.layoutVideoNote.setOnClickListener(v -> {
                        if (listener != null) listener.onRetryUpload(msg);
                    });
                } else if (msg.getUploadProgress() >= 0 && msg.getUploadProgress() < 100) {
                    binding.ivVideoNoteRetry.setVisibility(View.GONE);
                    binding.ivVideoNotePlay.setVisibility(View.GONE);
                    binding.progressVideoNoteUpload.setVisibility(View.VISIBLE);
                    binding.progressVideoNoteUpload.setProgressCompat(msg.getUploadProgress(), true);
                    binding.layoutVideoNote.setOnClickListener(null);
                } else {
                    binding.progressVideoNoteUpload.setVisibility(View.GONE);
                    binding.ivVideoNoteRetry.setVisibility(View.GONE);
                    binding.ivVideoNotePlay.setVisibility(View.VISIBLE);
                    binding.layoutVideoNote.setOnClickListener(v -> {
                        if (listener != null && msg.getMediaUrl() != null && !msg.getMediaUrl().isEmpty()) {
                            listener.onMediaClick(msg);
                        }
                    });
                }
            } else {
                binding.layoutVideoNote.setVisibility(View.GONE);
                binding.layoutVideoNote.setOnClickListener(null);
            }

            // Время и отметка «изм.»
            binding.tvMessageEdited.setVisibility(msg.getIsEdited() ? View.VISIBLE : View.GONE);
            if (msg.getTimestamp() != null) {
                binding.tvMessageTime.setText(timeFormat.format(msg.getTimestamp()));
                binding.tvMessageTime.setVisibility(View.VISIBLE);
            } else {
                binding.tvMessageTime.setVisibility(View.GONE);
            }

            // Выравнивание и цвета пузыря
            if (isSent) {
                binding.messageContainer.setGravity(Gravity.END);
                binding.bubbleLayout.setBackgroundResource(R.drawable.message_bubble_sent);
                binding.tvMessageText.setTextColor(UiHelper.themeColor(context, R.attr.colorOnPrimary));
                int metaColor = UiHelper.themeColor(context, R.attr.colorPrimaryContainer);
                binding.tvMessageTime.setTextColor(metaColor);
                binding.tvMessageEdited.setTextColor(metaColor);
                binding.bubbleLayout.setOnLongClickListener(v -> {
                    if (listener != null && !msg.isPendingLocal()) {
                        listener.onMessageLongClick(msg);
                        return true;
                    }
                    return false;
                });
            } else {
                binding.messageContainer.setGravity(Gravity.START);
                binding.bubbleLayout.setBackgroundResource(R.drawable.message_bubble_received);
                binding.tvMessageText.setTextColor(UiHelper.themeColor(context, R.attr.colorOnSurface));
                int metaColor = UiHelper.themeColor(context, R.attr.colorOnSurfaceVariant);
                binding.tvMessageTime.setTextColor(metaColor);
                binding.tvMessageEdited.setTextColor(metaColor);
                binding.bubbleLayout.setOnLongClickListener(null);
                binding.bubbleLayout.setLongClickable(false);
            }
        }
    }
}
