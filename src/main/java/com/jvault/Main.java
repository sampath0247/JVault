package com.jvault;

import com.jvault.commands.*;
import com.jvault.objects.Blob;
import com.jvault.objects.ObjectStore;
import com.jvault.objects.Tree;
import com.jvault.objects.TreeEntry;
import com.jvault.repository.IndexManager;
import com.jvault.repository.Repository;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

public class Main {

    public static void main(String[] args) {
        int exitCode = run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    /**
     * Executes a JVault CLI command and returns 0 on success or 1 on error.
     */
    public static int run(String[] args) {
        if (args.length == 0) {
            printUsage();
            return 1;
        }

        String command = args[0];

        try {
            switch (command) {
                case "init" -> new InitCommand().execute();

                case "add" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault add <path>...");
                        return 1;
                    }
                    List<String> targets = Arrays.asList(args).subList(1, args.length);
                    new AddCommand().execute(targets);
                }

                case "rm" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault rm <path>...");
                        return 1;
                    }
                    List<String> targets = Arrays.asList(args).subList(1, args.length);
                    new RmCommand().execute(targets);
                }

                case "commit" -> {
                    String message = parseCommitMessage(args);
                    if (message == null || message.isBlank()) {
                        System.err.println("Usage: jvault commit -m \"<message>\"");
                        return 1;
                    }
                    new CommitCommand().execute(message);
                }

                case "log" -> new LogCommand().execute();

                case "status" -> new StatusCommand().execute();

                case "branch" -> {
                    String branchName = args.length >= 2 ? args[1] : null;
                    new BranchCommand().execute(branchName);
                }

                case "checkout" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault checkout <branch|commit>");
                        return 1;
                    }
                    new CheckoutCommand().execute(args[1]);
                }

                case "diff" -> new DiffCommand().execute(args);

                case "hash-object" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault hash-object <file>");
                        return 1;
                    }
                    Blob blob = Blob.fromFile(Path.of(args[1]));
                    ObjectStore store = new ObjectStore(Repository.current());
                    String hash = store.writeBlob(blob);
                    System.out.println(hash);
                }

                case "cat-file" -> {
                    if (args.length < 2) {
                        System.err.println("Usage: jvault cat-file <hash>");
                        return 1;
                    }
                    ObjectStore store = new ObjectStore(Repository.current());
                    Blob blob = store.readBlob(args[1]);
                    System.out.print(new String(blob.getContent(), StandardCharsets.UTF_8));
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
                        return 1;
                    }
                    ObjectStore store = new ObjectStore(Repository.current());
                    Tree tree = store.readTree(args[1]);
                    for (TreeEntry entry : tree.getEntries()) {
                        System.out.println(entry);
                    }
                }

                case "help", "--help", "-h" -> printUsage();

                default -> {
                    System.err.println("Unknown command: " + command);
                    printUsage();
                    return 1;
                }
            }
            return 0;

        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            return 1;
        }
    }

    /**
     * Supports both `jvault commit -m "<message>"` (or `--message`) and positional `jvault commit "<message>"`.
     */
    private static String parseCommitMessage(String[] args) {
        if (args.length < 2) {
            return null;
        }
        if (args[1].equals("-m") || args[1].equals("--message")) {
            if (args.length < 3) {
                return null;
            }
            return String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        }
        return String.join(" ", Arrays.copyOfRange(args, 1, args.length));
    }

    private static void printUsage() {
        System.out.println("Usage: jvault <command> [args]");
        System.out.println();
        System.out.println("Available commands:");
        System.out.println("  jvault init");
        System.out.println("  jvault add <path>...");
        System.out.println("  jvault rm <path>...");
        System.out.println("  jvault commit -m <message>");
        System.out.println("  jvault status");
        System.out.println("  jvault log");
        System.out.println("  jvault branch [name]");
        System.out.println("  jvault checkout <branch|commit>");
        System.out.println("  jvault diff [--staged] [path]");
        System.out.println("  jvault diff <commit1> <commit2>");
    }
}