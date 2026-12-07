package com.jvault.refs;

import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import java.nio.file.Paths;
import com.jvault.util.FileUtils;
import com.jvault.util.HashUtils;

public class RefManager {
    private final Repository repository;

    public RefManager(Repository repository) {
        this.repository = repository;
    }

    /**
     * Reads raw HEAD content (e.g. "ref: refs/heads/main" or a raw commit hash).
     */
    public String readHead() throws IOException {
        return Files.readString(repository.getHeadFile(), StandardCharsets.UTF_8).trim();
    }

    /**
     * Updates HEAD to point symbolically to a branch (e.g. "refs/heads/feature").
     */
    public void updateHeadToBranch(String branchName) throws IOException {
        resolveSafeBranchFile(branchName);
        FileUtils.writeStringAtomically(
                repository.getHeadFile(),
                "ref: refs/heads/" + branchName + System.lineSeparator()
        );
    }

    /**
     * Updates HEAD directly to a commit hash (detached HEAD state).
     */
    public void updateHeadDetached(String commitHash) throws IOException {
        FileUtils.writeStringAtomically(
                repository.getHeadFile(),
                commitHash + System.lineSeparator()
        );
    }

    /**
     * Returns the current branch name if HEAD is symbolic, or null if detached.
     */
    public String getCurrentBranchName() throws IOException {
        String head = readHead();
        if (head.startsWith("ref: refs/heads/")) {
            return head.substring("ref: refs/heads/".length()).trim();
        }
        return null;
    }

    /**
     * Resolves HEAD to the current commit hash (returns null if no commits exist yet).
     */
    public String getHeadCommitHash() throws IOException {
        String head = readHead();
        if (head.startsWith("ref: ")) {
            Path refFile = repository.getJvaultDir().resolve(head.substring(5).trim());
            return readBranchHash(refFile);
        }
        if (head.isEmpty()) {
            return null;
        }
        if (!HashUtils.isValidSha256(head)) {
            throw new IOException("Corrupt HEAD file: invalid commit hash '" + head + "'");
        }
        return head;
    }

    /**
     * Reads the commit hash stored in a specific branch file.
     */
    public String getBranchCommitHash(String branchName) throws IOException {
        Path branchFile = resolveSafeBranchFile(branchName);
        if (!Files.exists(branchFile)) {
            throw new IOException("Branch '" + branchName + "' does not exist.");
        }
        return readBranchHash(branchFile);
    }
    public boolean branchExists(String branchName) {
        try {
            Path branchFile = resolveSafeBranchFile(branchName);
            return Files.exists(branchFile) && Files.isRegularFile(branchFile);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
    public void createBranch(String branchName) throws IOException {
        Path branchFile = resolveSafeBranchFile(branchName);

        String currentCommitHash = getHeadCommitHash();
        if (currentCommitHash == null) {
            throw new IllegalStateException("Cannot create branch '" + branchName + "': no commits exist yet.");
        }

        if (Files.exists(branchFile)) {
            throw new IllegalStateException("A branch named '" + branchName + "' already exists.");
        }

        Files.createDirectories(branchFile.getParent());
        FileUtils.writeStringAtomically(
                branchFile,
                currentCommitHash + System.lineSeparator()
        );
    }


    private String readBranchHash(Path branchFile) throws IOException {
        if (!Files.exists(branchFile)) {
            return null;
        }
        String hash = Files.readString(branchFile, StandardCharsets.UTF_8).trim();
        if (hash.isEmpty()) {
            return null;
        }
        if (!HashUtils.isValidSha256(hash)) {
            throw new IOException("Corrupt branch ref '" + branchFile.getFileName() + "': invalid commit hash.");
        }
        return hash;
    }



    /**
     * Lists all branch names in .jvault/refs/heads/ sorted alphabetically.
     */
    public List<String> listBranches() throws IOException {
        Path headsDir = repository.getHeadsDir();
        if (!Files.exists(headsDir)) {
            return Collections.emptyList();
        }
        try (Stream<Path> walk = Files.walk(headsDir)) {
            return walk
                    .filter(Files::isRegularFile)
                    .map(path -> headsDir.relativize(path).toString().replace("\\", "/"))
                    .sorted()
                    .toList();
        }
    }

    /**
     * Updates the branch referenced by HEAD to point to the new commit hash.
     */
    public void updateCurrentBranchCommit(String commitHash) throws IOException {
        String head = readHead();
        if (head.startsWith("ref: ")) {
            Path branchFile = repository.getJvaultDir().resolve(head.substring(5).trim());
            Files.createDirectories(branchFile.getParent());
            FileUtils.writeStringAtomically(
                    branchFile,
                    commitHash + System.lineSeparator()
            );
        } else {
            updateHeadDetached(commitHash);
        }
    }
    private Path resolveSafeBranchFile(String branchName) {
        if (branchName == null || branchName.isEmpty()) {
            throw new IllegalArgumentException("Invalid branch name: cannot be empty.");
        }
        if (branchName.startsWith("/") || branchName.endsWith("/")) {
            throw new IllegalArgumentException("Invalid branch name: cannot begin or end with '/'.");
        }
        if (branchName.contains("\\") || branchName.contains("..") || branchName.endsWith(".lock")) {
            throw new IllegalArgumentException("Invalid branch name: '" + branchName + "'");
        }
        for (int i = 0; i < branchName.length(); i++) {
            char c = branchName.charAt(i);
            if (c <= 32 || c == 127 || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
                throw new IllegalArgumentException("Invalid character in branch name: '" + branchName + "'");
            }
        }
        if (Paths.get(branchName).isAbsolute()) {
            throw new IllegalArgumentException("Invalid branch name: cannot be an absolute path.");
        }
        for (String component : branchName.split("/")) {
            if (component.isEmpty() || component.equals(".") || component.equals("..")) {
                throw new IllegalArgumentException("Invalid path component in branch name: '" + branchName + "'");
            }
        }

        Path headsRoot = repository.getHeadsDir().toAbsolutePath().normalize();
        Path branchPath = headsRoot.resolve(branchName).normalize();
        if (!branchPath.startsWith(headsRoot) || branchPath.equals(headsRoot)) {
            throw new IllegalArgumentException("Branch path escapes refs/heads: '" + branchName + "'");
        }
        return branchPath;
    }
}