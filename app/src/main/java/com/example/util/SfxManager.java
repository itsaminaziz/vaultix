package com.example.util;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import androidx.annotation.Nullable;
import androidx.annotation.RawRes;
import com.example.di.AppContainer;
import com.example.R;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Zero-latency sound effects manager preloading {@code Success.MP3} ({@code R.raw.sfx_success})
 * and {@code Delete.MP3} ({@code R.raw.sfx_delete}) into RAM via {@link SoundPool}, with an
 * automatic async {@link MediaPlayer} fallback if triggered during the first few milliseconds
 * of cold process boot before {@link SoundPool} finishes decoding.
 */
public final class SfxManager {

    private static final Logger LOGGER = Logger.getLogger(SfxManager.class.getName());
    private static volatile SfxManager instance;

    private final Context appContext;
    private final SoundPool soundPool;
    private volatile int successSoundId;
    private volatile int deleteSoundId;
    private volatile boolean successLoaded = false;
    private volatile boolean deleteLoaded = false;

    private final ExecutorService fallbackExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vaultix-sfx");
        t.setDaemon(true);
        return t;
    });

    private SfxManager(Context context) {
        this.appContext = context.getApplicationContext();

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();

        this.soundPool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(audioAttributes)
                .build();

        this.soundPool.setOnLoadCompleteListener((pool, sampleId, status) -> {
            if (status == 0) {
                if (sampleId == successSoundId) {
                    successLoaded = true;
                } else if (sampleId == deleteSoundId) {
                    deleteLoaded = true;
                }
            }
        });

        this.successSoundId = soundPool.load(appContext, R.raw.sfx_success, 1);
        this.deleteSoundId = soundPool.load(appContext, R.raw.sfx_delete, 1);
    }

    public static void warmUp(@Nullable Context context) {
        if (context == null) return;
        getInstance(context);
    }

    private static SfxManager getInstance(Context context) {
        if (instance == null) {
            synchronized (SfxManager.class) {
                if (instance == null) {
                    instance = new SfxManager(context);
                }
            }
        }
        return instance;
    }

    /** Plays {@code Success.MP3} immediately with zero UI-thread blocking. */
    public static void playSuccess(@Nullable Context context) {
        if (context == null) return;
        AppContainer container = ((com.example.VaultixApp) context.getApplicationContext()).getContainer();
        if (!container.getSettingsRepository().isSoundEffectsEnabled()) return;
        getInstance(context).playInternal(true);
    }

    /** Plays {@code Delete.MP3} immediately with zero UI-thread blocking. */
    public static void playDelete(@Nullable Context context) {
        if (context == null) return;
        AppContainer container = ((com.example.VaultixApp) context.getApplicationContext()).getContainer();
        if (!container.getSettingsRepository().isSoundEffectsEnabled()) return;
        getInstance(context).playInternal(false);
    }

    private void playInternal(boolean isSuccess) {
        boolean ready = isSuccess ? successLoaded : deleteLoaded;
        int sampleId = isSuccess ? successSoundId : deleteSoundId;
        @RawRes int rawRes = isSuccess ? R.raw.sfx_success : R.raw.sfx_delete;

        if (ready && sampleId != 0) {
            int streamId = soundPool.play(sampleId, 1.0f, 1.0f, 1, 0, 1.0f);
            if (streamId != 0) {
                return;
            }
        }

        fallbackExecutor.execute(() -> {
            try {
                MediaPlayer mp = MediaPlayer.create(appContext, rawRes);
                if (mp != null) {
                    mp.setOnCompletionListener(MediaPlayer::release);
                    mp.setOnErrorListener((player, what, extra) -> {
                        player.release();
                        return true;
                    });
                    mp.start();
                }
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Fallback SFX playback failed", e);
            }
        });
    }
}
