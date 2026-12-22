package com.example.di;

import android.content.Context;
import com.example.data.camera.IntruderCaptureManager;
import com.example.data.local.VaultDatabase;
import com.example.data.media.DeviceMediaSource;
import com.example.data.media.MediaDeleter;
import com.example.data.media.MediaRestorer;
import com.example.data.prefs.SettingsRepository;
import com.example.data.repository.VaultRepository;
import com.example.data.security.AttemptTracker;
import com.example.data.security.PinHasher;
import com.example.data.security.PinRepository;
import com.example.data.storage.ThumbnailGenerator;
import com.example.data.storage.ThumbnailLoader;
import com.example.data.storage.VaultFileStore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manual dependency injection container. Heavy resources (Room DB, media loaders, camera manager)
 * are lazily initialized on first access so cold start to the lock screen stays instant.
 */
public class AppContainer {

    private final Context appContext;

    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "vaultix-io");
        t.setDaemon(true);
        return t;
    });

    private final ExecutorService cryptoExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vaultix-crypto");
        t.setDaemon(true);
        return t;
    });

    private volatile SettingsRepository settingsRepository;
    private volatile PinHasher pinHasher;
    private volatile PinRepository pinRepository;
    private volatile AttemptTracker attemptTracker;
    private volatile VaultDatabase database;
    private volatile VaultFileStore fileStore;
    private volatile ThumbnailGenerator thumbnailGenerator;
    private volatile ThumbnailLoader thumbnailLoader;
    private volatile DeviceMediaSource deviceMediaSource;
    private volatile MediaDeleter mediaDeleter;
    private volatile MediaRestorer mediaRestorer;
    private volatile VaultRepository vaultRepository;
    private volatile IntruderCaptureManager intruderCaptureManager;

    public AppContainer(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public ExecutorService getIoExecutor() {
        return ioExecutor;
    }

    public SettingsRepository getSettingsRepository() {
        if (settingsRepository == null) {
            synchronized (this) {
                if (settingsRepository == null) {
                    settingsRepository = new SettingsRepository(appContext);
                }
            }
        }
        return settingsRepository;
    }

    public PinHasher getPinHasher() {
        if (pinHasher == null) {
            synchronized (this) {
                if (pinHasher == null) {
                    pinHasher = new PinHasher();
                }
            }
        }
        return pinHasher;
    }

    public PinRepository getPinRepository() {
        if (pinRepository == null) {
            synchronized (this) {
                if (pinRepository == null) {
                    pinRepository = new PinRepository(appContext, getPinHasher(), cryptoExecutor);
                }
            }
        }
        return pinRepository;
    }

    public AttemptTracker getAttemptTracker() {
        if (attemptTracker == null) {
            synchronized (this) {
                if (attemptTracker == null) {
                    attemptTracker = new AttemptTracker(new AttemptTracker.PrefsStorage(appContext));
                }
            }
        }
        return attemptTracker;
    }

    public VaultDatabase getDatabase() {
        if (database == null) {
            synchronized (this) {
                if (database == null) {
                    database = VaultDatabase.build(appContext);
                }
            }
        }
        return database;
    }

    public VaultFileStore getFileStore() {
        if (fileStore == null) {
            synchronized (this) {
                if (fileStore == null) {
                    fileStore = new VaultFileStore(appContext);
                }
            }
        }
        return fileStore;
    }

    public ThumbnailGenerator getThumbnailGenerator() {
        if (thumbnailGenerator == null) {
            synchronized (this) {
                if (thumbnailGenerator == null) {
                    thumbnailGenerator = new ThumbnailGenerator(getFileStore());
                }
            }
        }
        return thumbnailGenerator;
    }

    public ThumbnailLoader getThumbnailLoader() {
        if (thumbnailLoader == null) {
            synchronized (this) {
                if (thumbnailLoader == null) {
                    thumbnailLoader = new ThumbnailLoader(appContext);
                }
            }
        }
        return thumbnailLoader;
    }

    public DeviceMediaSource getDeviceMediaSource() {
        if (deviceMediaSource == null) {
            synchronized (this) {
                if (deviceMediaSource == null) {
                    deviceMediaSource = new DeviceMediaSource(appContext.getContentResolver());
                }
            }
        }
        return deviceMediaSource;
    }

    public MediaDeleter getMediaDeleter() {
        if (mediaDeleter == null) {
            synchronized (this) {
                if (mediaDeleter == null) {
                    mediaDeleter = new MediaDeleter(appContext.getContentResolver());
                }
            }
        }
        return mediaDeleter;
    }

    public MediaRestorer getMediaRestorer() {
        if (mediaRestorer == null) {
            synchronized (this) {
                if (mediaRestorer == null) {
                    mediaRestorer = new MediaRestorer(appContext.getContentResolver());
                }
            }
        }
        return mediaRestorer;
    }

    public VaultRepository getVaultRepository() {
        if (vaultRepository == null) {
            synchronized (this) {
                if (vaultRepository == null) {
                    vaultRepository = new VaultRepository(
                            appContext.getContentResolver(),
                            () -> getDatabase().mediaDao(),
                            getFileStore(),
                            getThumbnailGenerator(),
                            getMediaRestorer(),
                            getThumbnailLoader(),
                            ioExecutor
                    );
                }
            }
        }
        return vaultRepository;
    }

    public IntruderCaptureManager getIntruderCaptureManager() {
        if (intruderCaptureManager == null) {
            synchronized (this) {
                if (intruderCaptureManager == null) {
                    intruderCaptureManager = new IntruderCaptureManager(
                            appContext,
                            () -> getDatabase().mediaDao(),
                            getFileStore(),
                            getThumbnailGenerator()
                    );
                }
            }
        }
        return intruderCaptureManager;
    }
}
