package com.example;

import android.app.Application;
import com.example.di.AppContainer;
import com.example.util.SfxManager;

/**
 * Lightweight Application entry point keeping startup work minimal.
 */
public class VaultixApp extends Application {

    private AppContainer container;

    @Override
    public void onCreate() {
        super.onCreate();
        container = new AppContainer(this);
        SfxManager.warmUp(this);
    }

    public AppContainer getContainer() {
        return container;
    }
}
