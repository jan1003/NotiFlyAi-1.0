package com.example.notifly;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.core.content.ContextCompat;

import com.example.notifly.databinding.ActivityVideoNoteRecordBinding;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.util.UUID;

public class VideoNoteRecordActivity extends AppCompatActivity {

    public static final String EXTRA_FILE_PATH = "video_note_file_path";
    public static final String EXTRA_DURATION_MS = "video_note_duration_ms";
    private static final long MAX_DURATION_MS = 60_000L;

    private ActivityVideoNoteRecordBinding binding;
    private VideoCapture<Recorder> videoCapture;
    private Recording activeRecording;
    private File outputFile;
    private boolean isRecording = false;
    private boolean isCancelled = false;
    private long recordStartMs = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRecording) return;
            long elapsed = Math.min(MAX_DURATION_MS, System.currentTimeMillis() - recordStartMs);
            binding.progressVideoNote.setProgressCompat((int) (elapsed / 100L), true);
            binding.tvVideoNoteTimer.setText(getString(
                    R.string.video_note_timer_format,
                    MediaCompressor.formatDuration(elapsed)
            ));
            if (elapsed >= MAX_DURATION_MS) {
                stopRecording(false);
                return;
            }
            handler.postDelayed(this, 100);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityVideoNoteRecordBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, R.string.video_note_permissions, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.btnCloseVideoNote.setOnClickListener(v -> {
            if (isRecording) {
                stopRecording(true);
            } else {
                finish();
                UiHelper.applyCloseTransition(this);
            }
        });

        binding.btnRecordVideoNote.setOnClickListener(v -> {
            if (isRecording) {
                stopRecording(false);
            } else {
                startRecording();
            }
        });
        UiHelper.applyPressEffect(binding.btnRecordVideoNote);

        startCamera();
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewViewVideoNote.getSurfaceProvider());

                Recorder recorder = new Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(Quality.SD))
                        .build();
                videoCapture = VideoCapture.withOutput(recorder);

                CameraSelector cameraSelector = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                        ? CameraSelector.DEFAULT_FRONT_CAMERA
                        : CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, cameraSelector, preview, videoCapture);
            } catch (Exception e) {
                Toast.makeText(this, R.string.video_note_error, Toast.LENGTH_SHORT).show();
                finish();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @SuppressLint("MissingPermission")
    private void startRecording() {
        if (videoCapture == null) return;
        outputFile = new File(MediaCompressor.getMediaCacheDir(this), "vnote_" + UUID.randomUUID() + ".mp4");
        FileOutputOptions options = new FileOutputOptions.Builder(outputFile).build();
        isCancelled = false;

        activeRecording = videoCapture.getOutput()
                .prepareRecording(this, options)
                .withAudioEnabled()
                .start(ContextCompat.getMainExecutor(this), event -> {
                    if (event instanceof VideoRecordEvent.Start) {
                        isRecording = true;
                        recordStartMs = System.currentTimeMillis();
                        binding.btnRecordVideoNote.setImageResource(R.drawable.ic_stop);
                        binding.btnRecordVideoNote.setContentDescription(getString(R.string.video_note_stop));
                        handler.post(timerRunnable);
                    } else if (event instanceof VideoRecordEvent.Finalize) {
                        VideoRecordEvent.Finalize fin = (VideoRecordEvent.Finalize) event;
                        isRecording = false;
                        handler.removeCallbacks(timerRunnable);
                        long durationMs = Math.max(0L, System.currentTimeMillis() - recordStartMs);

                        if (isCancelled || fin.hasError() || outputFile == null || !outputFile.exists()) {
                            if (outputFile != null && outputFile.exists()) {
                                //noinspection ResultOfMethodCallIgnored
                                outputFile.delete();
                            }
                            if (!isCancelled && fin.hasError()) {
                                Toast.makeText(this, R.string.video_note_error, Toast.LENGTH_SHORT).show();
                            }
                            finish();
                            UiHelper.applyCloseTransition(this);
                            return;
                        }

                        if (durationMs < 700L) {
                            //noinspection ResultOfMethodCallIgnored
                            outputFile.delete();
                            Toast.makeText(this, R.string.video_note_too_short, Toast.LENGTH_SHORT).show();
                            binding.btnRecordVideoNote.setImageResource(R.drawable.ic_videocam);
                            binding.progressVideoNote.setProgress(0);
                            binding.tvVideoNoteTimer.setText(R.string.video_note_timer_default);
                            return;
                        }

                        Intent result = new Intent();
                        result.putExtra(EXTRA_FILE_PATH, outputFile.getAbsolutePath());
                        result.putExtra(EXTRA_DURATION_MS, Math.min(MAX_DURATION_MS, durationMs));
                        setResult(RESULT_OK, result);
                        finish();
                        UiHelper.applyCloseTransition(this);
                    }
                });
    }

    private void stopRecording(boolean cancel) {
        isCancelled = cancel;
        if (activeRecording != null) {
            activeRecording.stop();
            activeRecording = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(timerRunnable);
        if (activeRecording != null) {
            isCancelled = true;
            activeRecording.stop();
            activeRecording = null;
        }
    }
}
