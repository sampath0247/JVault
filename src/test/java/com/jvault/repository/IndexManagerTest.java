package com.jvault.repository;

import com.jvault.BaseJVaultTest;
import com.jvault.commands.InitCommand;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class IndexManagerTest extends BaseJVaultTest {

    @Test
    void testStageUnstageAndAtomicSaveLeaveNoTempFiles() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        IndexManager indexManager = new IndexManager(repo);

        String hash = "a".repeat(64);
        indexManager.stageFile("src/App.java", hash);
        indexManager.stageFile("నమస్తే/file with spaces.txt", hash);

        Map<String, String> loaded = indexManager.load();
        assertEquals(hash, loaded.get("src/App.java"));
        assertEquals(hash, loaded.get("నమస్తే/file with spaces.txt"));

        indexManager.unstageFile("src/App.java");
        assertFalse(indexManager.load().containsKey("src/App.java"));

        try (var walk = Files.walk(repo.getJvaultDir())) {
            assertFalse(walk.anyMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    void testCorruptIndexJsonThrowsException() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        Files.writeString(repo.getIndexFile(), "{not-valid-json");

        IndexManager indexManager = new IndexManager(repo);
        assertThrows(IOException.class, indexManager::load);
    }
}