package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AddCommandTest extends BaseJVaultTest {

    @Test
    void testStagesUnicodePathsSpacesNestedDirsAndDeletions() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        IndexManager indexManager = new IndexManager(repo);

        Files.createDirectories(tempDir.resolve("dir/sub"));
        Files.writeString(tempDir.resolve("dir/sub/file with spaces.txt"), "content\n");
        Files.writeString(tempDir.resolve("నమస్తే.java"), "class Greeting {}\n");

        new AddCommand().execute(List.of("."));
        assertTrue(indexManager.load().containsKey("dir/sub/file with spaces.txt"));
        assertTrue(indexManager.load().containsKey("నమస్తే.java"));

        // Stage deletion via rm and verify removal
        new RmCommand().execute(List.of("dir/sub/file with spaces.txt"));
        assertFalse(indexManager.load().containsKey("dir/sub/file with spaces.txt"));
        assertFalse(Files.exists(tempDir.resolve("dir/sub/file with spaces.txt")));
    }

    @Test
    void testRejectsMissingFilesAndSymbolicLinks() throws Exception {
        new InitCommand().execute();
        CommandOutput missing = captureOutput(() -> new AddCommand().execute(List.of("nonexistent.txt")));
        assertTrue(missing.stderr().contains("did not match any files"));

        Path real = tempDir.resolve("real.txt");
        Path link = tempDir.resolve("link.txt");
        Files.writeString(real, "real\n");
        try {
            Files.createSymbolicLink(link, real);
        } catch (Exception e) {
            Assumptions.assumeTrue(false, "Symlinks require elevated privileges on this OS");
            return;
        }

        CommandOutput symlinkOut = captureOutput(() -> new AddCommand().execute(List.of("link.txt")));
        assertTrue(symlinkOut.stderr().contains("symbolic links are not supported"));
    }
}