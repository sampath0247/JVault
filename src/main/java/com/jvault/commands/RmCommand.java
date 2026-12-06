package com.jvault.commands;

import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

public class RmCommand {

    public void execute(List<String> targets) {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        if (targets == null || targets.isEmpty()) {
            System.err.println("Error: Nothing specified, nothing removed. Usage: jvault rm <file>...");
            return;
        }

        try {
            IndexManager indexManager = new IndexManager(repo);
            Map<String, String> index = indexManager.load();

            for (String target : targets) {
                Path rawTarget = Paths.get(target);
                Path targetPath = rawTarget.isAbsolute()
                        ? rawTarget.normalize()
                        : repo.getWorkTree().resolve(rawTarget).normalize();

                // 1. Ensure path is inside the work tree
                if (!targetPath.startsWith(repo.getWorkTree())) {
                    System.err.println("Error: '" + target + "' is outside the repository work tree");
                    return;
                }

                String relPath = repo.getWorkTree().relativize(targetPath).toString().replace("\\", "/");

                // 2. Ensure file is tracked in the index
                if (!index.containsKey(relPath)) {
                    System.err.println("Error: pathspec '" + target + "' did not match any tracked files");
                    return;
                }

                // 3. Delete from working directory if it exists, then remove from index
                Files.deleteIfExists(targetPath);
                indexManager.unstageFile(relPath);
                index.remove(relPath);
                System.out.println("Removed: " + relPath);
            }

        } catch (IOException e) {
            System.err.println("Error: Failed to remove file: " + e.getMessage());
        }
    }
}