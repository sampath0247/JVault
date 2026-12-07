package com.jvault.commands;

import com.jvault.diff.DiffEngine;
import com.jvault.objects.*;
import com.jvault.refs.RefManager;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import com.jvault.util.HashUtils;

public class DiffCommand {

    public void execute(String[] args) {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        try {
            ObjectStore store = new ObjectStore(repo);
            IndexManager indexManager = new IndexManager(repo);
            RefManager refManager = new RefManager(repo);
            DiffEngine diffEngine = new DiffEngine();

            // Mode 1: jvault diff --staged (Index vs. Latest Commit HEAD)
            if (args.length >= 2 && (args[1].equals("--staged") || args[1].equals("--cached"))) {
                String filterPath = args.length >= 3 ? args[2].replace("\\", "/") : null;
                Map<String, byte[]> headSnapshot = loadCommitSnapshot(refManager.getHeadCommitHash(), store);
                Map<String, byte[]> indexSnapshot = loadHashMapSnapshot(indexManager.load(), store);
                printSnapshotDiff(headSnapshot, indexSnapshot, filterPath, diffEngine);
                return;
            }

            // Mode 2: jvault diff <commit1> <commit2> (Two committed versions)
            if (args.length >= 3) {
                String commit1 = resolveCommitHash(args[1], repo);
                String commit2 = resolveCommitHash(args[2], repo);
                Map<String, byte[]> snap1 = loadCommitSnapshot(commit1, store);
                Map<String, byte[]> snap2 = loadCommitSnapshot(commit2, store);
                printSnapshotDiff(snap1, snap2, null, diffEngine);
                return;
            }

            // Mode 3: jvault diff [optional-file] (Working Directory vs. Index)
            String filterPath = args.length == 2 ? args[1].replace("\\", "/") : null;
            Map<String, String> index = indexManager.load();
            Map<String, byte[]> indexSnapshot = loadHashMapSnapshot(index, store);
            Map<String, byte[]> workingSnapshot = loadWorkingSnapshot(repo, index.keySet());
            printSnapshotDiff(indexSnapshot, workingSnapshot, filterPath, diffEngine);

        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Error: Diff failed: " + e.getMessage());
        }
    }

    private void printSnapshotDiff(
            Map<String, byte[]> oldSnap,
            Map<String, byte[]> newSnap,
            String filterPath,
            DiffEngine diffEngine
    ) {
        Set<String> allPaths = new TreeSet<>();
        allPaths.addAll(oldSnap.keySet());
        allPaths.addAll(newSnap.keySet());

        boolean anyDiff = false;

        for (String path : allPaths) {
            if (filterPath != null && !path.equals(filterPath)) {
                continue;
            }

            byte[] oldBytes = oldSnap.getOrDefault(path, new byte[0]);
            byte[] newBytes = newSnap.getOrDefault(path, new byte[0]);

            if (Arrays.equals(oldBytes, newBytes)) {
                continue;
            }

            List<String> lines = diffEngine.diff(oldBytes, newBytes);
            if (!lines.isEmpty()) {
                anyDiff = true;
                System.out.println("--- a/" + path);
                System.out.println("+++ b/" + path);
                for (String line : lines) {
                    System.out.println(line);
                }
                System.out.println();
            }
        }

        if (!anyDiff) {
            System.out.println("No differences found.");
        }
    }

    private Map<String, byte[]> loadCommitSnapshot(String commitHash, ObjectStore store) throws IOException {
        if (commitHash == null) {
            return Collections.emptyMap();
        }
        Commit commit = store.readCommit(commitHash);
        Map<String, String> treeHashes = new TreeMap<>();
        flattenTree(commit.getTreeHash(), "", store, treeHashes);
        return loadHashMapSnapshot(treeHashes, store);
    }

    private Map<String, byte[]> loadHashMapSnapshot(Map<String, String> pathToHash, ObjectStore store) throws IOException {
        Map<String, byte[]> snapshot = new TreeMap<>();
        for (Map.Entry<String, String> entry : pathToHash.entrySet()) {
            Blob blob = store.readBlob(entry.getValue());
            snapshot.put(entry.getKey(), blob.getContent());
        }
        return snapshot;
    }

    private Map<String, byte[]> loadWorkingSnapshot(Repository repo, Set<String> trackedPaths) throws IOException {
        Map<String, byte[]> snapshot = new TreeMap<>();
        for (String relPath : trackedPaths) {
            Path file = repo.getWorkTree().resolve(relPath);
            if (Files.exists(file) && Files.isRegularFile(file)) {
                snapshot.put(relPath, Files.readAllBytes(file));
            }
        }
        return snapshot;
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

    /**
     * Resolves full 64-char hash, short prefix (e.g., 7 chars), or branch name to a 64-char commit hash.
     */
    private String resolveCommitHash(String refOrHash, Repository repo) throws IOException {
        RefManager refManager = new RefManager(repo);
        if (refManager.branchExists(refOrHash)) {
            return refManager.getBranchCommitHash(refOrHash);
        }
        if (HashUtils.isValidSha256(refOrHash)) {
            return refOrHash;
        }
        if (HashUtils.isValidHexPrefix(refOrHash, 4)) {
            String dirPrefix = refOrHash.substring(0, 2);
            String filePrefix = refOrHash.substring(2);
            Path subDir = repo.getObjectsDir().resolve(dirPrefix);
            if (Files.isDirectory(subDir)) {
                try (Stream<Path> matches = Files.list(subDir)) {
                    List<String> found = matches
                            .map(p -> dirPrefix + p.getFileName().toString())
                            .filter(h -> h.startsWith(refOrHash))
                            .toList();
                    if (found.size() == 1) {
                        return found.get(0);
                    }
                }
            }
        }
        throw new IllegalArgumentException("Could not resolve commit or branch: '" + refOrHash + "'");
    }
}