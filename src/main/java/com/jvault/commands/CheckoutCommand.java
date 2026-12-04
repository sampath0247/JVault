package com.jvault.commands;

import com.jvault.objects.*;
import com.jvault.refs.RefManager;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

public class CheckoutCommand {

    public void execute(String target) {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        if (target == null || target.isBlank()) {
            System.err.println("Error: Missing target. Usage: jvault checkout <branch|commit-hash>");
            return;
        }

        try {
            RefManager refManager = new RefManager(repo);
            ObjectStore objectStore = new ObjectStore(repo);
            IndexManager indexManager = new IndexManager(repo);

            // 1. Determine whether target is a branch or a commit hash
            boolean isBranch = refManager.branchExists(target);
            String targetCommitHash;

            if (isBranch) {
                targetCommitHash = refManager.getBranchCommitHash(target);
                if (targetCommitHash == null) {
                    System.err.println("Error: Branch '" + target + "' has no commits yet.");
                    return;
                }
            } else if (target.length() == 64 && target.matches("[0-9a-fA-F]+")) {
                // Verify commit object exists
                objectStore.readCommit(target);
                targetCommitHash = target;
            } else {
                System.err.println("Error: pathspec '" + target + "' did not match any branch or valid commit hash.");
                return;
            }

            // 2. Load current HEAD files, current index files, working directory files, and target tree files
            Map<String, String> currentHeadFiles = new TreeMap<>();
            String currentHeadHash = refManager.getHeadCommitHash();
            if (currentHeadHash != null) {
                Commit currentHeadCommit = objectStore.readCommit(currentHeadHash);
                flattenTree(currentHeadCommit.getTreeHash(), "", objectStore, currentHeadFiles);
            }

            Map<String, String> currentIndexFiles = indexManager.load();
            Map<String, String> workingFiles = scanWorkingDirectory(repo);

            Commit targetCommit = objectStore.readCommit(targetCommitHash);
            Map<String, String> targetFiles = new TreeMap<>();
            flattenTree(targetCommit.getTreeHash(), "", objectStore, targetFiles);

            // 3. SAFETY CHECKS: Never overwrite uncommitted or colliding untracked changes
            List<String> unsafeReasons = new ArrayList<>();

            // Check A: Staged changes (index differs from current HEAD)
            if (!currentIndexFiles.equals(currentHeadFiles)) {
                unsafeReasons.add("You have staged changes waiting to be committed.");
            }

            // Check B: Modified or deleted tracked files in working directory
            for (Map.Entry<String, String> entry : currentIndexFiles.entrySet()) {
                String path = entry.getKey();
                String expectedHash = entry.getValue();
                String actualWorkHash = workingFiles.get(path);

                if (actualWorkHash == null) {
                    unsafeReasons.add("Tracked file deleted in working directory: " + path);
                } else if (!expectedHash.equals(actualWorkHash)) {
                    unsafeReasons.add("Modified tracked file would be overwritten: " + path);
                }
            }

            // Check C: Untracked files that would be overwritten by target tree
            for (String targetPath : targetFiles.keySet()) {
                boolean isUntracked = !currentIndexFiles.containsKey(targetPath) && workingFiles.containsKey(targetPath);
                if (isUntracked) {
                    unsafeReasons.add("Untracked working tree file would be overwritten: " + targetPath);
                }
            }

            if (!unsafeReasons.isEmpty()) {
                System.err.println("Error: Your local changes would be overwritten by checkout:");
                for (String reason : unsafeReasons) {
                    System.err.println("  - " + reason);
                }
                System.err.println("Please commit or remove your changes before switching.");
                return;
            }

            // 4. Restore working directory to match target tree
            // 4a. Delete tracked files that do not exist in targetFiles
            for (String oldPath : currentIndexFiles.keySet()) {
                if (!targetFiles.containsKey(oldPath)) {
                    Path fileToDelete = repo.getWorkTree().resolve(oldPath);
                    Files.deleteIfExists(fileToDelete);
                    cleanEmptyParentDirs(fileToDelete.getParent(), repo.getWorkTree());
                }
            }

            // 4b. Write all blobs from targetFiles into working directory
            for (Map.Entry<String, String> entry : targetFiles.entrySet()) {
                String relPath = entry.getKey();
                String blobHash = entry.getValue();
                Blob blob = objectStore.readBlob(blobHash);

                Path destFile = repo.getWorkTree().resolve(relPath);
                Files.createDirectories(destFile.getParent());
                Files.write(destFile, blob.getContent());
            }

            // 5. Update staging index to match target tree
            indexManager.save(targetFiles);

            // 6. Update HEAD
            if (isBranch) {
                refManager.updateHeadToBranch(target);
                System.out.println("Switched to branch '" + target + "'");
            } else {
                refManager.updateHeadDetached(targetCommitHash);
                System.out.println("HEAD is now at [" + targetCommitHash.substring(0, 7) + "] " + targetCommit.getMessage());
            }

        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Error: Checkout failed: " + e.getMessage());
        }
    }

    private void flattenTree(String treeHash, String prefix, ObjectStore store, Map<String, String> out) throws IOException {
        Tree tree = store.readTree(treeHash);
        for (TreeEntry entry : tree.getEntries()) {
            String fullPath = prefix.isEmpty() ? entry.getName() : prefix + "/" + entry.getName();
            if (entry.getType() == TreeEntry.Type.BLOB) {
                out.put(fullPath, entry.getHash());
            } else if (entry.getType() == TreeEntry.Type.TREE) {
                flattenTree(entry.getHash(), fullPath, store, out);
            }
        }
    }

    private Map<String, String> scanWorkingDirectory(Repository repo) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(repo.getWorkTree())) {
            List<Path> paths = walk
                    .filter(p -> !p.startsWith(repo.getJvaultDir()))
                    .filter(Files::isRegularFile)
                    .toList();

            for (Path file : paths) {
                String relPath = repo.getWorkTree().relativize(file).toString().replace("\\", "/");
                String hash = Blob.fromFile(file).getHash();
                files.put(relPath, hash);
            }
        }
        return files;
    }

    private void cleanEmptyParentDirs(Path dir, Path stopAt) throws IOException {
        while (dir != null && !dir.equals(stopAt) && dir.startsWith(stopAt)) {
            if (Files.isDirectory(dir)) {
                try (Stream<Path> entries = Files.list(dir)) {
                    if (entries.findAny().isEmpty()) {
                        Files.delete(dir);
                        dir = dir.getParent();
                    } else {
                        break;
                    }
                }
            } else {
                break;
            }
        }
    }
}