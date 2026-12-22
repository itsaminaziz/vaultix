package com.example.data.storage;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import androidx.exifinterface.media.ExifInterface;
import java.io.File;
import java.io.FileOutputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Generates compact ~400 px WebP thumbnails in filesDir/thumbs/ for fast grid scrolling.
 */
public class ThumbnailGenerator {

    private static final Logger LOGGER = Logger.getLogger(ThumbnailGenerator.class.getName());
    private static final int TARGET_SIZE_PX = 400;
    private static final int THUMB_QUALITY = 80;

    public static final class VideoThumbnailResult {
        public final String thumbnailPath;
        public final long durationMs;

        public VideoThumbnailResult(String thumbnailPath, long durationMs) {
            this.thumbnailPath = thumbnailPath;
            this.durationMs = durationMs;
        }
    }

    private final VaultFileStore fileStore;

    public ThumbnailGenerator(VaultFileStore fileStore) {
        this.fileStore = fileStore;
    }

    public String generateImageThumbnail(File sourceFile, String id, String prefix) {
        File thumbFile = fileStore.createThumbnailFile(prefix, id, "webp");
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(sourceFile.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return "";
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, TARGET_SIZE_PX);
            decodeOpts.inPreferredConfig = Bitmap.Config.RGB_565;

            Bitmap decoded = BitmapFactory.decodeFile(sourceFile.getAbsolutePath(), decodeOpts);
            if (decoded == null) return "";

            Bitmap rotated = applyExifRotation(decoded, sourceFile.getAbsolutePath());
            Bitmap scaled = scaleDownIfNeeded(rotated, TARGET_SIZE_PX);
            boolean saved = saveThumbnail(scaled, thumbFile);

            if (scaled != rotated) scaled.recycle();
            if (rotated != decoded) rotated.recycle();
            decoded.recycle();
            return saved ? thumbFile.getAbsolutePath() : "";
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            thumbFile.delete();
            return "";
        }
    }

    public VideoThumbnailResult generateVideoThumbnail(File sourceFile, String id) {
        File thumbFile = fileStore.createThumbnailFile("vid", id, "webp");
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(sourceFile.getAbsolutePath());
            String durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationMs = 0L;
            if (durStr != null) {
                try {
                    durationMs = Math.max(0L, Long.parseLong(durStr));
                } catch (NumberFormatException e) {
                    LOGGER.log(Level.WARNING, "Invalid video duration metadata: " + durStr, e);
                }
            }

            Bitmap frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) {
                frame = retriever.getFrameAtTime(0L);
            }

            String savedPath = "";
            if (frame != null) {
                Bitmap scaled = scaleDownIfNeeded(frame, TARGET_SIZE_PX);
                if (saveThumbnail(scaled, thumbFile)) {
                    savedPath = thumbFile.getAbsolutePath();
                }
                if (scaled != frame) scaled.recycle();
                frame.recycle();
            }
            return new VideoThumbnailResult(savedPath, durationMs);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Video thumbnail generation failed for " + id, e);
            //noinspection ResultOfMethodCallIgnored
            thumbFile.delete();
            return new VideoThumbnailResult("", 0L);
        } finally {
            try {
                retriever.release();
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Failed to release MediaMetadataRetriever", e);
            }
        }
    }

    public static Bitmap applyExifRotation(Bitmap bitmap, String filePath) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try {
            ExifInterface exif = new ExifInterface(filePath);
            orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
            );
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "EXIF orientation lookup skipped for " + filePath, e);
        }

        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270f);
                break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.preScale(-1f, 1f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.preScale(1f, -1f);
                break;
            default:
                return bitmap;
        }
        try {
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (Exception ignored) {
            return bitmap;
        }
    }

    private Bitmap scaleDownIfNeeded(Bitmap bitmap, int maxDimension) {
        int longest = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (longest <= maxDimension) return bitmap;
        float ratio = (float) maxDimension / (float) longest;
        int width = Math.max(1, (int) (bitmap.getWidth() * ratio));
        int height = Math.max(1, (int) (bitmap.getHeight() * ratio));
        return Bitmap.createScaledBitmap(bitmap, width, height, true);
    }

    @SuppressWarnings("deprecation")
    private boolean saveThumbnail(Bitmap bitmap, File outputFile) {
        try (FileOutputStream out = new FileOutputStream(outputFile)) {
            Bitmap.CompressFormat format = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? Bitmap.CompressFormat.WEBP_LOSSY
                    : Bitmap.CompressFormat.WEBP;
            bitmap.compress(format, THUMB_QUALITY, out);
            out.flush();
            return outputFile.exists() && outputFile.length() > 0L;
        } catch (Exception e) {
            return false;
        }
    }

    public static int calculateInSampleSize(int width, int height, int reqSize) {
        int inSampleSize = 1;
        int minSide = Math.min(width, height);
        if (minSide > reqSize) {
            int halfMin = minSide / 2;
            while ((halfMin / inSampleSize) >= reqSize) {
                inSampleSize *= 2;
            }
        }
        return Math.max(1, inSampleSize);
    }
}
