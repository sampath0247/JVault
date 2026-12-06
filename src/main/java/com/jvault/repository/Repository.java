package com.jvault.repository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class Repository {
    public static final String JVAULT_DIR = ".jvault";
    private final Path workTree;
    private final Path jvaultDir;
    public String getCurrentBranchName() throws IOException {
        String headContent = Files.readString(getHeadFile(), StandardCharsets.UTF_8).trim();
        if (headContent.startsWith("ref: refs/heads/")) {
            return headContent.substring("ref: refs/heads/".length()).trim();
        }
        return "DETACHED HEAD";
    }
    /**
     * Resolves HEAD to the current branch ref file (e.g., .jvault/refs/heads/main).
     */
    public Path getCurrentBranchFile() throws IOException {
        String headContent = Files.readString(getHeadFile(), StandardCharsets.UTF_8).trim();
        if (headContent.startsWith("ref: ")) {
            String refRelativePath = headContent.substring(5).trim();
            return jvaultDir.resolve(refRelativePath);
        }
        return getMainBranchFile();
    }
    /**
     * Reads the current commit hash pointed to by HEAD (symbolic branch or detached commit hash),
     * or returns null if no commits exist yet.
     */
    public String getHeadCommitHash() throws IOException {
        if (!Files.exists(getHeadFile())) {
            return null;
        }
        String headContent = Files.readString(getHeadFile(), StandardCharsets.UTF_8).trim();
        if (headContent.isEmpty()) {
            return null;
        }

        if (headContent.startsWith("ref: ")) {
            String refRelativePath = headContent.substring(5).trim();
            Path branchFile = jvaultDir.resolve(refRelativePath);
            if (!Files.exists(branchFile)) {
                return null;
            }
            String hash = Files.readString(branchFile, StandardCharsets.UTF_8).trim();
            return hash.isEmpty() ? null : hash;
        }

        // Detached HEAD: HEAD contains the raw commit hash directly
        return headContent;
    }

    /**
     * Updates the current branch ref file to point to the new commit hash.
     */
    public void updateHeadCommit(String commitHash) throws IOException {
        Path branchFile = getCurrentBranchFile();
        Files.createDirectories(branchFile.getParent());
        Files.writeString(branchFile, commitHash + System.lineSeparator(), StandardCharsets.UTF_8);
    }

    public Repository(Path workTree) {
        this.workTree = workTree.toAbsolutePath().normalize();
        this.jvaultDir = this.workTree.resolve(JVAULT_DIR);
    }

    // Helper to get a Repository instance for the current working directory
    public static Repository current() {
        return new Repository(Paths.get(System.getProperty("user.dir")));
    }

    public boolean exists() {
        return Files.exists(jvaultDir) && Files.isDirectory(jvaultDir);
    }

    public Path getWorkTree() {
        return workTree;
    }

    public Path getJvaultDir() {
        return jvaultDir;
    }

    public Path getObjectsDir() {
        return jvaultDir.resolve("objects");
    }

    public Path getRefsDir() {
        return jvaultDir.resolve("refs");
    }

    public Path getHeadsDir() {
        return getRefsDir().resolve("heads");
    }

    public Path getMainBranchFile() {
        return getHeadsDir().resolve("main");
    }

    public Path getHeadFile() {
        return jvaultDir.resolve("HEAD");
    }

    public Path getIndexFile() {
        return jvaultDir.resolve("index");
    }

    public Path getConfigFile() {
        return jvaultDir.resolve("config");
    }
}