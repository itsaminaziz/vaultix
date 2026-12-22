package com.example.data.media;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import com.example.domain.model.VaultMediaItem;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Restores a locked vault photo or video back to MediaStore (Pictures/Vaultix or Movies/Vaultix)
 * using IS_PENDING on API 29+ and verifying complete write before vault removal.
 */
public class MediaRestorer {

    private static final Logger LOGGER = Logger.getLogger(MediaRestorer.class.getName());
    private final ContentResolver contentResolver;

    public MediaRestorer(ContentResolver contentResolver) {
        this.contentResolver = contentResolver;
    }

    public boolean restoreToGalleryBlocking(VaultMediaItem item) {
        File sourceFile = new File(item.filePath);
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            return false;
        }

        boolean isVideo = item.isVideo();
        Uri collection;
        if (isVideo) {
            collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        } else {
            collection = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        }

        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, item.originalName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            String baseDir = isVideo ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/Vaultix");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }

        Uri destUri = contentResolver.insert(collection, values);
        if (destUri == null) {
            return false;
        }

        try {
            long copied = 0L;
            try (OutputStream outStream = contentResolver.openOutputStream(destUri);
                 FileInputStream inStream = new FileInputStream(sourceFile)) {
                if (outStream == null) {
                    contentResolver.delete(destUri, null, null);
                    return false;
                }
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = inStream.read(buffer)) > 0) {
                    outStream.write(buffer, 0, read);
                    copied += read;
                }
                outStream.flush();
            }

            if (copied != sourceFile.length()) {
                contentResolver.delete(destUri, null, null);
                return false;
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues publishValues = new ContentValues();
                publishValues.put(MediaStore.MediaColumns.IS_PENDING, 0);
                contentResolver.update(destUri, publishValues, null, null);
            }
            return true;
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to restore vault item to gallery: " + item.originalName, e);
            try {
                contentResolver.delete(destUri, null, null);
            } catch (Exception cleanupEx) {
                LOGGER.log(Level.WARNING, "Failed to clean up pending MediaStore entry", cleanupEx);
            }
            return false;
        }
    }
}
