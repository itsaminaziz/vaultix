package com.example.data.camera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import androidx.annotation.NonNull;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.exifinterface.media.ExifInterface;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ProcessLifecycleOwner;
import com.example.data.local.IntruderCaptureEntity;
import com.example.data.local.MediaDao;
import com.example.data.storage.ThumbnailGenerator;
import com.example.data.storage.VaultFileStore;
import com.example.util.PermissionHelper;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Performs completely silent front-camera captures on qualifying failed PIN attempts.
 *
 * Architecture & deadlock-free threading model:
 * - Two strictly separate executors:
 *   1. {@code captureOrchestrator} (single thread): serializes queued capture requests so rapid
 *      wrong PINs never contend for the camera hardware.
 *   2. {@code cameraCallbackExecutor} (dedicated pool): receives CameraX ImageAnalysis frames,
 *      ProcessCameraProvider futures, and ImageCapture callbacks. Never blocked by orchestrator
 *      latches, eliminating single-thread deadlocks.
 * - Headless AE/AF warmup via {@link ImageAnalysis} (draining frames cleanly via {@code close()})
 *   with automatic fallback to {@link ImageCapture}-only binding if a device restricts streams.
 * - Saves directly via {@link ImageCapture.OutputFileOptions} (with in-memory fallback),
 *   normalizes EXIF orientation, generates a WebP thumbnail, inserts the Room record, and
 *   immediately unbinds all use cases.
 */
public class IntruderCaptureManager {

    private static final String TAG = "VaultixCapture";

    public interface DaoProvider {
        MediaDao get();
    }

    private static final int WARMUP_FRAME_COUNT = 3;
    private static final long WARMUP_MAX_WAIT_MS = 700L;
    private static final long AE_AF_SETTLE_MS = 180L;
    private static final long NO_ANALYSIS_WARMUP_MS = 400L;
    private static final int JPEG_QUALITY = 85;
    private static final long CAPTURE_TIMEOUT_SEC = 8L;

    private final Context appContext;
    private final DaoProvider daoProvider;
    private final VaultFileStore fileStore;
    private final ThumbnailGenerator thumbnailGenerator;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /** Serializes capture jobs one at a time without blocking CameraX callbacks. */
    private final ExecutorService captureOrchestrator = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vaultix-intruder-orchestrator");
        t.setDaemon(true);
        return t;
    });

    /** Dedicated pool for CameraX callbacks, frame draining, and ListenableFuture listeners. */
    private final ExecutorService cameraCallbackExecutor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "vaultix-intruder-callback");
        t.setDaemon(true);
        return t;
    });

    public IntruderCaptureManager(
            Context context,
            DaoProvider daoProvider,
            VaultFileStore fileStore,
            ThumbnailGenerator thumbnailGenerator
    ) {
        this.appContext = context.getApplicationContext();
        this.daoProvider = daoProvider;
        this.fileStore = fileStore;
        this.thumbnailGenerator = thumbnailGenerator;
    }

    /**
     * Fire-and-forget silent capture. Never blocks the UI thread or delays "Incorrect PIN".
     */
    public void captureSilentlyAsync(LifecycleOwner lifecycleOwner, int attemptNumber) {
        final long timestamp = System.currentTimeMillis();
        captureOrchestrator.execute(() -> {
            try {
                performCapture(lifecycleOwner, attemptNumber, timestamp);
            } catch (Throwable t) {
                Log.w(TAG, "Silent capture aborted cleanly: " + t.getMessage());
            }
        });
    }

    private void performCapture(LifecycleOwner lifecycleOwner, int attemptNumber, long timestamp) {
        String captureId = UUID.randomUUID().toString();

        if (!PermissionHelper.hasCameraPermission(appContext)) {
            Log.d(TAG, "Camera permission not granted; recording timestamp-only capture.");
            logCaptureOnly(captureId, timestamp, attemptNumber);
            return;
        }

        ProcessCameraProvider cameraProvider = awaitCameraProvider();
        if (cameraProvider == null) {
            Log.w(TAG, "ProcessCameraProvider unavailable; recording timestamp-only capture.");
            logCaptureOnly(captureId, timestamp, attemptNumber);
            return;
        }

        CameraSelector cameraSelector = resolveCameraSelector(cameraProvider);
        if (cameraSelector == null) {
            Log.w(TAG, "No camera lens available; recording timestamp-only capture.");
            logCaptureOnly(captureId, timestamp, attemptNumber);
            return;
        }

        ImageAnalysis warmupAnalysis = new ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();

        CountDownLatch warmupFramesLatch = new CountDownLatch(WARMUP_FRAME_COUNT);
        warmupAnalysis.setAnalyzer(cameraCallbackExecutor, imageProxy -> {
            try {
                warmupFramesLatch.countDown();
            } finally {
                imageProxy.close();
            }
        });

        ImageCapture imageCapture = new ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                .setJpegQuality(JPEG_QUALITY)
                .setTargetRotation(Surface.ROTATION_0)
                .build();

        AtomicBoolean boundOk = new AtomicBoolean(false);
        AtomicBoolean analysisBound = new AtomicBoolean(false);
        CountDownLatch bindLatch = new CountDownLatch(1);

        try {
            mainHandler.post(() -> {
                try {
                    LifecycleOwner activeOwner = resolveActiveLifecycleOwner(lifecycleOwner);
                    if (activeOwner == null) {
                        Log.w(TAG, "No active STARTED LifecycleOwner for silent camera bind.");
                        boundOk.set(false);
                        return;
                    }

                    cameraProvider.unbindAll();
                    try {
                        cameraProvider.bindToLifecycle(
                                activeOwner,
                                cameraSelector,
                                warmupAnalysis,
                                imageCapture
                        );
                        analysisBound.set(true);
                        boundOk.set(true);
                    } catch (Throwable dualBindFailure) {
                        // Fallback for restricted devices/emulators that allow only one active stream.
                        Log.d(TAG, "Retrying ImageCapture-only bind: " + dualBindFailure.getMessage());
                        cameraProvider.unbindAll();
                        cameraProvider.bindToLifecycle(
                                activeOwner,
                                cameraSelector,
                                imageCapture
                        );
                        analysisBound.set(false);
                        boundOk.set(true);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Camera bind failed: " + t.getMessage());
                    boundOk.set(false);
                } finally {
                    bindLatch.countDown();
                }
            });

            if (!bindLatch.await(4L, TimeUnit.SECONDS) || !boundOk.get()) {
                logCaptureOnly(captureId, timestamp, attemptNumber);
                return;
            }

            // Allow a few live frames to drain so AE/AF stabilizes without stalling the HAL.
            if (analysisBound.get()) {
                warmupFramesLatch.await(WARMUP_MAX_WAIT_MS, TimeUnit.MILLISECONDS);
                Thread.sleep(AE_AF_SETTLE_MS);
            } else {
                Thread.sleep(NO_ANALYSIS_WARMUP_MS);
            }

            File outputFile = fileStore.createIntruderPhotoFile(captureId);
            boolean saved = takePictureToFileBlocking(imageCapture, outputFile);
            if (!saved) {
                saved = takePictureInMemoryFallback(imageCapture, outputFile);
            }

            if (saved && outputFile.exists() && outputFile.length() > 0L) {
                normalizeExifRotationInPlace(outputFile);
                String savedPath = outputFile.getAbsolutePath();
                String thumbPath = thumbnailGenerator.generateImageThumbnail(
                        outputFile,
                        captureId,
                        "intruder"
                );
                daoProvider.get().insertCapture(new IntruderCaptureEntity(
                        captureId,
                        savedPath,
                        thumbPath,
                        timestamp,
                        attemptNumber,
                        false
                ));
                Log.d(TAG, "Silent intruder capture saved successfully (attempt #" + attemptNumber + ").");
            } else {
                fileStore.deleteFileSafely(outputFile.getAbsolutePath());
                Log.w(TAG, "Image capture produced no output; recording timestamp-only entry.");
                logCaptureOnly(captureId, timestamp, attemptNumber);
            }
        } catch (Throwable t) {
            Logger.getLogger(TAG).log(Level.WARNING, "Intruder capture error", t);
            try {
                logCaptureOnly(captureId, timestamp, attemptNumber);
            } catch (Throwable logErr) {
                Logger.getLogger(TAG).log(Level.SEVERE, "Fallback intruder DB logging failed", logErr);
            }
        } finally {
            try {
                warmupAnalysis.clearAnalyzer();
            } catch (Throwable clearErr) {
                Logger.getLogger(TAG).log(Level.WARNING, "Failed to clear warmup analyzer", clearErr);
            }
            CountDownLatch unbindLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                try {
                    cameraProvider.unbindAll();
                } catch (Throwable unbindErr) {
                    Logger.getLogger(TAG).log(Level.WARNING, "Camera unbind failed", unbindErr);
                } finally {
                    unbindLatch.countDown();
                }
            });
            try {
                unbindLatch.await(2L, TimeUnit.SECONDS);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                Logger.getLogger(TAG).log(Level.WARNING, "Interrupted while awaiting camera unbind", ie);
            }
        }
    }

    private LifecycleOwner resolveActiveLifecycleOwner(LifecycleOwner preferred) {
        if (preferred != null
                && preferred.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
            return preferred;
        }
        LifecycleOwner processOwner = ProcessLifecycleOwner.get();
        if (processOwner.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
            return processOwner;
        }
        return null;
    }

    private CameraSelector resolveCameraSelector(ProcessCameraProvider provider) {
        try {
            if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                return CameraSelector.DEFAULT_FRONT_CAMERA;
            }
        } catch (Throwable e) {
            Logger.getLogger(TAG).log(Level.WARNING, "Front camera availability check failed", e);
        }
        try {
            if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                return CameraSelector.DEFAULT_BACK_CAMERA;
            }
        } catch (Throwable e) {
            Logger.getLogger(TAG).log(Level.WARNING, "Back camera availability check failed", e);
        }
        return null;
    }

    private void logCaptureOnly(String id, long timestamp, int attemptNumber) {
        daoProvider.get().insertCapture(new IntruderCaptureEntity(
                id,
                "",
                "",
                timestamp,
                attemptNumber,
                false
        ));
    }

    private ProcessCameraProvider awaitCameraProvider() {
        try {
            ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(appContext);
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<ProcessCameraProvider> ref = new AtomicReference<>(null);
            future.addListener(() -> {
                try {
                    ref.set(future.get());
                } catch (Throwable e) {
                    Logger.getLogger(TAG).log(Level.WARNING, "CameraProvider future failed", e);
                } finally {
                    latch.countDown();
                }
            }, cameraCallbackExecutor);
            latch.await(4L, TimeUnit.SECONDS);
            return ref.get();
        } catch (Throwable e) {
            Logger.getLogger(TAG).log(Level.WARNING, "Awaiting CameraProvider failed", e);
            return null;
        }
    }

    /**
     * Primary capture path: lets CameraX encode JPEG and write EXIF metadata directly to disk
     * on the dedicated callback executor so OEM/emulator format quirks are handled natively.
     */
    private boolean takePictureToFileBlocking(ImageCapture imageCapture, File outputFile) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean success = new AtomicBoolean(false);

        ImageCapture.OutputFileOptions outputOptions =
                new ImageCapture.OutputFileOptions.Builder(outputFile).build();

        imageCapture.takePicture(
                outputOptions,
                cameraCallbackExecutor,
                new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                        success.set(outputFile.exists() && outputFile.length() > 0L);
                        latch.countDown();
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException exception) {
                        Log.w(TAG, "OutputFileOptions capture failed: " + exception.getMessage());
                        success.set(false);
                        latch.countDown();
                    }
                }
        );

        try {
            latch.await(CAPTURE_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            Logger.getLogger(TAG).log(Level.WARNING, "Interrupted during file image capture", ie);
        }
        return success.get();
    }

    /**
     * Secondary fallback path: grabs the ImageProxy in memory (supporting both JPEG and YUV_420_888)
     * and writes a rotated JPEG file.
     */
    private boolean takePictureInMemoryFallback(ImageCapture imageCapture, File outputFile) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean success = new AtomicBoolean(false);

        imageCapture.takePicture(
                cameraCallbackExecutor,
                new ImageCapture.OnImageCapturedCallback() {
                    @Override
                    public void onCaptureSuccess(@NonNull ImageProxy image) {
                        try {
                            byte[] jpegBytes = extractJpegBytes(image);
                            int rotationDegrees = image.getImageInfo().getRotationDegrees();
                            if (jpegBytes != null && jpegBytes.length > 0) {
                                success.set(saveRotatedJpeg(outputFile, jpegBytes, rotationDegrees));
                            }
                        } catch (Throwable t) {
                            Log.w(TAG, "In-memory capture decode failed: " + t.getMessage());
                        } finally {
                            image.close();
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException exception) {
                        Log.w(TAG, "In-memory fallback capture failed: " + exception.getMessage());
                        latch.countDown();
                    }
                }
        );

        try {
            latch.await(CAPTURE_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            Logger.getLogger(TAG).log(Level.WARNING, "Interrupted during in-memory image capture", ie);
        }
        return success.get();
    }

    private byte[] extractJpegBytes(ImageProxy image) {
        int format = image.getFormat();
        if (format == ImageFormat.JPEG && image.getPlanes().length > 0) {
            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            return bytes;
        }
        if (format == ImageFormat.YUV_420_888 && image.getPlanes().length >= 3) {
            return yuv420ToJpeg(image);
        }
        return null;
    }

    private byte[] yuv420ToJpeg(ImageProxy image) {
        int width = image.getWidth();
        int height = image.getHeight();
        ImageProxy.PlaneProxy yPlane = image.getPlanes()[0];
        ImageProxy.PlaneProxy uPlane = image.getPlanes()[1];
        ImageProxy.PlaneProxy vPlane = image.getPlanes()[2];

        ByteBuffer yBuffer = yPlane.getBuffer();
        ByteBuffer uBuffer = uPlane.getBuffer();
        ByteBuffer vBuffer = vPlane.getBuffer();

        int ySize = yBuffer.remaining();
        int uSize = uBuffer.remaining();
        int vSize = vBuffer.remaining();

        byte[] nv21 = new byte[ySize + uSize + vSize];
        yBuffer.get(nv21, 0, ySize);
        vBuffer.get(nv21, ySize, vSize);
        uBuffer.get(nv21, ySize + vSize, uSize);

        YuvImage yuvImage = new YuvImage(nv21, ImageFormat.NV21, width, height, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        yuvImage.compressToJpeg(new Rect(0, 0, width, height), JPEG_QUALITY, out);
        return out.toByteArray();
    }

    private boolean saveRotatedJpeg(File outputFile, byte[] jpegBytes, int rotationDegrees) {
        try {
            Bitmap decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.length);
            if (decoded == null) return false;

            Bitmap rotated;
            if (rotationDegrees != 0) {
                Matrix matrix = new Matrix();
                matrix.postRotate(rotationDegrees);
                rotated = Bitmap.createBitmap(
                        decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), matrix, true
                );
            } else {
                rotated = decoded;
            }

            try (FileOutputStream out = new FileOutputStream(outputFile)) {
                rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
                out.flush();
            }

            if (rotated != decoded) rotated.recycle();
            decoded.recycle();
            return outputFile.exists() && outputFile.length() > 0L;
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            outputFile.delete();
            return false;
        }
    }

    private void normalizeExifRotationInPlace(File jpegFile) {
        try {
            ExifInterface exif = new ExifInterface(jpegFile.getAbsolutePath());
            int orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
            );
            if (orientation == ExifInterface.ORIENTATION_NORMAL
                    || orientation == ExifInterface.ORIENTATION_UNDEFINED) {
                return;
            }

            Bitmap decoded = BitmapFactory.decodeFile(jpegFile.getAbsolutePath());
            if (decoded == null) return;

            Bitmap rotated = ThumbnailGenerator.applyExifRotation(decoded, jpegFile.getAbsolutePath());
            if (rotated != decoded) {
                File tempFile = new File(jpegFile.getParentFile(), jpegFile.getName() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tempFile)) {
                    rotated.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out);
                    out.flush();
                }
                if (tempFile.exists() && tempFile.length() > 0L) {
                    //noinspection ResultOfMethodCallIgnored
                    jpegFile.delete();
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.renameTo(jpegFile);
                } else {
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                }
                rotated.recycle();
            }
            decoded.recycle();
        } catch (Throwable ignored) {
            // Keep original file intact; ThumbnailGenerator and ThumbnailLoader also handle EXIF.
        }
    }
}