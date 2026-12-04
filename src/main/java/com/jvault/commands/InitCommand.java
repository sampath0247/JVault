package com.jvault.commands;

import com.jvault.repository.Repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class InitCommand {

    public void execute() {
        Repository repo = Repository.current();

        // 1. Prevent overwriting an existing repository
        if (repo.exists()) {
            System.out.println("JVault repository already initialized in " + repo.getJvaultDir());
            return;
        }

        try {
            // 2. Create .jvault, objects/, and refs/heads/ directories
            Files.createDirectories(repo.getObjectsDir());
            Files.createDirectories(repo.getHeadsDir());

            // 3. Create initial empty main branch ref file
            Files.createFile(repo.getMainBranchFile());

            // 4. Create HEAD pointing to refs/heads/main
            Files.writeString(
                    repo.getHeadFile(),
                    "ref: refs/heads/main" + System.lineSeparator(),
                    StandardCharsets.UTF_8
            );

            // 5. Create empty index file
            Files.createFile(repo.getIndexFile());

            // 6. Create basic config file
            String defaultConfig = "[core]\n\trepositoryformatversion = 0\n";
            Files.writeString(repo.getConfigFile(), defaultConfig, StandardCharsets.UTF_8);

            System.out.println("Initialized empty JVault repository in " + repo.getJvaultDir());

        } catch (IOException e) {
            System.err.println("Error: Failed to initialize JVault repository: " + e.getMessage());
        }
    }
}