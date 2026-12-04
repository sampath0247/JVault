package com.jvault.objects;

import com.jvault.repository.Repository;
import com.jvault.util.HashUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class ObjectStore {
    private final Repository repository;

    public ObjectStore(Repository repository) {
        this.repository = repository;
    }
    public String writeCommit(Commit commit) throws IOException {
        if (!repository.exists()) {
            throw new IllegalStateException("Not a JVault repository. Run 'jvault init' first.");
        }

        byte[] serialized = commit.serialize();
        String hash = HashUtils.sha256(serialized);
        Path objectPath = getObjectPath(hash);

        if (!Files.exists(objectPath)) {
            Files.createDirectories(objectPath.getParent());
            Files.write(objectPath, serialized);
        }

        return hash;
    }

    public Commit readCommit(String hash) throws IOException {
        if (hash == null || hash.length() != 64) {
            throw new IllegalArgumentException("Invalid commit hash: must be a 64-character SHA-256 hex string.");
        }

        Path objectPath = getObjectPath(hash);
        if (!Files.exists(objectPath)) {
            throw new IOException("Commit object not found in store: " + hash);
        }

        byte[] storedBytes = Files.readAllBytes(objectPath);
        String actualHash = HashUtils.sha256(storedBytes);
        if (!actualHash.equals(hash)) {
            throw new IOException("Corrupt commit object detected for hash " + hash);
        }

        return Commit.deserialize(storedBytes);
    }
    /**
     * Writes a Tree object to .jvault/objects/<first-2-chars>/<remaining-62-chars>
     */
    public String writeTree(Tree tree) throws IOException {
        if (!repository.exists()) {
            throw new IllegalStateException("Not a JVault repository. Run 'jvault init' first.");
        }

        byte[] serialized = tree.serialize();
        String hash = HashUtils.sha256(serialized);
        Path objectPath = getObjectPath(hash);

        if (!Files.exists(objectPath)) {
            Files.createDirectories(objectPath.getParent());
            Files.write(objectPath, serialized);
        }

        return hash;
    }

    /**
     * Reads and verifies a Tree object by its SHA-256 hash.
     */
    public Tree readTree(String hash) throws IOException {
        if (hash == null || hash.length() != 64) {
            throw new IllegalArgumentException("Invalid tree hash: must be a 64-character SHA-256 hex string.");
        }

        Path objectPath = getObjectPath(hash);
        if (!Files.exists(objectPath)) {
            throw new IOException("Tree object not found in store: " + hash);
        }

        byte[] storedBytes = Files.readAllBytes(objectPath);
        String actualHash = HashUtils.sha256(storedBytes);
        if (!actualHash.equals(hash)) {
            throw new IOException("Corrupt tree object detected for hash " + hash);
        }

        return Tree.deserialize(storedBytes);
    }

    /**
     * Writes a Blob to .jvault/objects/<first-2-chars>/<remaining-62-chars>
     * Returns its 64-character SHA-256 hash.
     */
    public String writeBlob(Blob blob) throws IOException {
        if (!repository.exists()) {
            throw new IllegalStateException("Not a JVault repository (or .jvault directory missing). Run 'jvault init' first.");
        }

        byte[] serialized = blob.serialize();
        String hash = HashUtils.sha256(serialized);
        Path objectPath = getObjectPath(hash);

        // Deduplication: if identical content already exists, skip rewriting
        if (!Files.exists(objectPath)) {
            Files.createDirectories(objectPath.getParent());
            Files.write(objectPath, serialized);
        }

        return hash;
    }

    /**
     * Reads and verifies a Blob by its SHA-256 hash.
     */
    public Blob readBlob(String hash) throws IOException {
        if (hash == null || hash.length() != 64) {
            throw new IllegalArgumentException("Invalid object hash: must be a 64-character SHA-256 hex string.");
        }

        Path objectPath = getObjectPath(hash);
        if (!Files.exists(objectPath)) {
            throw new IOException("Object not found in store: " + hash);
        }

        byte[] storedBytes = Files.readAllBytes(objectPath);

        // Verify stored content still matches its SHA-256 hash (detects bit-rot/corruption)
        String actualHash = HashUtils.sha256(storedBytes);
        if (!actualHash.equals(hash)) {
            throw new IOException("Corrupt object detected for hash " + hash + ": content checksum mismatch.");
        }

        return Blob.deserialize(storedBytes);
    }

    public Path getObjectPath(String hash) {
        String dirName = hash.substring(0, 2);
        String fileName = hash.substring(2);
        return repository.getObjectsDir().resolve(dirName).resolve(fileName);
    }
}