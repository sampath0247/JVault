package com.jvault.commands;

import com.jvault.BaseJVaultTest;
import com.jvault.Main;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MainCliTest extends BaseJVaultTest {

    @Test
    void testMainCliExitCodesAndRouting() {
        assertEquals(1, Main.run(new String[]{}));

        CommandOutput unknown = captureOutput(() -> assertEquals(1, Main.run(new String[]{"unknown-cmd"})));
        assertTrue(unknown.stderr().contains("Unknown command"));

        assertEquals(1, Main.run(new String[]{"add"}));
        assertEquals(1, Main.run(new String[]{"commit"}));
        assertEquals(1, Main.run(new String[]{"checkout"}));

        CommandOutput initOut = captureOutput(() -> assertEquals(0, Main.run(new String[]{"init"})));
        assertTrue(initOut.stdout().contains("Initialized empty JVault repository"));
    }
}