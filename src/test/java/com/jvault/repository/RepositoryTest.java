package com.jvault.repository;

import com.jvault.BaseJVaultTest;
import com.jvault.commands.AddCommand;
import com.jvault.commands.CheckoutCommand;
import com.jvault.commands.CommitCommand;
import com.jvault.commands.InitCommand;
import com.jvault.refs.RefManager;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryTest extends BaseJVaultTest {

    @Test
    void testInitCreatesStructureAndDoesNotOverwriteExistingRepo() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();

        assertTrue(repo.exists());
        assertTrue(Files.isDirectory(repo.getObjectsDir()));
        assertTrue(Files.isDirectory(repo.getHeadsDir()));
        assertEquals("ref: refs/heads/main", Files.readString(repo.getHeadFile()).trim());

        Files.writeString(repo.getIndexFile(), "preserve-me");
        new InitCommand().execute();
        assertEquals("preserve-me", Files.readString(repo.getIndexFile()));
    }

    @Test
    void testHeadCommitResolutionForBranchAndDetachedHead() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        assertNull(repo.getHeadCommitHash());

        Files.writeString(tempDir.resolve("a.txt"), "v1\n");
        new AddCommand().execute(List.of("a.txt"));
        new CommitCommand().execute("c1");
        String c1 = repo.getHeadCommitHash();

        Files.writeString(tempDir.resolve("a.txt"), "v2\n");
        new AddCommand().execute(List.of("a.txt"));
        new CommitCommand().execute("c2");
        String c2 = repo.getHeadCommitHash();

        new CheckoutCommand().execute(c1);
        assertNull(new RefManager(repo).getCurrentBranchName());
        assertEquals(c1, repo.getHeadCommitHash());
        assertNotEquals(c2, repo.getHeadCommitHash());
    }
}