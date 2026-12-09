package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.refs.RefManager;
import com.jvault.repository.Repository;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CheckoutCommandTest extends BaseJVaultTest {

    @Test
    void testNestedDirectoryRemovalAndDetachedHeadCheckout() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        Files.writeString(tempDir.resolve("root.txt"), "root\n");
        new AddCommand().execute(List.of("root.txt"));
        new CommitCommand().execute("Base");
        String baseCommit = refManager.getHeadCommitHash();

        new BranchCommand().execute("nested");
        new CheckoutCommand().execute("nested");
        Files.createDirectories(tempDir.resolve("a/b/c"));
        Files.writeString(tempDir.resolve("a/b/c/deep.txt"), "deep\n");
        new AddCommand().execute(List.of("."));
        new CommitCommand().execute("Add nested");

        // Switching back to main removes nested file and empty parent directories a/b/c
        new CheckoutCommand().execute("main");
        assertFalse(Files.exists(tempDir.resolve("a/b/c/deep.txt")));
        assertFalse(Files.exists(tempDir.resolve("a")));

        // Detached HEAD checkout
        new CheckoutCommand().execute(baseCommit);
        assertNull(refManager.getCurrentBranchName());
        assertEquals(baseCommit, refManager.getHeadCommitHash());
    }

    @Test
    void testBlocksUntrackedFileToDirectoryAndDirectoryToFileConflictsAtomically() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        // Commit 1: 'docs' is a file
        Files.writeString(tempDir.resolve("docs"), "file-version\n");
        new AddCommand().execute(List.of("docs"));
        new CommitCommand().execute("Docs as file");
        String commitFile = refManager.getHeadCommitHash();

        // Commit 2: 'docs/guide.md' is inside a directory
        new RmCommand().execute(List.of("docs"));
        Files.createDirectories(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("docs/guide.md"), "dir-version\n");
        new AddCommand().execute(List.of("docs/guide.md"));
        new CommitCommand().execute("Docs as dir");
        String commitDir = refManager.getHeadCommitHash();

        // Commit 3: clean empty state
        new RmCommand().execute(List.of("docs/guide.md"));
        Files.deleteIfExists(tempDir.resolve("docs"));
        new CommitCommand().execute("Empty");
        String commitEmpty = refManager.getHeadCommitHash();

        // Case 1: Untracked file 'docs' blocks checkout of commitDir ('docs/guide.md') & commitFile ('docs')
        Files.writeString(tempDir.resolve("docs"), "untracked\n");
        new CheckoutCommand().execute(commitDir);
        assertEquals(commitEmpty, refManager.getHeadCommitHash());
        new CheckoutCommand().execute(commitFile);
        assertEquals(commitEmpty, refManager.getHeadCommitHash());

        // Case 2: Untracked directory 'other/' blocks checkout when target wants a file named 'other'
        Files.delete(tempDir.resolve("docs"));
        Files.writeString(tempDir.resolve("other"), "other-as-file\n");
        new AddCommand().execute(List.of("other"));
        new CommitCommand().execute("Other as file");
        String commitOtherFile = refManager.getHeadCommitHash();

        new RmCommand().execute(List.of("other"));
        new CommitCommand().execute("Remove other");
        String commitNoOther = refManager.getHeadCommitHash();

        Files.createDirectories(tempDir.resolve("other"));
        Files.writeString(tempDir.resolve("other/local.txt"), "keep\n");
        new CheckoutCommand().execute(commitOtherFile);
        assertEquals(commitNoOther, refManager.getHeadCommitHash());
        assertTrue(Files.exists(tempDir.resolve("other/local.txt")));
    }
}