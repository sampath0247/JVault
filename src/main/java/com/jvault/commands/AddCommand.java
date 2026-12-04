package com.jvault.commands;

import com.jvault.objects.Blob;
import com.jvault.objects.ObjectStore;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public class AddCommand {

    public void execute(List<String> targets) {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        if (targets == null || targets.isEmpty()) {
            System.err.println("Error: Nothing specified, nothing added. Usage: jvault add <file|directory>...");
            return;
        }

        try {
            ObjectStore objectStore = new ObjectStore(repo);
            IndexManager indexManager = new IndexManager(repo);
            Map<String, String> index = indexManager.load();

            for (String target : targets) {
                Path rawTarget = Paths.get(target);
                Path targetPath = rawTarget.isAbsolute()
                        ? rawTarget.normalize()
                        : repo.getWorkTree().resolve(rawTarget).normalize();

                if (!Files.exists(targetPath)) {
                    System.err.println("Error: pathspec '" + target + "' did not match any files");
                    return;
                }

                if (!targetPath.startsWith(repo.getWorkTree())) {
                    System.err.println("Error: '" + target + "' is outside the repository work tree");
                    return;
                }

                if (Files.isDirectory(targetPath)) {
                    stageDirectory(targetPath, repo, objectStore, index);
                } else if (Files.isRegularFile(targetPath)) {
                    stageSingleFile(targetPath, repo, objectStore, index);
                }
            }

            indexManager.save(index);

        } catch (IOException e) {
            System.err.println("Error: Failed to stage files: " + e.getMessage());
        }
    }

    private void stageDirectory(Path dirPath, Repository repo, ObjectStore store, Map<String, String> index) throws IOException {
        try (Stream<Path> walk = Files.walk(dirPath)) {
            List<Path> files = walk
                    .filter(path -> !path.startsWith(repo.getJvaultDir())) // Ignore .jvault itself
                    .filter(Files::isRegularFile)
                    .toList();

            for (Path file : files) {
                stageSingleFile(file, repo, store, index);
            }
        }
    }

    private void stageSingleFile(Path filePath, Repository repo, ObjectStore store, Map<String, String> index) throws IOException {
        if (filePath.startsWith(repo.getJvaultDir())) {
            return;
        }

        Blob blob = Blob.fromFile(filePath);
        String hash = store.writeBlob(blob);

        String relativePath = repo.getWorkTree().relativize(filePath).toString().replace("\\", "/");
        index.put(relativePath, hash);
        System.out.println("Staged: " + relativePath);
    }
}