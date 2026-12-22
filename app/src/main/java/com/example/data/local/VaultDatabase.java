package com.example.data.local;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

@Database(
        entities = {MediaItemEntity.class, IntruderCaptureEntity.class},
        version = 1,
        exportSchema = false
)
@TypeConverters({Converters.class})
public abstract class VaultDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "vaultix_locker.db";

    public abstract MediaDao mediaDao();

    public static VaultDatabase build(Context context) {
        return Room.databaseBuilder(
                        context.getApplicationContext(),
                        VaultDatabase.class,
                        DATABASE_NAME
                )
                .fallbackToDestructiveMigration(false)
                .build();
    }
}
