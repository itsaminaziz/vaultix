package com.example.ui.navigation;

/**
 * Implemented by screens that can re-apply theme colors and glass drawables directly to their live
 * View hierarchy in sub-millisecond time without detaching/re-inflating the Fragment.
 */
public interface InPlaceThemeRefreshable {
    void onThemeUpdatedInPlace();
}
