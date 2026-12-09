package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.diff.DiffEngine;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiffCommandTest extends BaseJVaultTest {

    @Test
    void testDiffWorkingStagedAndCommitComparisons() throws Exception {
        new InitCommand().execute();

        Files.writeString(tempDir.resolve("App.java"), "line1\nline2\n");
        new AddCommand().execute(List.of("App.java"));
        new CommitCommand().execute("v1");
        new BranchCommand().execute("v1");

        Files.writeString(tempDir.resolve("App.java"), "line1\nline2_changed\nline3\n");
        CommandOutput workDiff = captureOutput(() -> new DiffCommand().execute(new String[]{"diff"}));
        assertTrue(workDiff.stdout().contains("- line2"));
        assertTrue(workDiff.stdout().contains("+ line2_changed"));

        new AddCommand().execute(List.of("App.java"));
        CommandOutput stagedDiff = captureOutput(() -> new DiffCommand().execute(new String[]{"diff", "--staged"}));
        assertTrue(stagedDiff.stdout().contains("+ line3"));

        new CommitCommand().execute("v2");
        CommandOutput commitDiff = captureOutput(() -> new DiffCommand().execute(new String[]{"diff", "v1", "main"}));
        assertTrue(commitDiff.stdout().contains("- line2"));
        assertTrue(commitDiff.stdout().contains("+ line2_changed"));
    }

    @Test
    void testDiffEngineEdgeCasesEmptyCrlfUnicodeBinaryAndLargeFiles() {
        DiffEngine engine = new DiffEngine();

        assertTrue(engine.diff(new byte[0], new byte[0]).isEmpty());
        assertTrue(engine.diff("a\nb\n".getBytes(StandardCharsets.UTF_8), "a\r\nb\r\n".getBytes(StandardCharsets.UTF_8)).isEmpty());

        List<String> unicode = engine.diff("నమస్తే\n".getBytes(StandardCharsets.UTF_8), "నమస్తే JVault\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(unicode.contains("+ నమస్తే JVault"));

        assertEquals(List.of("Binary files differ"), engine.diff(new byte[]{1, 0, 2}, new byte[]{1, 0, 3}));

        List<String> large = engine.diff("x\n".repeat(5_500).getBytes(StandardCharsets.UTF_8), "y\n".repeat(5_500).getBytes(StandardCharsets.UTF_8));
        assertTrue(large.get(0).startsWith("Diff skipped:"));
    }
}