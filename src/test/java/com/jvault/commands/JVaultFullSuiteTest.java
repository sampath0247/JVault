package com.jvault.commands;

import com.jvault.diff.DiffEngine;
import com.jvault.objects.*;
import com.jvault.refs.RefManager;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;
import com.jvault.util.HashUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JVaultFullSuiteTest {

    private String originalUserDir;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        originalUserDir = System.getProperty("user.dir");
        System.setProperty("user.dir", tempDir.toString());
    }

    @AfterEach
    void tearDown() {
        System.setProperty("user.dir", originalUserDir);
    }

    @Test
    void testHashingAndBlobRoundTrip() throws Exception {
        byte[] data = "Hello JVault".getBytes(StandardCharsets.UTF_8);
        assertEquals(HashUtils.sha256(data), HashUtils.sha256(data));

        new InitCommand().execute();
        ObjectStore store = new ObjectStore(Repository.current());

        Blob original = new Blob(data);
        String hash = store.writeBlob(original);
        Blob restored = store.readBlob(hash);

        assertArrayEquals(data, restored.getContent());
        assertThrows(Exception.class, () -> store.readBlob("0".repeat(64)));
    }

    @Test
    void testInitCreatesStructureAndDoesNotOverwrite() throws Exception {
        new InitCommand().execute();
        Path jvault = tempDir.resolve(".jvault");

        assertTrue(Files.isDirectory(jvault.resolve("objects")));
        assertTrue(Files.isDirectory(jvault.resolve("refs/heads")));
        assertEquals("ref: refs/heads/main", Files.readString(jvault.resolve("HEAD")).trim());

        Files.writeString(jvault.resolve("index"), "keep-me");
        new InitCommand().execute();
        assertEquals("keep-me", Files.readString(jvault.resolve("index")));
    }

    @Test
    void testAddCommitLogBranchCheckoutAndDiff() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        IndexManager indexManager = new IndexManager(repo);
        RefManager refManager = new RefManager(repo);
        ObjectStore store = new ObjectStore(repo);

        // 1. Add & Commit v1
        Files.writeString(tempDir.resolve("Main.java"), "line1\nline2\n");
        new AddCommand().execute(List.of("Main.java"));
        assertTrue(indexManager.load().containsKey("Main.java"));

        new CommitCommand().execute("Initial commit");
        String commit1 = refManager.getHeadCommitHash();
        assertNotNull(commit1);

        // Reject duplicate commit when nothing changed
        new CommitCommand().execute("Duplicate commit");
        assertEquals(commit1, refManager.getHeadCommitHash());

        // 2. Branch creation
        new BranchCommand().execute("feature");
        assertTrue(refManager.branchExists("feature"));
        assertEquals(commit1, refManager.getBranchCommitHash("feature"));

        // 3. Modify & Commit v2 on main
        Files.writeString(tempDir.resolve("Main.java"), "line1\nline2_modified\nline3_added\n");
        new AddCommand().execute(List.of("Main.java"));
        new CommitCommand().execute("Second commit");
        String commit2 = refManager.getHeadCommitHash();
        assertNotEquals(commit1, commit2);
        assertEquals(commit1, store.readCommit(commit2).getParentHash());

        // 4. Diff engine verification
        DiffEngine diffEngine = new DiffEngine();
        List<String> diffLines = diffEngine.diff(
                "line1\nline2\n".getBytes(StandardCharsets.UTF_8),
                "line1\nline2_modified\nline3_added\n".getBytes(StandardCharsets.UTF_8)
        );
        assertTrue(diffLines.contains("- line2"));
        assertTrue(diffLines.contains("+ line2_modified"));
        assertTrue(diffLines.contains("+ line3_added"));

        // 5. Safety check: block checkout when uncommitted changes exist
        Files.writeString(tempDir.resolve("Main.java"), "dirty_uncommitted_edit\n");
        new CheckoutCommand().execute("feature");
        assertEquals("main", refManager.getCurrentBranchName());

        // 6. Clean checkout to feature restores v1 snapshot
        Files.writeString(tempDir.resolve("Main.java"), "line1\nline2_modified\nline3_added\n");
        new CheckoutCommand().execute("feature");
        assertEquals("feature", refManager.getCurrentBranchName());
        assertEquals("line1\nline2\n", Files.readString(tempDir.resolve("Main.java")));
    }
}