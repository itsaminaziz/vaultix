package com.example.data.storage;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;
import com.example.domain.model.DeviceMediaItem;
import java.io.File;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Pure-Java asynchronous thumbnail and full-resolution image loader backed by an LruCache
 * sized to ~18% of heap memory. Ensures smooth 60fps scrolling in both Vault and Media Picker.
 */
public class ThumbnailLoader {

    private static final Logger LOGGER = Logger.getLogger(ThumbnailLoader.class.getName());
    private final ContentResolver contentResolver;
    private final LruCache<String, Bitmap> memoryCache;
    private final ExecutorService decodeExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public ThumbnailLoader(Context context) {
        this.contentResolver = context.getApplicationContext().getContentResolver();
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024L);
        int cacheSizeKb = Math.max(8 * 1024, maxKb / 6);
        this.memoryCache = new LruCache<String, Bitmap>(cacheSizeKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
        this.decodeExecutor = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "vaultix-img-loader");
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    public interface BitmapCallback {
        void onBitmapLoaded(Bitmap bitmap);
    }

    public Bitmap getCachedFileThumbnail(String preferredThumbPath, String fallbackFilePath) {
        final boolean usingFallback = !(preferredThumbPath != null
                && !preferredThumbPath.isEmpty()
                && new File(preferredThumbPath).exists());
        String path = usingFallback ? fallbackFilePath : preferredThumbPath;
        if (path == null || path.isEmpty()) return null;
        Bitmap cached = memoryCache.get("thumb:" + path);
        return (cached != null && !cached.isRecycled()) ? cached : null;
    }

    public void loadFileThumbnailBitmap(
            String preferredThumbPath,
            String fallbackFilePath,
            BitmapCallback callback
    ) {
        final boolean usingFallback = !(preferredThumbPath != null
                && !preferredThumbPath.isEmpty()
                && new File(preferredThumbPath).exists());
        String path = usingFallback ? fallbackFilePath : preferredThumbPath;
        if (path == null || path.isEmpty()) {
            callback.onBitmapLoaded(null);
            return;
        }

        final String cacheKey = "thumb:" + path;
        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            callback.onBitmapLoaded(cached);
            return;
        }

        decodeExecutor.execute(() -> {
            Bitmap decoded = decodeSampledFile(path, 400);
            if (decoded != null && usingFallback) {
                decoded = ThumbnailGenerator.applyExifRotation(decoded, path);
            }
            if (decoded != null) {
                memoryCache.put(cacheKey, decoded);
            }
            Bitmap finalBitmap = decoded;
            mainHandler.post(() -> callback.onBitmapLoaded(finalBitmap));
        });
    }

    public void loadFileThumbnail(ImageView imageView, String preferredThumbPath, String fallbackFilePath) {
        final boolean usingFallback = !(preferredThumbPath != null
                && !preferredThumbPath.isEmpty()
                && new File(preferredThumbPath).exists());
        String path = usingFallback ? fallbackFilePath : preferredThumbPath;
        if (path == null || path.isEmpty()) {
            imageView.setTag(null);
            imageView.setImageBitmap(null);
            return;
        }

        final String cacheKey = "thumb:" + path;
        imageView.setTag(cacheKey);

        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setImageBitmap(null);
        decodeExecutor.execute(() -> {
            Bitmap decoded = decodeSampledFile(path, 400);
            if (decoded != null && usingFallback) {
                decoded = ThumbnailGenerator.applyExifRotation(decoded, path);
            }
            if (decoded != null) {
                memoryCache.put(cacheKey, decoded);
            }
            Bitmap finalBitmap = decoded;
            mainHandler.post(() -> {
                if (cacheKey.equals(imageView.getTag())) {
                    imageView.setImageBitmap(finalBitmap);
                }
            });
        });
    }

    public void loadFullResolutionImage(ImageView imageView, String filePath) {
        if (filePath == null || filePath.isEmpty()) {
            imageView.setTag(null);
            imageView.setImageBitmap(null);
            return;
        }

        final String cacheKey = "full:" + filePath;
        imageView.setTag(cacheKey);

        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        decodeExecutor.execute(() -> {
            Bitmap decoded = decodeSampledFile(filePath, 2048);
            if (decoded != null) {
                decoded = ThumbnailGenerator.applyExifRotation(decoded, filePath);
                memoryCache.put(cacheKey, decoded);
            }
            Bitmap finalBitmap = decoded;
            mainHandler.post(() -> {
                if (cacheKey.equals(imageView.getTag())) {
                    imageView.setImageBitmap(finalBitmap);
                }
            });
        });
    }

    public void loadDeviceMediaThumbnail(ImageView imageView, DeviceMediaItem item) {
        final String cacheKey = "device:" + item.contentUri.toString();
        imageView.setTag(cacheKey);

        Bitmap cached = memoryCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setImageBitmap(null);
        decodeExecutor.execute(() -> {
            Bitmap thumb = loadMediaStoreThumb(item);
            if (thumb != null) {
                memoryCache.put(cacheKey, thumb);
            }
            mainHandler.post(() -> {
                if (cacheKey.equals(imageView.getTag())) {
                    imageView.setImageBitmap(thumb);
                }
            });
        });
    }

    public void clearCache() {
        memoryCache.evictAll();
    }

    private Bitmap decodeSampledFile(String path, int targetSizePx) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = ThumbnailGenerator.calculateInSampleSize(
                    bounds.outWidth,
                    bounds.outHeight,
                    targetSizePx
            );
            return BitmapFactory.decodeFile(path, opts);
        } catch (Exception ignored) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private Bitmap loadMediaStoreThumb(DeviceMediaItem item) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return contentResolver.loadThumbnail(item.contentUri, new Size(360, 360), null);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "loadThumbnail fallback triggered for " + item.contentUri, e);
            }
        }

        try {
            if (item.isVideo()) {
                Bitmap mini = MediaStore.Video.Thumbnails.getThumbnail(
                        contentResolver,
                        item.mediaStoreId,
                        MediaStore.Video.Thumbnails.MINI_KIND,
                        null
                );
                if (mini != null) return mini;
                return extractVideoFrameFromUri(item.contentUri);
            } else {
                Bitmap mini = MediaStore.Images.Thumbnails.getThumbnail(
                        contentResolver,
                        item.mediaStoreId,
                        MediaStore.Images.Thumbnails.MINI_KIND,
                        null
                );
                if (mini != null) return mini;
                return decodeSampledUri(item.contentUri, 360);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap decodeSampledUri(Uri uri, int reqSize) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = contentResolver.openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = ThumbnailGenerator.calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqSize);
            try (InputStream is = contentResolver.openInputStream(uri)) {
                if (is == null) return null;
                return BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap extractVideoFrameFromUri(Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(contentResolver.openFileDescriptor(uri, "r").getFileDescriptor());
            return retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Exception ignored) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Failed to release video thumbnail retriever", e);
            }
        }
    }
}
