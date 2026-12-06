package com.jvault.commands;

import com.jvault.objects.Commit;
import com.jvault.objects.ObjectStore;
import com.jvault.repository.Repository;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import com.jvault.refs.RefManager;

public class LogCommand {

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault());

    public void execute() {
        Repository repo = Repository.current();
        if (!repo.exists()) {
            System.err.println("Error: Not a JVault repository. Run 'jvault init' first.");
            return;
        }

        try {
            RefManager refManager = new RefManager(repo);
            String currentHash = refManager.getHeadCommitHash();
            if (currentHash == null) {
                System.out.println("No commits yet.");
                return;
            }

            ObjectStore objectStore = new ObjectStore(repo);

            while (currentHash != null) {
                Commit commit = objectStore.readCommit(currentHash);
                String formattedDate = DATE_FORMATTER.format(Instant.ofEpochSecond(commit.getTimestamp()));

                System.out.println("Commit:  " + currentHash);
                System.out.println("Author:  " + commit.getAuthor());
                System.out.println("Date:    " + formattedDate);
                System.out.println("Message: " + commit.getMessage());
                System.out.println();

                currentHash = commit.getParentHash();
            }

        } catch (IOException e) {
            System.err.println("Error: Failed to read commit history: " + e.getMessage());
        }
    }
}