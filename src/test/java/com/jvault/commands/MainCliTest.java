package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.Main;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

class MainCliTest extends BaseJVaultTest {

    @Test
    void testMainCliExitCodesHelpAndCommitMessageFlags() throws Exception {
        // No args -> exit code 1 + full usage output
        CommandOutput noArgs = captureOutput(() -> assertEquals(1, Main.run(new String[]{})));
        assertTrue(noArgs.stdout().contains("jvault rm <path>..."));
        assertTrue(noArgs.stdout().contains("jvault commit -m <message>"));

        // Unknown command -> exit code 1
        CommandOutput unknown = captureOutput(() -> assertEquals(1, Main.run(new String[]{"unknown-cmd"})));
        assertTrue(unknown.stderr().contains("Unknown command"));

        // Missing -m message argument -> exit code 1
        assertEquals(1, Main.run(new String[]{"commit", "-m"}));

        // End-to-end CLI init -> add -> commit -m -> exit code 0
        assertEquals(0, Main.run(new String[]{"init"}));
        Files.writeString(tempDir.resolve("Main.java"), "class Main {}\n");
        assertEquals(0, Main.run(new String[]{"add", "Main.java"}));

        CommandOutput commitOut = captureOutput(() ->
                assertEquals(0, Main.run(new String[]{"commit", "-m", "Initial commit"}))
        );
        assertTrue(commitOut.stdout().contains("Committed ["));
        assertTrue(commitOut.stdout().contains("Initial commit"));
    }
}