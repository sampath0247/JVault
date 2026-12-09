package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.refs.RefManager;
import com.jvault.repository.Repository;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BranchCommandTest extends BaseJVaultTest {

    @Test
    void testCreateListAndRejectInvalidBranchNames() throws Exception {
        new InitCommand().execute();
        Repository repo = Repository.current();
        RefManager refManager = new RefManager(repo);

        // Cannot create branch before initial commit
        CommandOutput noCommitOut = captureOutput(() -> new BranchCommand().execute("feature"));
        assertTrue(noCommitOut.stderr().contains("no commits exist yet"));

        Files.writeString(tempDir.resolve("Main.java"), "v1\n");
        new AddCommand().execute(List.of("Main.java"));
        new CommitCommand().execute("Initial");

        new BranchCommand().execute("feature");
        assertTrue(refManager.branchExists("feature"));

        CommandOutput listOut = captureOutput(() -> new BranchCommand().execute(null));
        assertTrue(listOut.stdout().contains("* main"));
        assertTrue(listOut.stdout().contains("  feature"));

        // Invalid & path-escaping branch names rejected
        for (String badName : List.of("../escape", "/leading", "trailing/", "bad name", "bad\\name", "a..b")) {
            CommandOutput badOut = captureOutput(() -> new BranchCommand().execute(badName));
            assertTrue(badOut.stderr().contains("Error:"), "Expected error for branch: " + badName);
        }
    }
}