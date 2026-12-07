package com.jvault.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class FileUtils {
    private FileUtils() {}

    /**
     * Writes raw bytes safely to destination using a temp file and atomic rename.
     */
    public static void writeBytesAtomically(Path destination, byte[] data) throws IOException {
        Path parent = destination.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path tempFile = Files.createTempFile(parent, destination.getFileName().toString() + ".", ".tmp");
        try {
            Files.write(tempFile, data);
            try {
                Files.move(tempFile, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, destination, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    /**
     * Writes UTF-8 text safely to destination using a temp file and atomic rename.
     */
    public static void writeStringAtomically(Path destination, String content) throws IOException {
        writeBytesAtomically(destination, content.getBytes(StandardCharsets.UTF_8));
    }
}