package com.example.util;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.ContextCompat;

public final class PermissionHelper {

    public enum MediaAccessLevel {
        NONE,
        PARTIAL,
        FULL
    }

    private PermissionHelper() {}

    public static boolean hasCameraPermission(Context context) {
        return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Returns the runtime media permissions needed for the current API level:
     * - API 34+: READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED
     * - API 33:  READ_MEDIA_IMAGES, READ_MEDIA_VIDEO
     * - API 29-32: READ_EXTERNAL_STORAGE
     * - API 26-28: READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE
     */
    public static String[] requiredMediaPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return new String[] {
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            };
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return new String[] {
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO
            };
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return new String[] {
                    Manifest.permission.READ_EXTERNAL_STORAGE
            };
        } else {
            return new String[] {
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            };
        }
    }

    public static MediaAccessLevel getMediaAccessLevel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            boolean hasImages = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES);
            boolean hasVideos = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO);
            boolean hasPartial = isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
            if (hasImages || hasVideos) {
                return MediaAccessLevel.FULL;
            }
            return hasPartial ? MediaAccessLevel.PARTIAL : MediaAccessLevel.NONE;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            boolean hasImages = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES);
            boolean hasVideos = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO);
            return (hasImages || hasVideos) ? MediaAccessLevel.FULL : MediaAccessLevel.NONE;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
                    ? MediaAccessLevel.FULL
                    : MediaAccessLevel.NONE;
        } else {
            boolean read = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE);
            boolean write = isGranted(context, Manifest.permission.WRITE_EXTERNAL_STORAGE);
            return (read && write) ? MediaAccessLevel.FULL : MediaAccessLevel.NONE;
        }
    }

    public static void openAppSettings(Context context) {
        Intent intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.getPackageName(), null)
        );
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    private static boolean isGranted(Context context, String permission) {
        return ContextCompat.checkSelfPermission(context, permission)
                == PackageManager.PERMISSION_GRANTED;
    }
}
