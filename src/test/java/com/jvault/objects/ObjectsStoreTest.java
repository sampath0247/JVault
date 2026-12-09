package com.jvault.objects;

import com.jvault.BaseJVaultTest;
import com.jvault.commands.InitCommand;
import com.jvault.repository.Repository;
import com.jvault.util.HashUtils;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ObjectStoreTest extends BaseJVaultTest {

    @Test
    void testBlobRoundTripDeduplicationAndCorruptDetection() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        ObjectStore store = new ObjectStore(repo);

        byte[] content = "hello world".getBytes(StandardCharsets.UTF_8);
        String h1 = store.writeBlob(new Blob(content));
        String h2 = store.writeBlob(new Blob(content));
        assertEquals(h1, h2);
        assertArrayEquals(content, store.readBlob(h1).getContent());

        // Reject malformed or missing hashes
        assertThrows(IllegalArgumentException.class, () -> store.readBlob("Z".repeat(64)));
        assertThrows(IllegalArgumentException.class, () -> store.readBlob("1234"));
        assertThrows(IOException.class, () -> store.readBlob("0".repeat(64)));

        // Corrupt stored object bytes on disk -> must fail hash integrity check
        Path storedPath = repo.getObjectsDir().resolve(h1.substring(0, 2)).resolve(h1.substring(2));
        Files.writeString(storedPath, "tampered-data");
        assertThrows(IOException.class, () -> store.readBlob(h1));
    }

    @Test
    void testHashValidationHelper() {
        assertTrue(HashUtils.isValidSha256("0123456789abcdef".repeat(4)));
        assertFalse(HashUtils.isValidSha256("0123456789ABCDEF".repeat(4)));
        assertFalse(HashUtils.isValidSha256(null));
    }
}