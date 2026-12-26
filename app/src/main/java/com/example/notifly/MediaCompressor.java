package com.example.notifly;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.UUID;

public final class MediaCompressor {

    public static final int MAX_IMAGE_DIM = 1600;
    public static final int JPEG_QUALITY = 80;
    public static final int MAX_THUMB_DIM = 480;
    public static final long MAX_VIDEO_BYTES = 25L * 1024L * 1024L;
    public static final int MAX_VIDEO_MB = 25;

    private MediaCompressor() { }

    public static File getMediaCacheDir(Context context) {
        File dir = new File(context.getCacheDir(), "media_cache");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File getCameraCapturesDir(Context context) {
        File dir = new File(context.getCacheDir(), "camera_captures");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File compressImageToFile(Context context, Uri sourceUri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            if (is == null) throw new IOException("Cannot open image stream");
            BitmapFactory.decodeStream(is, null, bounds);
        }

        int sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIM, MAX_IMAGE_DIM);

        BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
        decodeOpts.inSampleSize = sampleSize;
        Bitmap decoded;
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            if (is == null) throw new IOException("Cannot open image stream");
            decoded = BitmapFactory.decodeStream(is, null, decodeOpts);
        }
        if (decoded == null) throw new IOException("Failed to decode image");

        Bitmap rotated = rotateAccordingToExif(context, sourceUri, decoded);
        Bitmap scaled = scaleDownIfNeeded(rotated, MAX_IMAGE_DIM);

        File outFile = new File(getMediaCacheDir(context), "img_" + UUID.randomUUID() + ".jpg");
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos);
            fos.flush();
        } finally {
            if (scaled != decoded && scaled != rotated) scaled.recycle();
            if (rotated != decoded) rotated.recycle();
            decoded.recycle();
        }
        return outFile;
    }

    public static File copyUriToTempFile(Context context, Uri sourceUri, String extension) throws IOException {
        File outFile = new File(getMediaCacheDir(context), "media_" + UUID.randomUUID() + "." + extension);
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri);
             OutputStream os = new FileOutputStream(outFile)) {
            if (is == null) throw new IOException("Cannot open stream");
            byte[] buf = new byte[8192];
            long total = 0;
            int read;
            while ((read = is.read(buf)) != -1) {
                total += read;
                if (total > MAX_VIDEO_BYTES) {
                    //noinspection ResultOfMethodCallIgnored
                    outFile.delete();
                    throw new IOException("FILE_TOO_LARGE");
                }
                os.write(buf, 0, read);
            }
            os.flush();
        }
        return outFile;
    }

    public static File generateVideoThumbnail(Context context, Uri videoUri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, videoUri);
            Bitmap frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) return null;
            Bitmap thumb = scaleDownIfNeeded(frame, MAX_THUMB_DIM);
            File outFile = new File(getMediaCacheDir(context), "thumb_" + UUID.randomUUID() + ".jpg");
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                thumb.compress(Bitmap.CompressFormat.JPEG, 75, fos);
                fos.flush();
            }
            if (thumb != frame) thumb.recycle();
            frame.recycle();
            return outFile;
        } catch (Exception e) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) { }
        }
    }

    public static long getMediaDurationMs(Context context, Uri mediaUri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, mediaUri);
            String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return durStr != null ? Long.parseLong(durStr) : 0L;
        } catch (Exception e) {
            return 0L;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) { }
        }
    }

    public static long getFileSize(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx);
                }
            }
        } catch (Exception ignored) { }
        return -1L;
    }

    public static String getMimeType(Context context, Uri uri) {
        try {
            String type = context.getContentResolver().getType(uri);
            if (type != null) return type;
        } catch (Exception ignored) { }
        return "";
    }

    public static String formatDuration(long durationMs) {
        if (durationMs <= 0) return "0:00";
        long totalSec = Math.round(durationMs / 1000.0);
        long minutes = totalSec / 60;
        long seconds = totalSec % 60;
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    public static String formatFileSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " Б";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.getDefault(), "%.0f КБ", kb);
        return String.format(Locale.getDefault(), "%.1f МБ", kb / 1024.0);
    }

    private static Bitmap rotateAccordingToExif(Context context, Uri uri, Bitmap bitmap) {
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return bitmap;
            ExifInterface exif = new ExifInterface(is);
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
            );
            Matrix matrix = new Matrix();
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    matrix.postRotate(90);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    matrix.postRotate(180);
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    matrix.postRotate(270);
                    break;
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    matrix.postScale(-1, 1);
                    break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    matrix.postScale(1, -1);
                    break;
                default:
                    return bitmap;
            }
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (Exception e) {
            return bitmap;
        }
    }

    private static Bitmap scaleDownIfNeeded(Bitmap bitmap, int maxDim) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w <= maxDim && h <= maxDim) return bitmap;
        float ratio = Math.min((float) maxDim / w, (float) maxDim / h);
        int newW = Math.max(1, Math.round(w * ratio));
        int newH = Math.max(1, Math.round(h * ratio));
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true);
    }

    private static int calculateInSampleSize(int width, int height, int reqWidth, int reqHeight) {
        int inSampleSize = 1;
        if (height > reqHeight || width > reqWidth) {
            int halfHeight = height / 2;
            int halfWidth = width / 2;
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }
        return inSampleSize;
    }
}
