package com.example.data.local;

import androidx.room.TypeConverter;
import com.example.domain.model.MediaType;

public final class Converters {

    @TypeConverter
    public static String fromMediaType(MediaType type) {
        return type == null ? MediaType.PHOTO.name() : type.name();
    }

    @TypeConverter
    public static MediaType toMediaType(String value) {
        if (value == null) return MediaType.PHOTO;
        try {
            return MediaType.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return MediaType.PHOTO;
        }
    }
}
