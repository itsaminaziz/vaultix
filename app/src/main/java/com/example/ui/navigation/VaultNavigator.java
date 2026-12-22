package com.example.ui.navigation;

import android.view.View;
import androidx.annotation.Nullable;
import com.example.domain.model.MediaFilter;
import com.example.domain.model.ThemeMode;

public interface VaultNavigator {
    void onOnboardingCompleted();
    void onUnlocked();
    default void onUnlocked(@Nullable View rippleOrigin) {
        onUnlocked();
    }
    default void onDecoyUnlocked() {
        onUnlocked();
    }
    default void onDecoyUnlocked(@Nullable View rippleOrigin) {
        onDecoyUnlocked();
    }
    void openMediaPicker();
    void openViewer(String startItemId, MediaFilter filter);
    void openSettings();
    void openChangePin();
    void openUnlockCaptures();
    void navigateBack();
    void applyThemeMode(ThemeMode mode, @Nullable View anchorView);
    void setScreenBlur(boolean blur);

    default void applyThemeMode(ThemeMode mode) {
        applyThemeMode(mode, null);
    }

    default void setDockSuppressed(boolean suppressed) {}
}
