package com.example.data.local;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;
import com.example.domain.model.IntruderCapture;

@Entity(tableName = "intruder_captures")
public class IntruderCaptureEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "id")
    public String id;

    @NonNull
    @ColumnInfo(name = "file_path")
    public String filePath;

    @NonNull
    @ColumnInfo(name = "thumbnail_path")
    public String thumbnailPath;

    @ColumnInfo(name = "timestamp_epoch_ms")
    public long timestampEpochMs;

    @ColumnInfo(name = "attempt_number")
    public int attemptNumber;

    @ColumnInfo(name = "is_seen")
    public boolean isSeen;

    public IntruderCaptureEntity(
            @NonNull String id,
            @NonNull String filePath,
            @NonNull String thumbnailPath,
            long timestampEpochMs,
            int attemptNumber,
            boolean isSeen
    ) {
        this.id = id;
        this.filePath = filePath;
        this.thumbnailPath = thumbnailPath;
        this.timestampEpochMs = timestampEpochMs;
        this.attemptNumber = attemptNumber;
        this.isSeen = isSeen;
    }

    public IntruderCapture toDomain() {
        return new IntruderCapture(
                id,
                filePath,
                thumbnailPath,
                timestampEpochMs,
                attemptNumber,
                isSeen
        );
    }
}
