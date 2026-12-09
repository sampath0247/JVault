package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.refs.RefManager;
import com.jvault.repository.Repository;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StatusCommandTest extends BaseJVaultTest {

    @Test
    void testStatusReportsEmptyRepoStagedUnstagedUntrackedAndDetachedHead() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        // Empty repository status
        CommandOutput emptyRepo = captureOutput(() -> new StatusCommand().execute());
        assertTrue(emptyRepo.stdout().contains("On branch main"));
        assertTrue(emptyRepo.stdout().contains("Nothing to commit, working tree clean"));

        // Commit initial files
        Files.writeString(tempDir.resolve("a.txt"), "v1\n");
        Files.writeString(tempDir.resolve("del.txt"), "bye\n");
        new AddCommand().execute(List.of("."));
        new CommitCommand().execute("c1");
        String c1 = refManager.getHeadCommitHash();

        // Create staged deletion, unstaged modification, and untracked file
        new RmCommand().execute(List.of("del.txt"));
        Files.writeString(tempDir.resolve("a.txt"), "v2-unstaged\n");
        Files.writeString(tempDir.resolve("untracked.txt"), "new\n");

        CommandOutput mixed = captureOutput(() -> new StatusCommand().execute());
        assertTrue(mixed.stdout().contains("deleted:    del.txt"));
        assertTrue(mixed.stdout().contains("modified:   a.txt"));
        assertTrue(mixed.stdout().contains("untracked.txt"));

        // Detached HEAD status
        Files.writeString(tempDir.resolve("a.txt"), "v1\n");
        Files.delete(tempDir.resolve("untracked.txt"));
        new AddCommand().execute(List.of("a.txt"));
        new CommitCommand().execute("c2");

        new CheckoutCommand().execute(c1);
        CommandOutput detached = captureOutput(() -> new StatusCommand().execute());
        assertTrue(detached.stdout().contains("HEAD detached at " + c1.substring(0, 7)));
    }
}