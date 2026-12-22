package com.example.data.prefs;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.domain.model.AutoLockTimeout;
import com.example.domain.model.ThemeMode;

/**
 * Persists Vaultix app preferences locally in private SharedPreferences and exposes reactive
 * {@link LiveData} updates plus lock-free cached haptic state for zero-allocation touch feedback.
 */
public class SettingsRepository {

    private static final String PREFS_NAME = "vaultix_settings_prefs";
    private static final String KEY_THEME_MODE = "theme_mode";
    private static final String KEY_HAPTIC_FEEDBACK = "haptic_feedback_enabled";
    private static final String KEY_SOUND_EFFECTS = "sound_effects_enabled";
    private static final String KEY_AUTO_LOCK_TIMEOUT = "auto_lock_timeout";
    private static final String KEY_FLAG_SECURE = "flag_secure_enabled";
    private static final String KEY_CAPTURE_ON_FAILED_UNLOCK = "capture_on_failed_unlock";
    private static final String KEY_ONBOARDING_COMPLETED = "onboarding_completed";

    private final SharedPreferences prefs;
    private final MutableLiveData<AppSettings> settingsLiveData = new MutableLiveData<>();
    private volatile boolean cachedHapticEnabled;
    private volatile boolean cachedSoundEnabled;

    public SettingsRepository(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        AppSettings initial = readSnapshot();
        this.cachedHapticEnabled = initial.hapticFeedbackEnabled;
        this.cachedSoundEnabled = initial.soundEffectsEnabled;
        this.settingsLiveData.setValue(initial);
    }

    public LiveData<AppSettings> observeSettings() {
        return settingsLiveData;
    }

    public boolean isHapticFeedbackEnabled() {
        return cachedHapticEnabled;
    }

    public boolean isSoundEffectsEnabled() {
        return cachedSoundEnabled;
    }

    public AppSettings readSnapshot() {
        ThemeMode themeMode = parseThemeMode(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name()));
        boolean hapticEnabled = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true);
        boolean soundEnabled = prefs.getBoolean(KEY_SOUND_EFFECTS, true);
        AutoLockTimeout timeout = parseAutoLockTimeout(
                prefs.getString(KEY_AUTO_LOCK_TIMEOUT, AutoLockTimeout.IMMEDIATELY.name())
        );
        boolean flagSecure = prefs.getBoolean(KEY_FLAG_SECURE, true);
        boolean captureEnabled = prefs.getBoolean(KEY_CAPTURE_ON_FAILED_UNLOCK, true);
        boolean onboardingDone = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false);
        cachedHapticEnabled = hapticEnabled;
        cachedSoundEnabled = soundEnabled;
        return new AppSettings(themeMode, hapticEnabled, soundEnabled, timeout, flagSecure, captureEnabled, onboardingDone);
    }

    public void setThemeMode(ThemeMode mode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name()).apply();
        publish();
    }

    public void setHapticFeedbackEnabled(boolean enabled) {
        cachedHapticEnabled = enabled;
        prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, enabled).apply();
        publish();
    }

    public void setSoundEffectsEnabled(boolean enabled) {
        cachedSoundEnabled = enabled;
        prefs.edit().putBoolean(KEY_SOUND_EFFECTS, enabled).apply();
        publish();
    }

    public void setAutoLockTimeout(AutoLockTimeout timeout) {
        prefs.edit().putString(KEY_AUTO_LOCK_TIMEOUT, timeout.name()).apply();
        publish();
    }

    public void setFlagSecureEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_FLAG_SECURE, enabled).apply();
        publish();
    }

    public void setCaptureOnFailedUnlock(boolean enabled) {
        prefs.edit().putBoolean(KEY_CAPTURE_ON_FAILED_UNLOCK, enabled).apply();
        publish();
    }

    public void setOnboardingCompleted(boolean completed) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply();
        publish();
    }

    private void publish() {
        AppSettings snapshot = readSnapshot();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            settingsLiveData.setValue(snapshot);
        } else {
            settingsLiveData.postValue(snapshot);
        }
    }

    private static ThemeMode parseThemeMode(String raw) {
        if (raw == null) return ThemeMode.SYSTEM;
        try {
            return ThemeMode.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return ThemeMode.SYSTEM;
        }
    }

    private static AutoLockTimeout parseAutoLockTimeout(String raw) {
        if (raw == null) return AutoLockTimeout.IMMEDIATELY;
        try {
            return AutoLockTimeout.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return AutoLockTimeout.IMMEDIATELY;
        }
    }
}
