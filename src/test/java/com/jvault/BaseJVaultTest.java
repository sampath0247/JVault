package com.jvault;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;

public abstract class BaseJVaultTest {

    private String originalUserDir;

    @TempDir
    protected Path tempDir;

    @BeforeEach
    void setUpWorkDir() {
        originalUserDir = System.getProperty("user.dir");
        System.setProperty("user.dir", tempDir.toString());
    }

    @AfterEach
    void restoreWorkDir() {
        System.setProperty("user.dir", originalUserDir);
    }

    protected record CommandOutput(String stdout, String stderr) {}

    protected CommandOutput captureOutput(Runnable action) {
        ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        try {
            System.setOut(new PrintStream(outBuf));
            System.setErr(new PrintStream(errBuf));
            action.run();
            return new CommandOutput(outBuf.toString(), errBuf.toString());
        } finally {
            System.setOut(origOut);
            System.setErr(origErr);
        }
    }
}