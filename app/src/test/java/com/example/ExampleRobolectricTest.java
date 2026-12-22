package com.example;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import com.example.data.local.IntruderCaptureEntity;
import com.example.data.local.VaultDatabase;
import com.example.data.storage.VaultFileStore;
import com.example.domain.model.IntruderCapture;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35})
public class ExampleRobolectricTest {

    @Test
    public void appNameMatchesVaultix() {
        Context context = ApplicationProvider.getApplicationContext();
        assertEquals("Vaultix", context.getString(R.string.app_name));
    }

    @Test
    public void intruderCapturePersistsAndValidatesPhotoFile() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        VaultFileStore fileStore = new VaultFileStore(context);
        File photoFile = fileStore.createIntruderPhotoFile("test-capture-1");
        try (FileOutputStream out = new FileOutputStream(photoFile)) {
            out.write(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9});
        }

        VaultDatabase db = Room.inMemoryDatabaseBuilder(context, VaultDatabase.class)
                .allowMainThreadQueries()
                .build();
        try {
            db.mediaDao().insertCapture(new IntruderCaptureEntity(
                    "test-capture-1",
                    photoFile.getAbsolutePath(),
                    "",
                    1_700_000_000_000L,
                    2,
                    false
            ));
            db.mediaDao().insertCapture(new IntruderCaptureEntity(
                    "test-capture-no-photo",
                    "",
                    "",
                    1_700_000_005_000L,
                    3,
                    false
            ));

            List<IntruderCaptureEntity> saved = db.mediaDao().getAllCapturesSnapshot();
            assertEquals(2, saved.size());

            IntruderCapture withPhoto = null;
            IntruderCapture withoutPhoto = null;
            for (IntruderCaptureEntity entity : saved) {
                IntruderCapture domain = entity.toDomain();
                if ("test-capture-1".equals(domain.id)) {
                    withPhoto = domain;
                } else if ("test-capture-no-photo".equals(domain.id)) {
                    withoutPhoto = domain;
                }
            }
            assertTrue(withPhoto != null && withPhoto.hasPhoto());
            assertTrue(withoutPhoto != null && !withoutPhoto.hasPhoto());

            fileStore.deleteFileSafely(photoFile.getAbsolutePath());
            assertFalse(withPhoto.hasPhoto());
        } finally {
            db.close();
        }
    }
}
