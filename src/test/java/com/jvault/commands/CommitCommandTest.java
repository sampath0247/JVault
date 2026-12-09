package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.objects.ObjectStore;
import com.jvault.refs.RefManager;
import com.jvault.repository.Repository;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommitCommandTest extends BaseJVaultTest {

    @Test
    void testCommitRejectsEmptyOrUnchangedIndexAndChainsParents() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);
        ObjectStore store = new ObjectStore(repo);

        // Empty index rejected
        CommandOutput emptyOut = captureOutput(() -> new CommitCommand().execute("Empty"));
        assertTrue(emptyOut.stderr().contains("Nothing to commit"));
        assertNull(refManager.getHeadCommitHash());

        // First commit (no parent)
        Files.writeString(tempDir.resolve("Main.java"), "v1\n");
        new AddCommand().execute(List.of("Main.java"));
        new CommitCommand().execute("Initial commit");
        String c1 = refManager.getHeadCommitHash();
        assertNull(store.readCommit(c1).getParentHash());

        // Duplicate commit rejected
        CommandOutput dupOut = captureOutput(() -> new CommitCommand().execute("Duplicate"));
        assertTrue(dupOut.stderr().contains("Nothing to commit"));
        assertEquals(c1, refManager.getHeadCommitHash());

        // Second commit records parent c1
        Files.writeString(tempDir.resolve("Main.java"), "v2\n");
        new AddCommand().execute(List.of("Main.java"));
        new CommitCommand().execute("Second commit");
        String c2 = refManager.getHeadCommitHash();
        assertEquals(c1, store.readCommit(c2).getParentHash());
    }
}