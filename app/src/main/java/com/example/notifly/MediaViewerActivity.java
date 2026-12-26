package com.example.notifly;

import android.annotation.SuppressLint;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.MediaController;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import com.example.notifly.databinding.ActivityMediaViewerBinding;
import com.example.notifly.models.Message;

public class MediaViewerActivity extends AppCompatActivity {

    private ActivityMediaViewerBinding binding;
    private String mediaUrl;
    private String mediaType;
    private String caption;

    private final Matrix imageMatrix = new Matrix();
    private float scaleFactor = 1f;
    private float minScale = 1f;
    private float maxScale = 4f;
    private float lastTouchX, lastTouchY;
    private boolean isDragging = false;
    private int imageW, imageH;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMediaViewerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        mediaUrl = getIntent().getStringExtra("mediaUrl");
        mediaType = getIntent().getStringExtra("mediaType");
        caption = getIntent().getStringExtra("caption");

        binding.tvViewerCaption.setText(caption != null ? caption : "");
        binding.btnViewerClose.setOnClickListener(v -> {
            finish();
            UiHelper.applyCloseTransition(this);
        });
        binding.btnViewerRetry.setOnClickListener(v -> loadMedia());

        if (mediaUrl == null || mediaUrl.trim().isEmpty()) {
            showError();
            return;
        }
        loadMedia();
    }

    private void loadMedia() {
        binding.progressViewer.setVisibility(View.VISIBLE);
        binding.layoutViewerError.setVisibility(View.GONE);

        if (Message.TYPE_VIDEO.equals(mediaType) || Message.TYPE_VIDEO_NOTE.equals(mediaType)) {
            loadVideo();
        } else {
            loadImage();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void loadImage() {
        binding.ivFullscreen.setVisibility(View.VISIBLE);
        binding.videoFullscreen.setVisibility(View.GONE);

        Glide.with(this)
                .load(mediaUrl)
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(@Nullable GlideException e, Object model,
                                                @NonNull Target<Drawable> target, boolean isFirstResource) {
                        binding.progressViewer.setVisibility(View.GONE);
                        showError();
                        return true;
                    }

                    @Override
                    public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model,
                                                   Target<Drawable> target, @NonNull DataSource dataSource,
                                                   boolean isFirstResource) {
                        binding.progressViewer.setVisibility(View.GONE);
                        imageW = resource.getIntrinsicWidth();
                        imageH = resource.getIntrinsicHeight();
                        binding.ivFullscreen.post(() -> fitImageToCenter());
                        return false;
                    }
                })
                .into(binding.ivFullscreen);

        ScaleGestureDetector scaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(@NonNull ScaleGestureDetector detector) {
                        float prevScale = scaleFactor;
                        scaleFactor = Math.max(minScale, Math.min(maxScale, scaleFactor * detector.getScaleFactor()));
                        float factor = scaleFactor / prevScale;
                        imageMatrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                        binding.ivFullscreen.setImageMatrix(imageMatrix);
                        return true;
                    }
                });

        GestureDetector gestureDetector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDoubleTap(@NonNull MotionEvent e) {
                        if (scaleFactor > minScale * 1.2f) {
                            fitImageToCenter();
                        } else {
                            float target = minScale * 2.5f;
                            float factor = target / scaleFactor;
                            scaleFactor = target;
                            imageMatrix.postScale(factor, factor, e.getX(), e.getY());
                            binding.ivFullscreen.setImageMatrix(imageMatrix);
                        }
                        return true;
                    }
                });

        binding.ivFullscreen.setOnTouchListener((v, event) -> {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                isDragging = true;
            } else if (action == MotionEvent.ACTION_MOVE && isDragging && !scaleDetector.isInProgress()) {
                if (scaleFactor > minScale * 1.02f) {
                    float dx = event.getX() - lastTouchX;
                    float dy = event.getY() - lastTouchY;
                    imageMatrix.postTranslate(dx, dy);
                    binding.ivFullscreen.setImageMatrix(imageMatrix);
                }
                lastTouchX = event.getX();
                lastTouchY = event.getY();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                isDragging = false;
            }
            return true;
        });
    }

    private void fitImageToCenter() {
        int viewW = binding.ivFullscreen.getWidth();
        int viewH = binding.ivFullscreen.getHeight();
        if (viewW == 0 || viewH == 0 || imageW <= 0 || imageH <= 0) return;

        float scale = Math.min((float) viewW / imageW, (float) viewH / imageH);
        minScale = scale;
        maxScale = scale * 4f;
        scaleFactor = scale;

        float dx = (viewW - imageW * scale) / 2f;
        float dy = (viewH - imageH * scale) / 2f;
        imageMatrix.reset();
        imageMatrix.postScale(scale, scale);
        imageMatrix.postTranslate(dx, dy);
        binding.ivFullscreen.setImageMatrix(imageMatrix);
    }

    private void loadVideo() {
        binding.ivFullscreen.setVisibility(View.GONE);
        binding.videoFullscreen.setVisibility(View.VISIBLE);

        MediaController controller = new MediaController(this);
        controller.setAnchorView(binding.videoFullscreen);
        binding.videoFullscreen.setMediaController(controller);
        binding.videoFullscreen.setVideoURI(Uri.parse(mediaUrl));

        binding.videoFullscreen.setOnPreparedListener(mp -> {
            binding.progressViewer.setVisibility(View.GONE);
            binding.videoFullscreen.start();
        });
        binding.videoFullscreen.setOnErrorListener((mp, what, extra) -> {
            binding.progressViewer.setVisibility(View.GONE);
            showError();
            return true;
        });
    }

    private void showError() {
        binding.layoutViewerError.setVisibility(View.VISIBLE);
    }
}
