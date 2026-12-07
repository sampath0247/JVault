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
    @Test
    void testDetachedHeadLogStatusAndCommit() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        // 1. Make two commits on main
        Files.writeString(tempDir.resolve("App.java"), "v1\n");
        new AddCommand().execute(List.of("App.java"));
        new CommitCommand().execute("First commit");
        String commit1 = refManager.getHeadCommitHash();

        Files.writeString(tempDir.resolve("App.java"), "v2\n");
        new AddCommand().execute(List.of("App.java"));
        new CommitCommand().execute("Second commit");
        String commit2 = refManager.getHeadCommitHash();

        // 2. Checkout using the first commit hash (detached HEAD)
        new CheckoutCommand().execute(commit1);
        assertNull(refManager.getCurrentBranchName());
        assertEquals(commit1, repo.getHeadCommitHash());

        // 3. Verify log starts from commit1 and status compares against commit1 (clean tree)
        java.io.ByteArrayOutputStream outBuffer = new java.io.ByteArrayOutputStream();
        java.io.PrintStream originalOut = System.out;
        try {
            System.setOut(new java.io.PrintStream(outBuffer));
            new LogCommand().execute();
            String logOutput = outBuffer.toString();
            assertTrue(logOutput.contains(commit1));
            assertFalse(logOutput.contains(commit2));

            outBuffer.reset();
            new StatusCommand().execute();
            String statusOutput = outBuffer.toString();
            assertTrue(statusOutput.contains("Nothing to commit, working tree clean"));
        } finally {
            System.setOut(originalOut);
        }

        // 4. Make a detached commit and verify HEAD advances without changing main
        Files.writeString(tempDir.resolve("App.java"), "v3_detached\n");
        new AddCommand().execute(List.of("App.java"));
        new CommitCommand().execute("Detached commit");

        String commit3 = repo.getHeadCommitHash();
        assertNotEquals(commit1, commit3);
        assertNotEquals(commit2, commit3);
        assertEquals(commit2, refManager.getBranchCommitHash("main"));
    }
    @Test
    void testRmStagesDeletionAndCheckoutRestoresFile() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        // 1. Create and commit keep.txt and note.txt
        Files.writeString(tempDir.resolve("keep.txt"), "keep\n");
        Files.writeString(tempDir.resolve("note.txt"), "hello\n");
        new AddCommand().execute(List.of("keep.txt", "note.txt"));
        new CommitCommand().execute("Add note");
        String commitWithNote = refManager.getHeadCommitHash();

        // 2. Remove note.txt via jvault rm and commit deletion
        new RmCommand().execute(List.of("note.txt"));
        assertFalse(Files.exists(tempDir.resolve("note.txt")));

        new CommitCommand().execute("Remove note");
        String commitWithoutNote = refManager.getHeadCommitHash();
        assertNotEquals(commitWithNote, commitWithoutNote);

        // 3. Checkout between both commits verifies note.txt restores and removes cleanly
        new CheckoutCommand().execute(commitWithNote);
        assertTrue(Files.exists(tempDir.resolve("note.txt")));
        assertEquals("hello\n", Files.readString(tempDir.resolve("note.txt")));

        new CheckoutCommand().execute(commitWithoutNote);
        assertFalse(Files.exists(tempDir.resolve("note.txt")));
        assertTrue(Files.exists(tempDir.resolve("keep.txt")));
    }
    @Test
    void testCheckoutBlocksFileDirectoryAndUntrackedConflictsAtomically() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        // Commit 1: has file 'docs'
        Files.writeString(tempDir.resolve("docs"), "docs-as-file\n");
        new AddCommand().execute(List.of("docs"));
        new CommitCommand().execute("Docs as file");
        String commitFile = refManager.getHeadCommitHash();

        // Commit 2: removes file 'docs' and creates directory 'docs/guide.md'
        new RmCommand().execute(List.of("docs"));
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("docs/guide.md"), "guide\n");
        new AddCommand().execute(List.of("docs/guide.md"));
        new CommitCommand().execute("Docs as directory");
        String commitDir = refManager.getHeadCommitHash();

        // Case A: Untracked file at target path blocks checkout and leaves HEAD unchanged
        new CheckoutCommand().execute(commitFile);
        assertEquals(commitFile, refManager.getHeadCommitHash());
        Files.createDirectories(tempDir.resolve("docs_untracked_test"));
        Files.writeString(tempDir.resolve("docs_untracked_test/info.txt"), "untracked\n");
        // Put an untracked file 'docs_blocker' where target has directory 'docs' -> test file/dir conflict:
        // Switch to commitDir, create untracked directory 'docs' after removing tracked 'docs/guide.md' is blocked,
        // so test untracked file 'docs' while on a third commit without 'docs':
        new RmCommand().execute(List.of("docs"));
        new CommitCommand().execute("Remove docs");
        String commitEmpty = refManager.getHeadCommitHash();

        // Untracked file 'docs' conflicts with commitDir ('docs/guide.md') AND commitFile ('docs')
        Files.writeString(tempDir.resolve("docs"), "untracked-local-file\n");
        new CheckoutCommand().execute(commitDir);
        assertEquals(commitEmpty, refManager.getHeadCommitHash());
        assertEquals("untracked-local-file\n", Files.readString(tempDir.resolve("docs")));

        new CheckoutCommand().execute(commitFile);
        assertEquals(commitEmpty, refManager.getHeadCommitHash());
        assertEquals("untracked-local-file\n", Files.readString(tempDir.resolve("docs")));
        // Case B: Untracked directory 'docs/' conflicts with commitFile (which wants file 'docs')
        Files.delete(tempDir.resolve("docs"));
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("docs/untracked.txt"), "keep-me\n");

        new CheckoutCommand().execute(commitFile);
        assertEquals(commitEmpty, refManager.getHeadCommitHash());
        assertTrue(Files.isDirectory(tempDir.resolve("docs")));
        assertTrue(Files.exists(tempDir.resolve("docs/untracked.txt")));
    }
    @Test
    void testPreventsPathEscapingInBranchesTreesAndCheckout() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        Files.writeString(tempDir.resolve("Main.java"), "class Main {}\n");
        new AddCommand().execute(List.of("Main.java"));
        new CommitCommand().execute("Initial");

        // 1. Reject traversal, spaces, leading/trailing slashes, and invalid branch names
        assertThrows(IllegalArgumentException.class, () -> refManager.createBranch("../escape"));
        assertThrows(IllegalArgumentException.class, () -> refManager.createBranch("sub/./branch"));
        assertThrows(IllegalArgumentException.class, () -> refManager.createBranch("/leading"));
        assertThrows(IllegalArgumentException.class, () -> refManager.createBranch("trailing/"));
        assertThrows(IllegalArgumentException.class, () -> refManager.createBranch("bad name"));
        assertThrows(IllegalArgumentException.class, () -> refManager.createBranch("bad\\name"));

        // 2. Reject "." and ".." in TreeEntry names
        String dummyHash = "a".repeat(64);
        assertThrows(IllegalArgumentException.class, () -> new TreeEntry(TreeEntry.Type.BLOB, ".", dummyHash));
        assertThrows(IllegalArgumentException.class, () -> new TreeEntry(TreeEntry.Type.BLOB, "..", dummyHash));
        assertThrows(IllegalArgumentException.class, () -> new TreeEntry(TreeEntry.Type.BLOB, "../evil.txt", dummyHash));
    }
    @Test
    void testRejectsSymbolicLinksSafely() throws Exception {
        new InitCommand().execute();
        Path targetFile = tempDir.resolve("real.txt");
        Files.writeString(targetFile, "real content\n");

        Path linkPath = tempDir.resolve("link.txt");
        try {
            Files.createSymbolicLink(linkPath, targetFile);
        } catch (UnsupportedOperationException | java.nio.file.FileSystemException e) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "Symlink creation requires elevated privileges on this OS");
            return;
        }

        new AddCommand().execute(List.of("link.txt"));
        IndexManager indexManager = new IndexManager(Repository.current());
        assertFalse(indexManager.load().containsKey("link.txt"));
    }
    @Test
    void testAtomicWritesLeaveNoTempFiles() throws Exception {
        new InitCommand().execute();
        Files.writeString(tempDir.resolve("Test.java"), "class Test {}\n");
        new AddCommand().execute(List.of("Test.java"));
        new CommitCommand().execute("Atomic write check");

        try (var walk = Files.walk(tempDir.resolve(".jvault"))) {
            boolean hasTempFiles = walk.anyMatch(p -> p.getFileName().toString().endsWith(".tmp"));
            assertFalse(hasTempFiles, "No leftover .tmp files should remain in .jvault");
        }
    }
    @Test
    void testConsistentSha256ValidationRejectsMalformedHashes() throws Exception {
        new InitCommand().execute();
        ObjectStore store = new ObjectStore(Repository.current());

        // Reject uppercase, non-hex 64-char strings, and wrong lengths
        assertFalse(HashUtils.isValidSha256("A".repeat(64)));
        assertFalse(HashUtils.isValidSha256("z".repeat(64)));
        assertFalse(HashUtils.isValidSha256("a".repeat(63)));
        assertTrue(HashUtils.isValidSha256("0123456789abcdef".repeat(4)));

        assertThrows(IllegalArgumentException.class, () -> store.readBlob("z".repeat(64)));
        assertThrows(IllegalArgumentException.class, () -> store.readTree("A".repeat(64)));
        assertThrows(IllegalArgumentException.class, () -> store.readCommit("1234"));
    }
    @Test
    void testDiffEdgeCasesEmptyCrlfUnicodeBinaryAndLargeInput() {
        DiffEngine engine = new DiffEngine();

        // 1. Empty files
        assertTrue(engine.diff(new byte[0], new byte[0]).isEmpty());
        assertEquals(List.of("+ hello"), engine.diff(new byte[0], "hello\n".getBytes(StandardCharsets.UTF_8)));

        // 2. CRLF vs LF line endings treated equivalently
        byte[] lfBytes = "line1\nline2\n".getBytes(StandardCharsets.UTF_8);
        byte[] crlfBytes = "line1\r\nline2\r\n".getBytes(StandardCharsets.UTF_8);
        assertTrue(engine.diff(lfBytes, crlfBytes).isEmpty());

        // 3. Unicode text (Telugu, emojis, accented characters)
        byte[] oldUnicode = "నమస్తే JVault 🚀\nline2\n".getBytes(StandardCharsets.UTF_8);
        byte[] newUnicode = "నమస్తే JVault 🚀\nline2_updated ✨\n".getBytes(StandardCharsets.UTF_8);
        List<String> unicodeDiff = engine.diff(oldUnicode, newUnicode);
        assertTrue(unicodeDiff.contains("  నమస్తే JVault 🚀"));
        assertTrue(unicodeDiff.contains("+ line2_updated ✨"));

        // 4. Binary data containing 0x00 byte
        byte[] bin1 = new byte[]{0x4A, 0x56, 0x00, 0x01};
        byte[] bin2 = new byte[]{0x4A, 0x56, 0x00, 0x02};
        assertEquals(List.of("Binary files differ"), engine.diff(bin1, bin2));

        // 5. Large input exceeding line limit is refused safely without OOM
        String largeOld = "a\n".repeat(5_500);
        String largeNew = "b\n".repeat(5_500);
        List<String> largeDiff = engine.diff(
                largeOld.getBytes(StandardCharsets.UTF_8),
                largeNew.getBytes(StandardCharsets.UTF_8)
        );
        assertEquals(1, largeDiff.size());
        assertTrue(largeDiff.get(0).startsWith("Diff skipped:"));
    }

}