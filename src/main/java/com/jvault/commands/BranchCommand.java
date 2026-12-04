package com.jvault.commands;

import com.jvault.refs.RefManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.util.List;

public class BranchCommand {

    public void execute(String branchName) {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        RefManager refManager = new RefManager(repo);

        try {
            if (branchName == null || branchName.isBlank()) {
                // List all branches and mark the active branch with *
                List<String> branches = refManager.listBranches();
                String currentBranch = refManager.getCurrentBranchName();

                for (String branch : branches) {
                    if (branch.equals(currentBranch)) {
                        System.out.println("* " + branch);
                    } else {
                        System.out.println("  " + branch);
                    }
                }
            } else {
                // Create a new branch pointing to the current commit
                refManager.createBranch(branchName);
                String commitHash = refManager.getBranchCommitHash(branchName);
                System.out.println("Created branch '" + branchName + "' at " + commitHash.substring(0, 7));
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            System.err.println("Error: " + e.getMessage());
        }
    }
}