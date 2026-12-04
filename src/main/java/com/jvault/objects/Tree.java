package com.jvault.objects;

import com.jvault.util.HashUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class Tree {
    private final List<TreeEntry> entries;

    public Tree(List<TreeEntry> entries) {
        List<TreeEntry> sorted = new ArrayList<>(entries);
        Collections.sort(sorted);
        this.entries = Collections.unmodifiableList(sorted);
    }

    public List<TreeEntry> getEntries() {
        return entries;
    }

    /**
     * Canonical format: "tree <body-length>\0<type> <hash> <name>\n..."
     */
    public byte[] serialize() {
        StringBuilder bodyBuilder = new StringBuilder();
        for (TreeEntry entry : entries) {
            bodyBuilder.append(entry.getType().getLabel())
                    .append(' ')
                    .append(entry.getHash())
                    .append(' ')
                    .append(entry.getName())
                    .append('\n');
        }
        byte[] body = bodyBuilder.toString().getBytes(StandardCharsets.UTF_8);
        byte[] header = ("tree " + body.length + "\0").getBytes(StandardCharsets.UTF_8);

        ByteArrayOutputStream out = new ByteArrayOutputStream(header.length + body.length);
        out.write(header, 0, header.length);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    public String getHash() {
        return HashUtils.sha256(serialize());
    }

    public static Tree deserialize(byte[] rawObjectBytes) {
        int nullIndex = -1;
        for (int i = 0; i < rawObjectBytes.length; i++) {
            if (rawObjectBytes[i] == 0) {
                nullIndex = i;
                break;
            }
        }
        if (nullIndex == -1) {
            throw new IllegalArgumentException("Corrupt tree object: missing null header separator");
        }

        String header = new String(rawObjectBytes, 0, nullIndex, StandardCharsets.UTF_8);
        if (!header.startsWith("tree ")) {
            throw new IllegalArgumentException("Invalid object type: expected 'tree', got '" + header + "'");
        }

        int expectedLength = Integer.parseInt(header.substring(5));
        byte[] bodyBytes = Arrays.copyOfRange(rawObjectBytes, nullIndex + 1, rawObjectBytes.length);
        if (bodyBytes.length != expectedLength) {
            throw new IllegalArgumentException("Corrupt tree: byte length mismatch");
        }

        String body = new String(bodyBytes, StandardCharsets.UTF_8);
        List<TreeEntry> parsedEntries = new ArrayList<>();
        if (!body.isEmpty()) {
            for (String line : body.split("\n")) {
                if (line.isEmpty()) continue;
                int firstSpace = line.indexOf(' ');
                int secondSpace = line.indexOf(' ', firstSpace + 1);
                if (firstSpace == -1 || secondSpace == -1) {
                    throw new IllegalArgumentException("Corrupt tree entry line: " + line);
                }
                TreeEntry.Type type = TreeEntry.Type.fromLabel(line.substring(0, firstSpace));
                String hash = line.substring(firstSpace + 1, secondSpace);
                String name = line.substring(secondSpace + 1);
                parsedEntries.add(new TreeEntry(type, name, hash));
            }
        }
        return new Tree(parsedEntries);
    }

    /**
     * Recursively builds Tree objects bottom-up from a flat staging index map,
     * writes every subtree and the root tree to ObjectStore, and returns the root tree hash.
     */
    public static String buildFromIndex(Map<String, String> index, ObjectStore store) throws IOException {
        if (index == null || index.isEmpty()) {
            throw new IllegalStateException("Cannot build tree from an empty staging index.");
        }

        // Group entries at the current directory level:
        // Direct files -> TreeEntry(BLOB, name, hash)
        // Subdirectories -> subMap of relative paths inside that subdirectory
        Map<String, String> directFiles = new TreeMap<>();
        Map<String, Map<String, String>> subDirs = new TreeMap<>();

        for (Map.Entry<String, String> entry : index.entrySet()) {
            String path = entry.getKey().replace("\\", "/");
            String hash = entry.getValue();

            int slashIdx = path.indexOf('/');
            if (slashIdx == -1) {
                directFiles.put(path, hash);
            } else {
                String dirName = path.substring(0, slashIdx);
                String remainingPath = path.substring(slashIdx + 1);
                subDirs.computeIfAbsent(dirName, k -> new TreeMap<>()).put(remainingPath, hash);
            }
        }

        List<TreeEntry> treeEntries = new ArrayList<>();

        for (Map.Entry<String, String> fileEntry : directFiles.entrySet()) {
            treeEntries.add(new TreeEntry(TreeEntry.Type.BLOB, fileEntry.getKey(), fileEntry.getValue()));
        }

        for (Map.Entry<String, Map<String, String>> dirEntry : subDirs.entrySet()) {
            String subTreeHash = buildFromIndex(dirEntry.getValue(), store);
            treeEntries.add(new TreeEntry(TreeEntry.Type.TREE, dirEntry.getKey(), subTreeHash));
        }

        Tree tree = new Tree(treeEntries);
        return store.writeTree(tree);
    }
}