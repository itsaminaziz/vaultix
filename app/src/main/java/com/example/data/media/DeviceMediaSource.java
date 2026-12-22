package com.example.data.media;

import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.IntentCompat;
import com.example.domain.model.DeviceMediaItem;
import com.example.domain.model.MediaType;
import java.io.File;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Adapts system Photo Picker and Share Sheet selections for vault import, resolves canonical
 * MediaStore URIs for original file deletion, and retains MediaStore queries for picker grids.
 */
public class DeviceMediaSource {

    private static final Logger LOGGER = Logger.getLogger(DeviceMediaSource.class.getName());
    private final ContentResolver contentResolver;

    public DeviceMediaSource(ContentResolver contentResolver) {
        this.contentResolver = contentResolver;
    }

    /**
     * Extracts all shared media URIs from an {@link Intent#ACTION_SEND} or
     * {@link Intent#ACTION_SEND_MULTIPLE} intent, reading both {@link Intent#EXTRA_STREAM}
     * and {@link Intent#getClipData()} while preserving order and removing duplicates.
     */
    @NonNull
    public static List<Uri> extractSharedUris(@Nullable Intent intent) {
        if (intent == null) return Collections.emptyList();
        String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            return Collections.emptyList();
        }

        Set<Uri> collected = new LinkedHashSet<>();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri single = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri.class);
            if (single != null) {
                collected.add(single);
            }
        } else {
            ArrayList<Uri> multiple =
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri.class);
            if (multiple != null) {
                for (Uri u : multiple) {
                    if (u != null) collected.add(u);
                }
            }
        }

        ClipData clipData = intent.getClipData();
        if (clipData != null) {
            int count = clipData.getItemCount();
            for (int i = 0; i < count; i++) {
                ClipData.Item item = clipData.getItemAt(i);
                if (item != null && item.getUri() != null) {
                    collected.add(item.getUri());
                }
            }
        }

        return new ArrayList<>(collected);
    }

    /**
     * Returns true if {@code uri} is already a direct external MediaStore item URI
     * (not a Photo Picker wrapper and not a third-party FileProvider).
     */
    public static boolean isDirectMediaStoreUri(@Nullable Uri uri) {
        if (uri == null || !"content".equalsIgnoreCase(uri.getScheme())) return false;
        if (!"media".equalsIgnoreCase(uri.getAuthority())) return false;
        String path = uri.getPath();
        if (path == null || path.contains("/picker")) return false;
        try {
            return ContentUris.parseId(uri) >= 0L;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Resolves a shared {@link DeviceMediaItem} (from Google Photos, Samsung/Xiaomi Gallery,
     * Photo Picker, FileProvider, or MediaStore) to a canonical {@code content://media/external/...}
     * URI suitable for {@link MediaStore#createDeleteRequest} or {@link ContentResolver#delete}.
     */
    @Nullable
    public Uri resolveDeletableMediaStoreUri(@NonNull Context context, @NonNull DeviceMediaItem item) {
        Uri sourceUri = item.contentUri;
        Uri collectionUri = item.isVideo()
                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

        // 1. Direct MediaStore URI (normalizes /external/file/# to images/media/# or video/media/#)
        if (isDirectMediaStoreUri(sourceUri)) {
            try {
                long id = ContentUris.parseId(sourceUri);
                if (id >= 0L) {
                    return ContentUris.withAppendedId(collectionUri, id);
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Could not parse direct MediaStore URI ID: " + sourceUri, e);
            }
        }

        // 2. Android 11+ Photo Picker / wrapped MediaProvider URI via MediaStore.getMediaUri
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && "content".equalsIgnoreCase(sourceUri.getScheme())
                && "media".equalsIgnoreCase(sourceUri.getAuthority())) {
            try {
                Uri mediaUri = MediaStore.getMediaUri(context, sourceUri);
                if (mediaUri != null) {
                    long id = ContentUris.parseId(mediaUri);
                    if (id >= 0L) {
                        return ContentUris.withAppendedId(collectionUri, id);
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "MediaStore.getMediaUri lookup failed for " + sourceUri, e);
            }
        }

        // 3. Embedded content://media/... segment (e.g. Google Photos contentprovider URIs)
        Uri embedded = extractEmbeddedMediaStoreUri(sourceUri, collectionUri);
        if (embedded != null) {
            return embedded;
        }

        // 4. Filesystem path lookup (_data column from provider, file:// URI, or /storage/... path)
        String filePath = extractFilesystemPath(sourceUri);
        if (filePath != null) {
            Uri byPath = queryMediaStoreByColumn(
                    collectionUri,
                    MediaStore.MediaColumns.DATA + " = ?",
                    new String[] { filePath }
            );
            if (byPath != null) {
                return byPath;
            }
        }

        // 5. Display name + exact byte size match in MediaStore, then display name fallback
        if (item.displayName != null && !item.displayName.trim().isEmpty()
                && !item.displayName.startsWith("picked_")) {
            if (item.sizeBytes > 0L) {
                Uri byNameAndSize = queryMediaStoreByColumn(
                        collectionUri,
                        MediaStore.MediaColumns.DISPLAY_NAME + " = ? AND "
                                + MediaStore.MediaColumns.SIZE + " = ?",
                        new String[] { item.displayName, String.valueOf(item.sizeBytes) }
                );
                if (byNameAndSize != null) {
                    return byNameAndSize;
                }
            }

            return queryMediaStoreByColumn(
                    collectionUri,
                    MediaStore.MediaColumns.DISPLAY_NAME + " = ?",
                    new String[] { item.displayName }
            );
        }

        return null;
    }

    @Nullable
    private Uri extractEmbeddedMediaStoreUri(@NonNull Uri uri, @NonNull Uri collectionUri) {
        List<String> segments = uri.getPathSegments();
        if (segments != null) {
            for (String seg : segments) {
                if (seg == null) continue;
                String candidate = seg;
                if (candidate.startsWith("content%3A") || candidate.startsWith("content:")) {
                    try {
                        if (candidate.startsWith("content%3A")) {
                            candidate = URLDecoder.decode(candidate, StandardCharsets.UTF_8.name());
                        }
                        Uri inner = Uri.parse(candidate);
                        if (isDirectMediaStoreUri(inner)) {
                            long id = ContentUris.parseId(inner);
                            if (id >= 0L) {
                                return ContentUris.withAppendedId(collectionUri, id);
                            }
                        }
                    } catch (Exception e) {
                        LOGGER.log(Level.WARNING, "Could not decode embedded URI segment", e);
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private String extractFilesystemPath(@NonNull Uri uri) {
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return uri.getPath();
        }
        try (Cursor cursor = contentResolver.query(
                uri,
                new String[] { MediaStore.MediaColumns.DATA },
                null,
                null,
                null
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                int dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
                if (dataCol >= 0 && !cursor.isNull(dataCol)) {
                    String path = cursor.getString(dataCol);
                    if (path != null && path.startsWith("/")) {
                        return path;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not query _data column for URI: " + uri, e);
        }

        String rawPath = uri.getPath();
        if (rawPath != null) {
            int storageIdx = rawPath.indexOf("/storage/");
            if (storageIdx >= 0) {
                String candidate = rawPath.substring(storageIdx);
                if (new File(candidate).exists()) {
                    return candidate;
                }
            }
            int sdcardIdx = rawPath.indexOf("/sdcard/");
            if (sdcardIdx >= 0) {
                String candidate = rawPath.substring(sdcardIdx);
                if (new File(candidate).exists()) {
                    return candidate;
                }
            }
        }
        return null;
    }

    @Nullable
    private Uri queryMediaStoreByColumn(
            @NonNull Uri collectionUri,
            @NonNull String selection,
            @NonNull String[] selectionArgs
    ) {
        try (Cursor cursor = contentResolver.query(
                collectionUri,
                new String[] { MediaStore.MediaColumns._ID },
                selection,
                selectionArgs,
                MediaStore.MediaColumns.DATE_ADDED + " DESC"
        )) {
            if (cursor != null && cursor.moveToFirst()) {
                int idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID);
                if (idCol >= 0) {
                    long id = cursor.getLong(idCol);
                    return ContentUris.withAppendedId(collectionUri, id);
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "MediaStore column lookup failed for selection: " + selection, e);
        }
        return null;
    }

    public List<DeviceMediaItem> loadDeviceMediaBlocking() {
        List<DeviceMediaItem> combined = new ArrayList<>();
        combined.addAll(queryImages());
        combined.addAll(queryVideos());
        Collections.sort(combined, (a, b) -> Long.compare(b.dateAddedSeconds, a.dateAddedSeconds));
        return combined;
    }

    /**
     * Converts user-selected Photo Picker or Share Sheet URIs into import records.
     */
    public List<DeviceMediaItem> mapImportUris(List<Uri> selectedUris, boolean canDeleteOriginal) {
        List<DeviceMediaItem> result = new ArrayList<>();
        if (selectedUris == null || selectedUris.isEmpty()) return result;

        Set<String> seenUris = new LinkedHashSet<>();
        for (Uri uri : selectedUris) {
            if (uri == null || !seenUris.add(uri.toString())) continue;

            String displayName = null;
            long sizeBytes = 0L;
            try (Cursor cursor = contentResolver.query(
                    uri,
                    new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE },
                    null,
                    null,
                    null
            )) {
                if (cursor != null && cursor.moveToFirst()) {
                    int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                    if (nameColumn >= 0) displayName = cursor.getString(nameColumn);
                    if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                        sizeBytes = Math.max(0L, cursor.getLong(sizeColumn));
                    }
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "OpenableColumns metadata query failed for " + uri, e);
            }

            String mimeType = null;
            try {
                mimeType = contentResolver.getType(uri);
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "MIME type resolution failed for " + uri, e);
            }

            if (mimeType == null || (!mimeType.startsWith("image/") && !mimeType.startsWith("video/"))) {
                String candidateName = displayName != null ? displayName : uri.getLastPathSegment();
                String extension = extractLowerExtension(candidateName);
                if (extension == null) {
                    extension = MimeTypeMap.getFileExtensionFromUrl(uri.toString());
                    if (extension != null) {
                        extension = extension.toLowerCase(Locale.US);
                    }
                }
                String inferredMime = (extension == null || extension.isEmpty())
                        ? null
                        : MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
                if (inferredMime != null) mimeType = inferredMime;
            }
            if (mimeType == null || (!mimeType.startsWith("image/") && !mimeType.startsWith("video/"))) {
                continue;
            }

            String resolvedDisplayName = resolveDisplayName(displayName, mimeType);

            long stableId = Math.abs((long) uri.toString().hashCode());
            MediaType mediaType = mimeType.startsWith("video/")
                    ? MediaType.VIDEO
                    : MediaType.PHOTO;
            result.add(new DeviceMediaItem(
                    stableId,
                    uri,
                    resolvedDisplayName,
                    mimeType,
                    mediaType,
                    sizeBytes,
                    0L,
                    0L,
                    canDeleteOriginal
            ));
        }
        return result;
    }

    @Nullable
    private String extractLowerExtension(@Nullable String filename) {
        if (filename == null) return null;
        int dot = filename.lastIndexOf('.');
        if (dot >= 0 && dot < filename.length() - 1) {
            return filename.substring(dot + 1).toLowerCase(Locale.US);
        }
        return null;
    }

    private String resolveDisplayName(String displayName, String mimeType) {
        if (displayName != null && !displayName.trim().isEmpty()) return displayName;
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
        String suffix = extension != null ? "." + extension : "";
        return (mimeType.startsWith("video/") ? "picked_video" : "picked_image") + suffix;
    }

    private List<DeviceMediaItem> queryImages() {
        List<DeviceMediaItem> result = new ArrayList<>();
        String[] projection = new String[] {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_ADDED
        };
        String sortOrder = MediaStore.Images.Media.DATE_ADDED + " DESC";
        try (Cursor cursor = contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
        )) {
            if (cursor == null) return result;
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME);
            int mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE);
            int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                Uri uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                String name = cursor.getString(nameCol);
                String mime = cursor.getString(mimeCol);
                result.add(new DeviceMediaItem(
                        id,
                        uri,
                        name != null ? name : ("IMG_" + id + ".jpg"),
                        mime != null ? mime : "image/jpeg",
                        MediaType.PHOTO,
                        Math.max(0L, cursor.getLong(sizeCol)),
                        0L,
                        cursor.getLong(dateCol)
                ));
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "MediaStore image query failed", e);
        }
        return result;
    }

    private List<DeviceMediaItem> queryVideos() {
        List<DeviceMediaItem> result = new ArrayList<>();
        String[] projection = new String[] {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.DATE_ADDED
        };
        String sortOrder = MediaStore.Video.Media.DATE_ADDED + " DESC";
        try (Cursor cursor = contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sortOrder
        )) {
            if (cursor == null) return result;
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                Uri uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                String name = cursor.getString(nameCol);
                String mime = cursor.getString(mimeCol);
                result.add(new DeviceMediaItem(
                        id,
                        uri,
                        name != null ? name : ("VID_" + id + ".mp4"),
                        mime != null ? mime : "video/mp4",
                        MediaType.VIDEO,
                        Math.max(0L, cursor.getLong(sizeCol)),
                        Math.max(0L, cursor.getLong(durCol)),
                        cursor.getLong(dateCol)
                ));
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "MediaStore video query failed", e);
        }
        return result;
    }
}
