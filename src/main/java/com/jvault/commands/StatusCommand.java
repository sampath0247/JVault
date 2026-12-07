package com.jvault.commands;

import com.jvault.objects.*;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import com.jvault.refs.RefManager;
import java.nio.file.LinkOption;

public class StatusCommand {

    public void execute() {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        try {
            ObjectStore objectStore = new ObjectStore(repo);
            IndexManager indexManager = new IndexManager(repo);

            // 1. Load Latest Committed Tree (path -> blobHash)
            Map<String, String> headFiles = new TreeMap<>();
            RefManager refManager = new RefManager(repo);
            String headCommitHash = refManager.getHeadCommitHash();
            if (headCommitHash != null) {
                Commit headCommit = objectStore.readCommit(headCommitHash);
                flattenTree(headCommit.getTreeHash(), "", objectStore, headFiles);
            }

            // 2. Load Staging Index (path -> blobHash)
            Map<String, String> indexFiles = indexManager.load();

            // 3. Scan Working Directory (path -> current blobHash)
            Map<String, String> workingFiles = scanWorkingDirectory(repo);

            // --- Compare HEAD vs. Index ("Changes to be committed") ---
            List<String> stagedChanges = new ArrayList<>();
            Set<String> headAndIndexPaths = new TreeSet<>();
            headAndIndexPaths.addAll(headFiles.keySet());
            headAndIndexPaths.addAll(indexFiles.keySet());

            for (String path : headAndIndexPaths) {
                String headHash = headFiles.get(path);
                String indexHash = indexFiles.get(path);

                if (headHash == null && indexHash != null) {
                    stagedChanges.add("new file:   " + path);
                } else if (headHash != null && indexHash == null) {
                    stagedChanges.add("deleted:    " + path);
                } else if (!headHash.equals(indexHash)) {
                    stagedChanges.add("modified:   " + path);
                }
            }

            // --- Compare Index vs. Working Directory ("Changes not staged" & "Untracked") ---
            List<String> unstagedChanges = new ArrayList<>();
            List<String> untrackedFiles = new ArrayList<>();

            for (Map.Entry<String, String> entry : indexFiles.entrySet()) {
                String path = entry.getKey();
                String indexHash = entry.getValue();
                String workHash = workingFiles.get(path);

                if (workHash == null) {
                    unstagedChanges.add("deleted:    " + path);
                } else if (!indexHash.equals(workHash)) {
                    unstagedChanges.add("modified:   " + path);
                }
            }

            for (String workPath : workingFiles.keySet()) {
                if (!indexFiles.containsKey(workPath)) {
                    untrackedFiles.add(workPath);
                }
            }

            // --- Print Formatted Status Output ---
            String currentBranch = refManager.getCurrentBranchName();
            if (currentBranch != null) {
                System.out.println("On branch " + currentBranch);
            } else {
                String detachedHash = refManager.getHeadCommitHash();
                String shortHash = detachedHash != null && detachedHash.length() >= 7
                        ? detachedHash.substring(0, 7)
                        : String.valueOf(detachedHash);
                System.out.println("HEAD detached at " + shortHash);
            }
            System.out.println();

            if (!stagedChanges.isEmpty()) {
                System.out.println("Changes to be committed:");
                for (String change : stagedChanges) {
                    System.out.println("  " + change);
                }
                System.out.println();
            }

            if (!unstagedChanges.isEmpty()) {
                System.out.println("Changes not staged:");
                for (String change : unstagedChanges) {
                    System.out.println("  " + change);
                }
                System.out.println();
            }

            if (!untrackedFiles.isEmpty()) {
                System.out.println("Untracked files:");
                for (String file : untrackedFiles) {
                    System.out.println("  " + file);
                }
                System.out.println();
            }

            if (stagedChanges.isEmpty() && unstagedChanges.isEmpty() && untrackedFiles.isEmpty()) {
                System.out.println("Nothing to commit, working tree clean");
            }

        } catch (UnsupportedOperationException e){
            System.err.println("Error: "+e.getMessage());
        }
        catch (IOException e) {
            System.err.println("Error: Failed to check repository status: " + e.getMessage());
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
}