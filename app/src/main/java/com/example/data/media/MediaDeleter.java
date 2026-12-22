package com.example.data.media;

import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentResolver;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import androidx.activity.result.IntentSenderRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Permanently deletes original device gallery files after vault copies are verified:
 * - API 30+: MediaStore.createDeleteRequest in chunks of 300 URIs (permanent delete, not trash)
 * - API 29:  deletes per file and surfaces RecoverableSecurityException IntentSenderRequest
 * - API 26-28: deletes directly via ContentResolver.delete
 */
public class MediaDeleter {

    private static final int API30_CHUNK_SIZE = 300;

    public static final class DeleteStep {
        public final boolean requiresUserConsent;
        public final IntentSenderRequest intentSenderRequest;
        public final List<Uri> activeBatch;
        public final List<Uri> remainingUris;
        public final List<Uri> failedUris;
        public final boolean isApi29SingleRetry;
        public final boolean permissionDeniedOnMediaStore;

        private DeleteStep(
                boolean requiresUserConsent,
                IntentSenderRequest intentSenderRequest,
                List<Uri> activeBatch,
                List<Uri> remainingUris,
                List<Uri> failedUris,
                boolean isApi29SingleRetry,
                boolean permissionDeniedOnMediaStore
        ) {
            this.requiresUserConsent = requiresUserConsent;
            this.intentSenderRequest = intentSenderRequest;
            this.activeBatch = activeBatch;
            this.remainingUris = remainingUris;
            this.failedUris = failedUris;
            this.isApi29SingleRetry = isApi29SingleRetry;
            this.permissionDeniedOnMediaStore = permissionDeniedOnMediaStore;
        }

        public static DeleteStep completed(List<Uri> failedUris) {
            return new DeleteStep(
                    false,
                    null,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    failedUris,
                    false,
                    false
            );
        }

        public static DeleteStep permissionDenied(List<Uri> failedUris) {
            return new DeleteStep(
                    false,
                    null,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    failedUris,
                    false,
                    true
            );
        }

        public static DeleteStep consent(
                IntentSenderRequest request,
                List<Uri> activeBatch,
                List<Uri> remaining,
                List<Uri> failedSoFar,
                boolean api29Single
        ) {
            return new DeleteStep(
                    true,
                    request,
                    activeBatch,
                    remaining,
                    failedSoFar,
                    api29Single,
                    false
            );
        }
    }

    private final ContentResolver contentResolver;

    public MediaDeleter(ContentResolver contentResolver) {
        this.contentResolver = contentResolver;
    }

    public DeleteStep prepareNextDeleteStep(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            return DeleteStep.completed(Collections.emptyList());
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            int end = Math.min(API30_CHUNK_SIZE, uris.size());
            List<Uri> chunk = new ArrayList<>(uris.subList(0, end));
            List<Uri> remaining = end < uris.size()
                    ? new ArrayList<>(uris.subList(end, uris.size()))
                    : Collections.emptyList();

            List<Uri> mediaStoreBatch = new ArrayList<>();
            List<Uri> failedInChunk = new ArrayList<>();
            for (Uri uri : chunk) {
                if (DeviceMediaSource.isDirectMediaStoreUri(uri)) {
                    mediaStoreBatch.add(uri);
                } else if (!deleteSingleDirect(uri)) {
                    failedInChunk.add(uri);
                }
            }

            if (mediaStoreBatch.isEmpty()) {
                if (!remaining.isEmpty()) {
                    DeleteStep next = prepareNextDeleteStep(remaining);
                    if (failedInChunk.isEmpty()) return next;
                    List<Uri> combinedFailed = new ArrayList<>(failedInChunk);
                    combinedFailed.addAll(next.failedUris);
                    if (next.requiresUserConsent) {
                        return DeleteStep.consent(
                                next.intentSenderRequest,
                                next.activeBatch,
                                next.remainingUris,
                                combinedFailed,
                                next.isApi29SingleRetry
                        );
                    }
                    return next.permissionDeniedOnMediaStore
                            ? DeleteStep.permissionDenied(combinedFailed)
                            : DeleteStep.completed(combinedFailed);
                }
                return DeleteStep.completed(failedInChunk);
            }

            try {
                PendingIntent pendingIntent =
                        MediaStore.createDeleteRequest(contentResolver, mediaStoreBatch);
                IntentSenderRequest req =
                        new IntentSenderRequest.Builder(pendingIntent.getIntentSender()).build();
                return DeleteStep.consent(req, mediaStoreBatch, remaining, failedInChunk, false);
            } catch (SecurityException se) {
                List<Uri> allUnprocessed = new ArrayList<>(failedInChunk);
                allUnprocessed.addAll(mediaStoreBatch);
                allUnprocessed.addAll(remaining);
                return DeleteStep.permissionDenied(allUnprocessed);
            } catch (Exception e) {
                // Isolate valid MediaStore URIs in case a single stale ID failed the batch
                List<Uri> validIsolated = new ArrayList<>();
                boolean sawSecurityDenial = false;
                for (Uri candidate : mediaStoreBatch) {
                    try {
                        MediaStore.createDeleteRequest(
                                contentResolver,
                                Collections.singletonList(candidate)
                        );
                        validIsolated.add(candidate);
                    } catch (SecurityException se) {
                        sawSecurityDenial = true;
                        failedInChunk.add(candidate);
                    } catch (Exception ignored) {
                        if (!deleteSingleDirect(candidate)) {
                            failedInChunk.add(candidate);
                        }
                    }
                }
                if (!validIsolated.isEmpty()) {
                    try {
                        PendingIntent pendingIntent =
                                MediaStore.createDeleteRequest(contentResolver, validIsolated);
                        IntentSenderRequest req =
                                new IntentSenderRequest.Builder(pendingIntent.getIntentSender()).build();
                        return DeleteStep.consent(req, validIsolated, remaining, failedInChunk, false);
                    } catch (Exception ignored) {
                        failedInChunk.addAll(validIsolated);
                    }
                }
                failedInChunk.addAll(remaining);
                return sawSecurityDenial
                        ? DeleteStep.permissionDenied(failedInChunk)
                        : DeleteStep.completed(failedInChunk);
            }
        }

        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            List<Uri> failed = new ArrayList<>();
            for (int i = 0; i < uris.size(); i++) {
                Uri uri = uris.get(i);
                try {
                    int rows = contentResolver.delete(uri, null, null);
                    if (rows <= 0) {
                        failed.add(uri);
                    }
                } catch (RecoverableSecurityException recoverable) {
                    IntentSenderRequest req = new IntentSenderRequest.Builder(
                            recoverable.getUserAction().getActionIntent().getIntentSender()
                    ).build();
                    List<Uri> remaining = (i + 1) < uris.size()
                            ? new ArrayList<>(uris.subList(i + 1, uris.size()))
                            : Collections.emptyList();
                    return DeleteStep.consent(
                            req,
                            Collections.singletonList(uri),
                            remaining,
                            failed,
                            true
                    );
                } catch (Exception e) {
                    failed.add(uri);
                }
            }
            return DeleteStep.completed(failed);
        }

        // API 26-28 direct deletion
        List<Uri> failed = new ArrayList<>();
        for (Uri uri : uris) {
            try {
                int rows = contentResolver.delete(uri, null, null);
                if (rows <= 0) {
                    failed.add(uri);
                }
            } catch (Exception e) {
                failed.add(uri);
            }
        }
        return DeleteStep.completed(failed);
    }

    public boolean deleteSingleDirect(Uri uri) {
        try {
            return contentResolver.delete(uri, null, null) > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
