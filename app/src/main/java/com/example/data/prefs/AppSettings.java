package com.example.data.prefs;

import androidx.annotation.NonNull;
import com.example.domain.model.AutoLockTimeout;
import com.example.domain.model.ThemeMode;

public final class AppSettings {
    public final ThemeMode themeMode;
    public final boolean hapticFeedbackEnabled;
    public final boolean soundEffectsEnabled;
    public final AutoLockTimeout autoLockTimeout;
    public final boolean flagSecureEnabled;
    public final boolean captureOnFailedUnlock;
    public final boolean onboardingCompleted;

    public AppSettings(
            @NonNull ThemeMode themeMode,
            boolean hapticFeedbackEnabled,
            boolean soundEffectsEnabled,
            @NonNull AutoLockTimeout autoLockTimeout,
            boolean flagSecureEnabled,
            boolean captureOnFailedUnlock,
            boolean onboardingCompleted
    ) {
        this.themeMode = themeMode;
        this.hapticFeedbackEnabled = hapticFeedbackEnabled;
        this.soundEffectsEnabled = soundEffectsEnabled;
        this.autoLockTimeout = autoLockTimeout;
        this.flagSecureEnabled = flagSecureEnabled;
        this.captureOnFailedUnlock = captureOnFailedUnlock;
        this.onboardingCompleted = onboardingCompleted;
    }
}
