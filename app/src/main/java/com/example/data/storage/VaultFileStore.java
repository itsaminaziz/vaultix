package com.example.data.storage;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import com.example.domain.exception.VaultStorageException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Manages Vaultix's private internal storage directories under filesDir:
 * - filesDir/vault/
 * - filesDir/thumbs/
 * - filesDir/intruders/
 * Every directory contains a .nomedia marker file.
 */
public class VaultFileStore {

    private static final Logger LOGGER = Logger.getLogger(VaultFileStore.class.getName());

    private static final String DIR_VAULT = "vault";
    private static final String DIR_THUMBS = "thumbs";
    private static final String DIR_INTRUDERS = "intruders";
    private static final int BUFFER_SIZE_BYTES = 64 * 1024;

    public static final class VerifiedCopyResult {
        public final String id;
        public final File file;
        public final long copiedBytes;

        public VerifiedCopyResult(String id, File file, long copiedBytes) {
            this.id = id;
            this.file = file;
            this.copiedBytes = copiedBytes;
        }
    }

    private final Context appContext;

    public VaultFileStore(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public File getVaultDir() {
        return ensureDir(new File(appContext.getFilesDir(), DIR_VAULT));
    }

    public File getThumbsDir() {
        return ensureDir(new File(appContext.getFilesDir(), DIR_THUMBS));
    }

    public File getIntrudersDir() {
        return ensureDir(new File(appContext.getFilesDir(), DIR_INTRUDERS));
    }

    private File ensureDir(File dir) {
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File noMedia = new File(dir, ".nomedia");
        if (!noMedia.exists()) {
            try {
                //noinspection ResultOfMethodCallIgnored
                noMedia.createNewFile();
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Unable to create .nomedia marker in " + dir.getName(), e);
            }
        }
        return dir;
    }

    /**
     * Copies all bytes from {@code inStream} into {@code targetFile} using a 64 KB buffer
     * and verifies exact written byte count.
     *
     * <p><b>Precondition:</b> {@code inStream != null} and {@code targetFile != null}.</p>
     * <p><b>Postcondition:</b> Returned byte count is strictly positive and equals {@code targetFile.length()}.</p>
     *
     * @param inStream   open source stream to read
     * @param targetFile destination file in private storage
     * @return verified byte length written to disk
     * @throws VaultStorageException if the stream is null, empty, truncated, or fails to write
     */
    public static long copyStreamVerified(InputStream inStream, File targetFile)
            throws VaultStorageException {
        if (inStream == null || targetFile == null) {
            throw new VaultStorageException("Source stream and target file must not be null");
        }
        long totalCopied = 0L;
        try (FileOutputStream outStream = new FileOutputStream(targetFile)) {
            byte[] buffer = new byte[BUFFER_SIZE_BYTES];
            int read;
            while ((read = inStream.read(buffer)) > 0) {
                outStream.write(buffer, 0, read);
                totalCopied += read;
            }
            outStream.flush();
            try {
                outStream.getFD().sync();
            } catch (IOException syncEx) {
                LOGGER.log(Level.WARNING, "File descriptor sync skipped for " + targetFile.getName(), syncEx);
            }
        } catch (IOException ioEx) {
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
            throw new VaultStorageException("Failed to write vault file " + targetFile.getName(), ioEx);
        }

        long actualLength = targetFile.length();
        if (actualLength <= 0L || actualLength != totalCopied) {
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
            throw new VaultStorageException(
                    "Vault copy verification failed: expected " + totalCopied + " bytes, wrote " + actualLength
            );
        }

        // Postcondition & invariant
        assert actualLength == totalCopied && actualLength > 0L;
        return actualLength;
    }

    /**
     * Stream-copies a source URI into filesDir/vault/<uuid>.<ext> using a 64 KB buffer
     * and verifies exact byte length before returning. Any incomplete file is deleted.
     */
    public VerifiedCopyResult copyFromUriVerified(
            ContentResolver contentResolver,
            Uri sourceUri,
            String mimeType,
            String displayName,
            long expectedSizeBytes
    ) {
        String id = UUID.randomUUID().toString();
        String ext = resolveExtension(mimeType, displayName);
        File targetFile = new File(getVaultDir(), id + "." + ext);

        try (InputStream inStream = contentResolver.openInputStream(sourceUri)) {
            if (inStream == null) {
                LOGGER.log(Level.WARNING, "ContentResolver returned null stream for URI: {0}", sourceUri);
                return null;
            }
            long actualLength = copyStreamVerified(inStream, targetFile);
            LOGGER.log(Level.INFO, "Verified vault copy {0} ({1} bytes)", new Object[] { id, actualLength });
            return new VerifiedCopyResult(id, targetFile, actualLength);
        } catch (VaultStorageException | IOException | SecurityException e) {
            LOGGER.log(Level.SEVERE, "Vault copy failed for " + displayName, e);
            //noinspection ResultOfMethodCallIgnored
            targetFile.delete();
            return null;
        }
    }

    public File createThumbnailFile(String prefix, String id, String extension) {
        return new File(getThumbsDir(), prefix + "_" + id + "." + extension);
    }

    public File createIntruderPhotoFile(String id) {
        return new File(getIntrudersDir(), id + ".jpg");
    }

    public void deleteFileSafely(String path) {
        if (path == null || path.trim().isEmpty()) return;
        try {
            File file = new File(path);
            if (file.exists() && !file.delete()) {
                LOGGER.log(Level.WARNING, "Could not delete vault file at {0}", path);
            }
        } catch (SecurityException e) {
            LOGGER.log(Level.WARNING, "Security error deleting file at " + path, e);
        }
    }

    public void clearAllVaultStorage() {
        File[] dirs = new File[] { getVaultDir(), getThumbsDir(), getIntrudersDir() };
        for (File dir : dirs) {
            File[] children = dir.listFiles();
            if (children == null) continue;
            for (File child : children) {
                if (!".nomedia".equals(child.getName())) {
                    deleteRecursively(child);
                }
            }
        }
    }

    private void deleteRecursively(File target) {
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
    }

    private String resolveExtension(String mimeType, String displayName) {
        if (mimeType != null) {
            String fromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
            if (fromMime != null && !fromMime.isEmpty()) {
                return fromMime.toLowerCase();
            }
        }
        if (displayName != null) {
            int dot = displayName.lastIndexOf('.');
            if (dot > 0 && dot < displayName.length() - 1) {
                String ext = displayName.substring(dot + 1).toLowerCase();
                if (ext.length() <= 5 && ext.matches("[a-z0-9]+")) {
                    return ext;
                }
            }
        }
        return (mimeType != null && mimeType.startsWith("video/")) ? "mp4" : "jpg";
    }
}
