package com.jvault.commands;

import com.jvault.objects.Commit;
import com.jvault.objects.ObjectStore;
import com.jvault.objects.Tree;
import com.jvault.refs.RefManager;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.util.Map;

public class CommitCommand {

    public void execute(String message) {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        if (message == null || message.isBlank()) {
            System.err.println("Error: Commit message cannot be empty. Usage: jvault commit \"<message>\"");
            return;
        }

        try {
            IndexManager indexManager = new IndexManager(repo);
            ObjectStore objectStore = new ObjectStore(repo);
            RefManager refManager = new RefManager(repo);

            Map<String, String> index = indexManager.load();
            if (index.isEmpty()) {
                System.err.println("Error: Nothing to commit (staging index is empty).");
                return;
            }

            String treeHash = Tree.buildFromIndex(index, objectStore);

            String parentHash = refManager.getHeadCommitHash();
            if (parentHash != null) {
                Commit parentCommit = objectStore.readCommit(parentHash);
                if (parentCommit.getTreeHash().equals(treeHash)) {
                    System.err.println("Error: Nothing to commit (working tree matches parent commit).");
                    return;
                }
            }

            String author = System.getProperty("user.name", "Unknown");
            Commit commit = Commit.create(treeHash, parentHash, author, message);
            String commitHash = objectStore.writeCommit(commit);

            refManager.updateCurrentBranchCommit(commitHash);

            System.out.println("Committed [" + commitHash.substring(0, 7) + "] " + message);

        } catch (IOException e) {
            System.err.println("Error: Failed to create commit: " + e.getMessage());
        }
    }
}