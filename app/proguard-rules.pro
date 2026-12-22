# Vaultix ProGuard / R8 Rules

# Keep Room entities, DAOs, and generated database classes
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keep class com.example.data.local.** { *; }

# Keep Coil components & video decoder
-keep class coil.** { *; }
-dontwarn coil.**

# Keep Media3 ExoPlayer and UI views
-keep class androidx.media3.ui.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-dontwarn androidx.media3.**

# Keep CameraX components
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# Keep DataStore preferences
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Preserve line numbers for stack traces without leaking source file names
-keepattributes LineNumberTable
-renamesourcefileattribute SourceFile
