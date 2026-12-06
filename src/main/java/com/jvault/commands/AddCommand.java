package com.jvault.commands;

import com.jvault.objects.Blob;
import com.jvault.objects.ObjectStore;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.nio.file.LinkOption;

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

                if (!targetPath.startsWith(repo.getWorkTree())) {
                    System.err.println("Error: '" + target + "' is outside the repository work tree");
                    return;
                }

                String relTarget = repo.getWorkTree().relativize(targetPath).toString().replace("\\", "/");

                if(Files.isSymbolicLink(targetPath)){
                    System.err.println("Error: symbolic links are not supported.");
                    return;
                }

                if (!Files.exists(targetPath)) {
                    if (index.containsKey(relTarget)) {
                        index.remove(relTarget);
                        System.out.println("Staged deletion: " + relTarget);
                        continue;
                    }
                    System.err.println("Error: pathspec '" + target + "' did not match any files");
                    return;
                }

                if (Files.isDirectory(targetPath)) {
                    if (!stageDirectory(targetPath, relTarget, repo, objectStore, index)) {
                        return;
                    }
                } else if (Files.isRegularFile(targetPath)) {
                    stageSingleFile(targetPath, repo, objectStore, index);
                }
            }

            indexManager.save(index);

        } catch (IOException e) {
            System.err.println("Error: Failed to stage files: " + e.getMessage());
        }
    }

    private boolean stageDirectory(Path dirPath, String relDir, Repository repo, ObjectStore store, Map<String, String> index) throws IOException {
        String prefix = relDir.isEmpty() ? "" : relDir + "/";
        Iterator<String> it = index.keySet().iterator();
        while (it.hasNext()) {
            String trackedPath = it.next();
            if (prefix.isEmpty() || trackedPath.startsWith(prefix)) {
                Path diskFile = repo.getWorkTree().resolve(trackedPath);
                if (!Files.exists(diskFile)) {
                    it.remove();
                    System.out.println("Staged deletion: " + trackedPath);
                }
            }
        }

        try (Stream<Path> walk = Files.walk(dirPath)) {
            List<Path> entries = walk
                    .filter(path -> !path.startsWith(repo.getJvaultDir()))
                    .toList();
            for (Path entry : entries) {
                if (Files.isSymbolicLink(entry)) {
                    System.err.println("Error: symbolic links are not supported.");
                    return false;
                }
            }

            for (Path file : entries) {
                if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    stageSingleFile(file, repo, store, index);
                }
            }
        }
        return true;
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