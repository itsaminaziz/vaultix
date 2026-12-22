package com.example.data.local;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.domain.model.MediaType;
import java.util.List;

@Dao
public interface MediaDao {

    @Query("SELECT * FROM vault_media ORDER BY added_at_epoch_ms DESC")
    LiveData<List<MediaItemEntity>> observeAll();

    @Query("SELECT * FROM vault_media WHERE media_type = :type ORDER BY added_at_epoch_ms DESC")
    LiveData<List<MediaItemEntity>> observeByType(MediaType type);

    @Query("SELECT * FROM vault_media WHERE id IN (:ids)")
    List<MediaItemEntity> getByIds(List<String> ids);

    @Query("SELECT * FROM vault_media")
    List<MediaItemEntity> getAllSnapshot();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(MediaItemEntity item);

    @Query("DELETE FROM vault_media WHERE id IN (:ids)")
    void deleteByIds(List<String> ids);

    @Query("DELETE FROM vault_media")
    void deleteAll();

    // Intruder Captures

    @Query("SELECT * FROM intruder_captures ORDER BY timestamp_epoch_ms DESC")
    LiveData<List<IntruderCaptureEntity>> observeAllCaptures();

    @Query("SELECT COUNT(*) FROM intruder_captures WHERE is_seen = 0")
    LiveData<Integer> observeUnseenCaptureCount();

    @Query("SELECT * FROM intruder_captures")
    List<IntruderCaptureEntity> getAllCapturesSnapshot();

    @Query("SELECT * FROM intruder_captures WHERE id IN (:ids)")
    List<IntruderCaptureEntity> getCapturesByIds(List<String> ids);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertCapture(IntruderCaptureEntity capture);

    @Query("UPDATE intruder_captures SET is_seen = 1 WHERE is_seen = 0")
    void markAllCapturesSeen();

    @Query("DELETE FROM intruder_captures WHERE id IN (:ids)")
    void deleteCapturesByIds(List<String> ids);

    @Query("DELETE FROM intruder_captures")
    void deleteAllCaptures();
}
