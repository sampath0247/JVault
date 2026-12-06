package com.jvault;

import com.jvault.commands.InitCommand;
import com.jvault.objects.Blob;
import com.jvault.objects.ObjectStore;
import com.jvault.repository.Repository;
import com.jvault.commands.AddCommand;
import java.util.Arrays;
import java.util.List;
import com.jvault.objects.Tree;
import com.jvault.objects.TreeEntry;
import com.jvault.commands.AddCommand;
import com.jvault.commands.InitCommand;
import com.jvault.objects.Blob;
import com.jvault.objects.ObjectStore;
import com.jvault.objects.Tree;
import com.jvault.objects.TreeEntry;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;
import java.util.Arrays;
import java.util.List;
import com.jvault.commands.CommitCommand;
import com.jvault.commands.LogCommand;
import com.jvault.commands.StatusCommand;
import com.jvault.commands.BranchCommand;


import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import com.jvault.commands.CheckoutCommand;
import com.jvault.commands.DiffCommand;
import com.jvault.commands.RmCommand;

public class Main {
    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            return;
        }

        String command = args[0];

        try {
            switch (command) {
                case "rm" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault rm <file>...");
                        return;
                    }
                    List<String> targets = Arrays.asList(args).subList(1, args.length);
                    new RmCommand().execute(targets);
                }
                case "diff" -> new DiffCommand().execute(args);
                case "checkout" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault checkout <branch|commit-hash>");
                        return;
                    }
                    new CheckoutCommand().execute(args[1]);
                }
                case "branch" -> {
                    String branchName = args.length >= 2 ? args[1] : null;
                    new BranchCommand().execute(branchName);
                }
                case "log" -> new LogCommand().execute();
                case "status" -> new StatusCommand().execute();
                case "commit" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault commit \"<message>\"");
                        return;
                    }
                    String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                    new CommitCommand().execute(message);
                }
                case "write-tree" -> {
                    Repository repo = Repository.current();
                    IndexManager indexManager = new IndexManager(repo);
                    ObjectStore store = new ObjectStore(repo);
                    String rootTreeHash = Tree.buildFromIndex(indexManager.load(), store);
                    System.out.println(rootTreeHash);
                }
                case "ls-tree" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault ls-tree <tree-hash>");
                        return;
                    }
                    ObjectStore store = new ObjectStore(Repository.current());
                    Tree tree = store.readTree(args[1]);
                    for (TreeEntry entry : tree.getEntries()) {
                        System.out.println(entry);
                    }
                }
                case "add" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault add <file|directory>...");
                        return;
                    }
                    List<String> targets = Arrays.asList(args).subList(1, args.length);
                    new AddCommand().execute(targets);
                }
                case "init" -> {
                    InitCommand initCommand = new InitCommand();
                    initCommand.execute();
                }
                case "hash-object" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault hash-object <file>");
                        return;
                    }
                    Path filePath = Paths.get(args[1]);
                    Blob blob = Blob.fromFile(filePath);
                    ObjectStore store = new ObjectStore(Repository.current());
                    String hash = store.writeBlob(blob);
                    System.out.println(hash);
                }
                case "cat-file" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault cat-file <hash>");
                        return;
                    }
                    ObjectStore store = new ObjectStore(Repository.current());
                    Blob blob = store.readBlob(args[1]);
                    System.out.print(new String(blob.getContent(), StandardCharsets.UTF_8));
                }
                case "help", "--help", "-h" -> printUsage();
                default -> {
                    System.err.println("Unknown command: '" + command + "'");
                    printUsage();
                }
            }
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
        }
    }

    private static void printUsage() {
        System.out.println("Usage: jvault <command>");
        System.out.println("Available commands:");
        System.out.println("  init         Initialize a new JVault repository");
        System.out.println("  hash-object  Hash and store a file in .jvault/objects");
        System.out.println("  cat-file     Read and print a stored object by hash");
    }
}