package com.example.data.repository;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Transformations;
import com.example.data.local.IntruderCaptureEntity;
import com.example.data.local.MediaDao;
import com.example.data.local.MediaItemEntity;
import com.example.data.media.MediaRestorer;
import com.example.data.storage.ThumbnailGenerator;
import com.example.data.storage.ThumbnailLoader;
import com.example.data.storage.VaultFileStore;
import com.example.domain.VaultAnalytics;
import com.example.domain.model.DeviceMediaItem;
import com.example.domain.model.ImportState;
import com.example.domain.model.IntruderCapture;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.MediaType;
import com.example.domain.model.VaultMediaItem;
import com.example.domain.model.VaultStorageStats;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

/**
 * Coordinates Room database, private internal file storage, thumbnail generation,
 * background-resilient media imports, restoration to gallery, and intruder capture management.
 */
public class VaultRepository {

    public interface DaoProvider {
        MediaDao get();
    }

    public interface RestoreCallback {
        void onComplete(int restoredCount);
    }

    public interface SimpleCallback {
        void onDone();
    }

    public interface ShareImportCallback {
        void onProgress(int processedCount, int totalCount, int importedCount);
        void onComplete(List<DeviceMediaItem> importedItems, int totalRequested);
    }

    private final ContentResolver contentResolver;
    private final DaoProvider daoProvider;
    private final VaultFileStore fileStore;
    private final ThumbnailGenerator thumbnailGenerator;
    private final MediaRestorer mediaRestorer;
    private final ThumbnailLoader thumbnailLoader;
    private final ExecutorService ioExecutor;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final MutableLiveData<ImportState> importStateLiveData =
            new MutableLiveData<>(ImportState.idle());
    private final MutableLiveData<Boolean> decoyModeLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<List<VaultMediaItem>> emptyMediaLiveData =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<VaultStorageStats> emptyStatsLiveData =
            new MutableLiveData<>(VaultStorageStats.empty());
    private final MutableLiveData<List<IntruderCapture>> emptyCapturesLiveData =
            new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Integer> zeroUnseenLiveData = new MutableLiveData<>(0);

    public VaultRepository(
            ContentResolver contentResolver,
            DaoProvider daoProvider,
            VaultFileStore fileStore,
            ThumbnailGenerator thumbnailGenerator,
            MediaRestorer mediaRestorer,
            ThumbnailLoader thumbnailLoader,
            ExecutorService ioExecutor
    ) {
        this.contentResolver = contentResolver;
        this.daoProvider = daoProvider;
        this.fileStore = fileStore;
        this.thumbnailGenerator = thumbnailGenerator;
        this.mediaRestorer = mediaRestorer;
        this.thumbnailLoader = thumbnailLoader;
        this.ioExecutor = ioExecutor;
    }

    public void setDecoyMode(boolean decoy) {
        Boolean current = decoyModeLiveData.getValue();
        if (current == null || current != decoy) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                decoyModeLiveData.setValue(decoy);
            } else {
                decoyModeLiveData.postValue(decoy);
            }
        }
    }

    public boolean isDecoyMode() {
        return Boolean.TRUE.equals(decoyModeLiveData.getValue());
    }

    public LiveData<Boolean> observeDecoyMode() {
        return decoyModeLiveData;
    }

    public LiveData<ImportState> observeImportState() {
        return importStateLiveData;
    }

    public LiveData<List<VaultMediaItem>> observeMedia(MediaFilter filter) {
        return Transformations.switchMap(decoyModeLiveData, isDecoy -> {
            if (Boolean.TRUE.equals(isDecoy)) {
                return emptyMediaLiveData;
            }
            LiveData<List<MediaItemEntity>> source;
            if (filter == MediaFilter.PHOTOS) {
                source = daoProvider.get().observeByType(MediaType.PHOTO);
            } else if (filter == MediaFilter.VIDEOS) {
                source = daoProvider.get().observeByType(MediaType.VIDEO);
            } else {
                source = daoProvider.get().observeAll();
            }
            return Transformations.map(source, entities -> {
                if (entities == null) return Collections.emptyList();
                return entities.stream()
                        .map(MediaItemEntity::toDomain)
                        .collect(Collectors.toList());
            });
        });
    }

    public LiveData<VaultStorageStats> observeStorageStats() {
        return Transformations.switchMap(decoyModeLiveData, isDecoy -> {
            if (Boolean.TRUE.equals(isDecoy)) {
                return emptyStatsLiveData;
            }
            return Transformations.map(daoProvider.get().observeAll(), entities -> {
                if (entities == null || entities.isEmpty()) {
                    return VaultStorageStats.empty();
                }
                List<VaultMediaItem> domainItems = entities.stream()
                        .map(MediaItemEntity::toDomain)
                        .collect(Collectors.toList());
                return VaultAnalytics.computeStorageStats(domainItems);
            });
        });
    }

    public LiveData<List<IntruderCapture>> observeIntruderCaptures() {
        return Transformations.switchMap(decoyModeLiveData, isDecoy -> {
            if (Boolean.TRUE.equals(isDecoy)) {
                return emptyCapturesLiveData;
            }
            return Transformations.map(daoProvider.get().observeAllCaptures(), entities -> {
                if (entities == null) return Collections.emptyList();
                return entities.stream()
                        .map(IntruderCaptureEntity::toDomain)
                        .collect(Collectors.toList());
            });
        });
    }

    public LiveData<Integer> observeUnseenCaptureCount() {
        return Transformations.switchMap(decoyModeLiveData, isDecoy -> {
            if (Boolean.TRUE.equals(isDecoy)) {
                return zeroUnseenLiveData;
            }
            return daoProvider.get().observeUnseenCaptureCount();
        });
    }

    public void markAllCapturesSeen() {
        if (isDecoyMode()) return;
        ioExecutor.execute(() -> daoProvider.get().markAllCapturesSeen());
    }

    /**
     * Runs the verified copy -> thumbnail -> Room insert pipeline on the application-level
     * IO executor so it survives Fragment navigation. Originals are queued for deletion ONLY
     * after their vault copy byte size is verified.
     */
    public void startImport(List<DeviceMediaItem> items) {
        ImportState current = importStateLiveData.getValue();
        if (items == null || items.isEmpty() || (current != null && current.isImporting)) {
            return;
        }

        final List<DeviceMediaItem> snapshot = new ArrayList<>(items);
        importStateLiveData.setValue(new ImportState(
                true,
                0,
                snapshot.size(),
                0,
                Collections.emptyList(),
                Collections.emptyList()
        ));

        ioExecutor.execute(() -> {
            List<Uri> verifiedSourceUris = new ArrayList<>();
            int processed = 0;
            int imported = 0;

            for (DeviceMediaItem item : snapshot) {
                VaultFileStore.VerifiedCopyResult copy = fileStore.copyFromUriVerified(
                        contentResolver,
                        item.contentUri,
                        item.mimeType,
                        item.displayName,
                        item.sizeBytes
                );

                if (copy != null) {
                    String thumbPath;
                    long durationMs;
                    if (item.isVideo()) {
                        ThumbnailGenerator.VideoThumbnailResult vid =
                                thumbnailGenerator.generateVideoThumbnail(copy.file, copy.id);
                        thumbPath = vid.thumbnailPath;
                        durationMs = vid.durationMs > 0L ? vid.durationMs : item.durationMs;
                    } else {
                        thumbPath = thumbnailGenerator.generateImageThumbnail(copy.file, copy.id, "img");
                        durationMs = 0L;
                    }

                    daoProvider.get().insert(new MediaItemEntity(
                            copy.id,
                            item.displayName,
                            item.mimeType,
                            item.mediaType,
                            copy.file.getAbsolutePath(),
                            thumbPath,
                            copy.copiedBytes,
                            durationMs,
                            System.currentTimeMillis()
                    ));
                    if (item.canDeleteOriginal) {
                        verifiedSourceUris.add(
                                item.deleteTargetUri != null ? item.deleteTargetUri : item.contentUri
                        );
                    }
                    imported++;
                }

                processed++;
                importStateLiveData.postValue(new ImportState(
                        true,
                        processed,
                        snapshot.size(),
                        imported,
                        Collections.emptyList(),
                        Collections.emptyList()
                ));
            }

            importStateLiveData.postValue(new ImportState(
                    false,
                    processed,
                    snapshot.size(),
                    imported,
                    verifiedSourceUris,
                    Collections.emptyList()
            ));
        });
    }

    /**
     * Dedicated import pipeline for the "Hide" Share Sheet target. Writes verified vault copies,
     * generates WebP thumbnails, and inserts into Room (automatically updating any active
     * LiveData observers) while reporting progress directly to {@link ShareImportCallback}.
     */
    public void importSharedItemsAsync(
            List<DeviceMediaItem> items,
            ShareImportCallback callback
    ) {
        if (items == null || items.isEmpty()) {
            if (callback != null) {
                mainHandler.post(() -> callback.onComplete(Collections.emptyList(), 0));
            }
            return;
        }

        final List<DeviceMediaItem> snapshot = new ArrayList<>(items);
        final int total = snapshot.size();

        ioExecutor.execute(() -> {
            List<DeviceMediaItem> importedItems = new ArrayList<>();
            int processed = 0;

            for (DeviceMediaItem item : snapshot) {
                VaultFileStore.VerifiedCopyResult copy = fileStore.copyFromUriVerified(
                        contentResolver,
                        item.contentUri,
                        item.mimeType,
                        item.displayName,
                        item.sizeBytes
                );

                if (copy != null) {
                    String thumbPath;
                    long durationMs;
                    if (item.isVideo()) {
                        ThumbnailGenerator.VideoThumbnailResult vid =
                                thumbnailGenerator.generateVideoThumbnail(copy.file, copy.id);
                        thumbPath = vid.thumbnailPath;
                        durationMs = vid.durationMs > 0L ? vid.durationMs : item.durationMs;
                    } else {
                        thumbPath = thumbnailGenerator.generateImageThumbnail(copy.file, copy.id, "img");
                        durationMs = 0L;
                    }

                    daoProvider.get().insert(new MediaItemEntity(
                            copy.id,
                            item.displayName,
                            item.mimeType,
                            item.mediaType,
                            copy.file.getAbsolutePath(),
                            thumbPath,
                            copy.copiedBytes,
                            durationMs,
                            System.currentTimeMillis()
                    ));
                    importedItems.add(item);
                }

                processed++;
                if (callback != null) {
                    final int pSnap = processed;
                    final int iSnap = importedItems.size();
                    mainHandler.post(() -> callback.onProgress(pSnap, total, iSnap));
                }
            }

            if (callback != null) {
                final List<DeviceMediaItem> resultCopy = new ArrayList<>(importedItems);
                mainHandler.post(() -> callback.onComplete(resultCopy, total));
            }
        });
    }

    public void consumePendingDeleteUris() {
        ImportState cur = importStateLiveData.getValue();
        if (cur == null) return;
        importStateLiveData.postValue(new ImportState(
                cur.isImporting,
                cur.processedCount,
                cur.totalCount,
                cur.importedCount,
                Collections.emptyList(),
                cur.originalsLeftBehindUris
        ));
    }

    public void recordOriginalsLeftBehind(List<Uri> failedUris) {
        ImportState cur = importStateLiveData.getValue();
        if (cur == null) cur = ImportState.idle();
        importStateLiveData.postValue(new ImportState(
                false,
                cur.processedCount,
                cur.totalCount,
                cur.importedCount,
                Collections.emptyList(),
                failedUris != null ? failedUris : Collections.emptyList()
        ));
    }

    public void clearOriginalsLeftBehind() {
        ImportState cur = importStateLiveData.getValue();
        if (cur == null) return;
        importStateLiveData.postValue(new ImportState(
                cur.isImporting,
                cur.processedCount,
                cur.totalCount,
                cur.importedCount,
                cur.pendingDeleteUris,
                Collections.emptyList()
        ));
    }

    public void retryDeleteOriginals() {
        ImportState cur = importStateLiveData.getValue();
        if (cur == null || cur.originalsLeftBehindUris.isEmpty()) return;
        importStateLiveData.postValue(new ImportState(
                false,
                cur.processedCount,
                cur.totalCount,
                cur.importedCount,
                cur.originalsLeftBehindUris,
                Collections.emptyList()
        ));
    }

    public void deleteVaultItemsAsync(List<String> ids, SimpleCallback callback) {
        if (ids == null || ids.isEmpty()) return;
        final List<String> copyIds = new ArrayList<>(ids);
        ioExecutor.execute(() -> {
            List<MediaItemEntity> entities = daoProvider.get().getByIds(copyIds);
            daoProvider.get().deleteByIds(copyIds);
            for (MediaItemEntity entity : entities) {
                fileStore.deleteFileSafely(entity.filePath);
                fileStore.deleteFileSafely(entity.thumbnailPath);
            }
            if (callback != null) {
                mainHandler.post(callback::onDone);
            }
        });
    }

    public void restoreVaultItemsAsync(List<String> ids, RestoreCallback callback) {
        if (ids == null || ids.isEmpty()) return;
        final List<String> copyIds = new ArrayList<>(ids);
        ioExecutor.execute(() -> {
            List<MediaItemEntity> entities = daoProvider.get().getByIds(copyIds);
            List<String> restoredIds = new ArrayList<>();
            for (MediaItemEntity entity : entities) {
                boolean ok = mediaRestorer.restoreToGalleryBlocking(entity.toDomain());
                if (ok) {
                    restoredIds.add(entity.id);
                }
            }
            if (!restoredIds.isEmpty()) {
                daoProvider.get().deleteByIds(restoredIds);
                for (MediaItemEntity entity : entities) {
                    if (restoredIds.contains(entity.id)) {
                        fileStore.deleteFileSafely(entity.filePath);
                        fileStore.deleteFileSafely(entity.thumbnailPath);
                    }
                }
            }
            int count = restoredIds.size();
            if (callback != null) {
                mainHandler.post(() -> callback.onComplete(count));
            }
        });
    }

    public void deleteIntruderCapturesAsync(List<String> ids, SimpleCallback callback) {
        if (ids == null || ids.isEmpty()) return;
        final List<String> copyIds = new ArrayList<>(ids);
        ioExecutor.execute(() -> {
            List<IntruderCaptureEntity> entities = daoProvider.get().getCapturesByIds(copyIds);
            daoProvider.get().deleteCapturesByIds(copyIds);
            for (IntruderCaptureEntity entity : entities) {
                fileStore.deleteFileSafely(entity.filePath);
                fileStore.deleteFileSafely(entity.thumbnailPath);
            }
            if (callback != null) {
                mainHandler.post(callback::onDone);
            }
        });
    }

    public void clearAllIntruderCapturesAsync(SimpleCallback callback) {
        if (isDecoyMode()) {
            if (callback != null) mainHandler.post(callback::onDone);
            return;
        }
        ioExecutor.execute(() -> {
            List<IntruderCaptureEntity> all = daoProvider.get().getAllCapturesSnapshot();
            daoProvider.get().deleteAllCaptures();
            for (IntruderCaptureEntity entity : all) {
                fileStore.deleteFileSafely(entity.filePath);
                fileStore.deleteFileSafely(entity.thumbnailPath);
            }
            if (callback != null) {
                mainHandler.post(callback::onDone);
            }
        });
    }

    public void eraseEntireVaultAsync(SimpleCallback callback) {
        if (isDecoyMode()) {
            if (callback != null) mainHandler.post(callback::onDone);
            return;
        }
        ioExecutor.execute(() -> {
            daoProvider.get().deleteAll();
            daoProvider.get().deleteAllCaptures();
            fileStore.clearAllVaultStorage();
            thumbnailLoader.clearCache();
            if (callback != null) {
                mainHandler.post(callback::onDone);
            }
        });
    }
}
