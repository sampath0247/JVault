package com.jvault.commands;

import com.jvault.objects.*;
import com.jvault.refs.RefManager;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.stream.Stream;
import java.nio.file.LinkOption;
import com.jvault.util.HashUtils;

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

        Path stagingTmpDir = repo.getJvaultDir().resolve("checkout-tmp");
        Path backupTmpDir = repo.getJvaultDir().resolve("checkout-backup");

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
            } else if (HashUtils.isValidSha256(target)) {

                objectStore.readCommit(target);
                targetCommitHash = target;
            } else {
                System.err.println("Error: pathspec '" + target + "' did not match any branch or valid commit hash.");
                return;
            }

            // 2. Load current HEAD files, index files, working directory files, and target tree files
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

            // 3. SAFETY & CONFLICT CHECKS before modifying anything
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

            // Check C: Untracked file / directory conflicts with target tree
            Set<String> targetParentDirs = collectParentDirs(targetFiles.keySet());
            for (String targetPath : targetFiles.keySet()) {
                Path dest = repo.getWorkTree().resolve(targetPath).normalize();
                if (!dest.startsWith(repo.getWorkTree())) {
                    unsafeReasons.add("Invalid target path outside work tree: " + targetPath);
                    continue;
                }

                // Untracked file directly at targetPath
                boolean isUntracked = !currentIndexFiles.containsKey(targetPath) && workingFiles.containsKey(targetPath);
                if (isUntracked) {
                    unsafeReasons.add("Untracked working tree file would be overwritten: " + targetPath);
                }

                // Untracked directory obstructing a target file path (e.g., folder named 'app' where target wants file 'app')
                if (Files.isDirectory(dest) && !hasTrackedFilesUnder(currentIndexFiles.keySet(), targetPath)) {
                    unsafeReasons.add("Untracked directory conflicts with target file: " + targetPath);
                }

                // Any ancestor segment of targetPath is currently an untracked file (file/directory name conflict)
                Path ancestor = dest.getParent();
                while (ancestor != null && !ancestor.equals(repo.getWorkTree())) {
                    String relAncestor = repo.getWorkTree().relativize(ancestor).toString().replace("\\", "/");
                    if (Files.isRegularFile(ancestor) && !currentIndexFiles.containsKey(relAncestor)) {
                        unsafeReasons.add("File/directory name conflict at: " + relAncestor);
                    }
                    ancestor = ancestor.getParent();
                }
            }

            // Also ensure no untracked file exists where target requires a parent directory
            for (String parentDir : targetParentDirs) {
                Path dirPath = repo.getWorkTree().resolve(parentDir);
                if (Files.isRegularFile(dirPath) && !currentIndexFiles.containsKey(parentDir)) {
                    unsafeReasons.add("Untracked file conflicts with target directory: " + parentDir);
                }
            }

            if (!unsafeReasons.isEmpty()) {
                System.err.println("Error: Your local changes or untracked files would be overwritten by checkout:");
                for (String reason : unsafeReasons) {
                    System.err.println("  - " + reason);
                }
                System.err.println("Please commit or remove your changes before switching.");
                return;
            }

            // 4. ATOMIC PREPARATION: Write all target blobs into .jvault/checkout-tmp/ first
            deleteRecursively(stagingTmpDir);
            deleteRecursively(backupTmpDir);
            Files.createDirectories(stagingTmpDir);

            for (Map.Entry<String, String> entry : targetFiles.entrySet()) {
                String relPath = entry.getKey();
                String blobHash = entry.getValue();

                Path stagedFile = stagingTmpDir.resolve(relPath).normalize();
                if (!stagedFile.startsWith(stagingTmpDir)) {
                    throw new IOException("Invalid staged path: " + relPath);
                }

                Blob blob = objectStore.readBlob(blobHash);
                Files.createDirectories(stagedFile.getParent());
                Files.write(stagedFile, blob.getContent());
            }

            // 5. ATOMIC SWAP WITH ROLLBACK: Move old tracked files to backupTmpDir, then move prepared files in
            Files.createDirectories(backupTmpDir);
            List<String> backedUpFiles = new ArrayList<>();

            try {
                // 5a. Move old tracked files aside into backupTmpDir
                for (String oldPath : currentIndexFiles.keySet()) {
                    Path oldFile = repo.getWorkTree().resolve(oldPath);
                    if (Files.exists(oldFile)) {
                        Path backupFile = backupTmpDir.resolve(oldPath);
                        Files.createDirectories(backupFile.getParent());
                        Files.move(oldFile, backupFile, StandardCopyOption.REPLACE_EXISTING);
                        backedUpFiles.add(oldPath);
                        cleanEmptyParentDirs(oldFile.getParent(), repo.getWorkTree());
                    }
                }

                // 5b. Move prepared files from stagingTmpDir into working tree
                Path workTreeRoot = repo.getWorkTree().normalize();
                for (String targetPath : targetFiles.keySet()) {
                    Path preparedFile = stagingTmpDir.resolve(targetPath).normalize();
                    Path destFile = workTreeRoot.resolve(targetPath).normalize();
                    if (!destFile.startsWith(workTreeRoot)||destFile.equals(workTreeRoot)) {
                        throw new IllegalArgumentException("Invalid checkout path: "+ targetPath);
                    }
                    if(Files.isDirectory(destFile)){
                        throw new IOException("Cannot overwrite existing directory with file: " + targetPath);
                    }
                    Files.createDirectories(destFile.getParent());
                    Files.move(preparedFile, destFile, StandardCopyOption.REPLACE_EXISTING);
                }

                // 5c. Update index, then update HEAD last
                indexManager.save(targetFiles);

                if (isBranch) {
                    refManager.updateHeadToBranch(target);
                    System.out.println("Switched to branch '" + target + "'");
                } else {
                    refManager.updateHeadDetached(targetCommitHash);
                    System.out.println("HEAD is now at [" + targetCommitHash.substring(0, 7) + "] " + targetCommit.getMessage());
                }

            } catch (IOException swapFailure) {
                // Roll back any partially moved target files and restore backed-up tracked files
                for (String targetPath : targetFiles.keySet()) {
                    Path destFile = repo.getWorkTree().resolve(targetPath);
                    if (Files.isRegularFile(destFile)) {
                        Files.deleteIfExists(destFile);
                        cleanEmptyParentDirs(destFile.getParent(), repo.getWorkTree());
                    }
                }
                for (String restoredPath : backedUpFiles) {
                    Path backupFile = backupTmpDir.resolve(restoredPath);
                    Path originalFile = repo.getWorkTree().resolve(restoredPath);
                    if (Files.exists(backupFile)) {
                        Files.createDirectories(originalFile.getParent());
                        Files.move(backupFile, originalFile, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                throw swapFailure;
            }
        }catch (UnsupportedOperationException e){
            System.err.println("Error: "+e.getMessage());
        }
        catch (IOException | IllegalArgumentException e) {
            System.err.println("Error: Checkout failed: " + e.getMessage());
        } finally {
            try {
                deleteRecursively(stagingTmpDir);
                deleteRecursively(backupTmpDir);
            } catch (IOException ignored) {
            }
        }
    }
    private Set<String> collectParentDirs(Set<String> paths) {
        Set<String> dirs = new TreeSet<>();
        for (String path : paths) {
            int idx = path.indexOf('/');
            while (idx != -1) {
                dirs.add(path.substring(0, idx));
                idx = path.indexOf('/', idx + 1);
            }
        }
        return dirs;
    }
    private boolean hasTrackedFilesUnder(Set<String> trackedPaths, String dirPrefix) {
        String prefix = dirPrefix + "/";
        for (String tracked : trackedPaths) {
            if (tracked.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
    private void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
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
                    .toList();

            for (Path path : paths) {
                if (Files.isSymbolicLink(path)) {
                    throw new UnsupportedOperationException("symbolic links are not supported.");
                }
            }

            for (Path file : paths) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    String relPath = repo.getWorkTree().relativize(file).toString().replace("\\", "/");
                    String hash = Blob.fromFile(file).getHash();
                    files.put(relPath, hash);
                }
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
