package com.jvault.objects;

import com.jvault.util.HashUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public class Blob {
    private final byte[] content;

    public Blob(byte[] content) {
        this.content = content;
    }

    public static Blob fromFile(Path filePath) throws IOException {
        return new Blob(Files.readAllBytes(filePath));
    }

    public byte[] getContent() {
        return content;
    }

    /**
     * Builds canonical byte format: "blob <length>\0<raw-bytes>"
     */
    public byte[] serialize() {
        byte[] header = ("blob " + content.length + "\0").getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream(header.length + content.length);
        out.write(header, 0, header.length);
        out.write(content, 0, content.length);
        return out.toByteArray();
    }

    /**
     * Calculates SHA-256 hash over the complete canonical representation
     */
    public String getHash() {
        return HashUtils.sha256(serialize());
    }

    /**
     * Parses serialized object bytes back into a Blob, validating header integrity
     */
    public static Blob deserialize(byte[] rawObjectBytes) {
        int nullIndex = -1;
        for (int i = 0; i < rawObjectBytes.length; i++) {
            if (rawObjectBytes[i] == 0) {
                nullIndex = i;
                break;
            }
        }

        if (nullIndex == -1) {
            throw new IllegalArgumentException("Corrupt object: missing null header separator");
        }

        String header = new String(rawObjectBytes, 0, nullIndex, StandardCharsets.UTF_8);
        if (!header.startsWith("blob ")) {
            throw new IllegalArgumentException("Invalid object type: expected 'blob', got '" + header + "'");
        }

        int expectedLength;
        try {
            expectedLength = Integer.parseInt(header.substring(5));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Corrupt blob header length: " + header, e);
        }

        byte[] extractedContent = Arrays.copyOfRange(rawObjectBytes, nullIndex + 1, rawObjectBytes.length);
        if (extractedContent.length != expectedLength) {
            throw new IllegalArgumentException(
                    "Corrupt blob: expected " + expectedLength + " bytes, but found " + extractedContent.length
            );
        }

        return new Blob(extractedContent);
    }
}