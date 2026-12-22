package com.example;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.example.data.storage.VaultFileStore;
import com.example.domain.exception.VaultStorageException;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Unit tests for {@link VaultFileStore#copyStreamVerified} verifying atomic byte-count
 * validation and {@link VaultStorageException} handling.
 */
public class VaultFileStoreStreamTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void copyStreamVerified_validPayload_writesExactBytes() throws Exception {
        byte[] payload = "vaultix-private-media-bytes".getBytes(StandardCharsets.UTF_8);
        File target = new File(tempFolder.getRoot(), "sample.bin");

        long copied = VaultFileStore.copyStreamVerified(new ByteArrayInputStream(payload), target);
        assertEquals(payload.length, copied);
        assertTrue(target.exists());
        assertEquals(payload.length, target.length());
    }

    @Test
    public void copyStreamVerified_emptyStream_deletesTargetAndThrowsVaultStorageException() throws Exception {
        File target = new File(tempFolder.getRoot(), "empty.bin");
        assertThrows(
                VaultStorageException.class,
                () -> VaultFileStore.copyStreamVerified(new ByteArrayInputStream(new byte[0]), target)
        );
        assertFalse(target.exists());
    }

    @Test
    public void copyStreamVerified_nullInputs_throwsVaultStorageException() throws Exception {
        File target = new File(tempFolder.getRoot(), "null.bin");
        assertThrows(VaultStorageException.class, () -> VaultFileStore.copyStreamVerified(null, target));
        assertThrows(
                VaultStorageException.class,
                () -> VaultFileStore.copyStreamVerified(new ByteArrayInputStream(new byte[] {1}), null)
        );
    }
}
