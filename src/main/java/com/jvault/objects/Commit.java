package com.jvault.objects;

import com.jvault.util.HashUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;

public class Commit {
    private final String treeHash;
    private final String parentHash; // null for the initial commit
    private final String author;
    private final long timestamp;
    private final String message;

    public Commit(String treeHash, String parentHash, String author, long timestamp, String message) {
        this.treeHash = treeHash;
        this.parentHash = (parentHash == null || parentHash.isBlank()) ? null : parentHash;
        this.author = author;
        this.timestamp = timestamp;
        this.message = message;
    }

    public static Commit create(String treeHash, String parentHash, String author, String message) {
        return new Commit(treeHash, parentHash, author, Instant.now().getEpochSecond(), message);
    }

    public String getTreeHash() {
        return treeHash;
    }

    public String getParentHash() {
        return parentHash;
    }

    public String getAuthor() {
        return author;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getMessage() {
        return message;
    }

    /**
     * Canonical format: "commit <body-length>\0<body>"
     */
    public byte[] serialize() {
        StringBuilder bodyBuilder = new StringBuilder();
        bodyBuilder.append("tree: ").append(treeHash).append('\n');
        if (parentHash != null) {
            bodyBuilder.append("parent: ").append(parentHash).append('\n');
        }
        bodyBuilder.append("author: ").append(author).append('\n');
        bodyBuilder.append("timestamp: ").append(timestamp).append('\n');
        bodyBuilder.append("message: ").append(message).append('\n');

        byte[] body = bodyBuilder.toString().getBytes(StandardCharsets.UTF_8);
        byte[] header = ("commit " + body.length + "\0").getBytes(StandardCharsets.UTF_8);

        ByteArrayOutputStream out = new ByteArrayOutputStream(header.length + body.length);
        out.write(header, 0, header.length);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    public String getHash() {
        return HashUtils.sha256(serialize());
    }

    public static Commit deserialize(byte[] rawObjectBytes) {
        int nullIndex = -1;
        for (int i = 0; i < rawObjectBytes.length; i++) {
            if (rawObjectBytes[i] == 0) {
                nullIndex = i;
                break;
            }
        }
        if (nullIndex == -1) {
            throw new IllegalArgumentException("Corrupt commit object: missing null header separator");
        }

        String header = new String(rawObjectBytes, 0, nullIndex, StandardCharsets.UTF_8);
        if (!header.startsWith("commit ")) {
            throw new IllegalArgumentException("Invalid object type: expected 'commit', got '" + header + "'");
        }

        byte[] bodyBytes = Arrays.copyOfRange(rawObjectBytes, nullIndex + 1, rawObjectBytes.length);
        String body = new String(bodyBytes, StandardCharsets.UTF_8);

        String treeHash = null;
        String parentHash = null;
        String author = null;
        long timestamp = 0L;
        String message = "";

        for (String line : body.split("\n")) {
            if (line.startsWith("tree: ")) {
                treeHash = line.substring(6).trim();
            } else if (line.startsWith("parent: ")) {
                parentHash = line.substring(8).trim();
            } else if (line.startsWith("author: ")) {
                author = line.substring(8).trim();
            } else if (line.startsWith("timestamp: ")) {
                timestamp = Long.parseLong(line.substring(11).trim());
            } else if (line.startsWith("message: ")) {
                message = line.substring(9);
            }
        }

        if (treeHash == null || author == null) {
            throw new IllegalArgumentException("Corrupt commit object: missing required fields");
        }

        return new Commit(treeHash, parentHash, author, timestamp, message);
    }
}