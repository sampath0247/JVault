package com.jvault.objects;
import com.jvault.util.HashUtils;
public class TreeEntry implements Comparable<TreeEntry> {
    public enum Type {
        BLOB("blob"),
        TREE("tree");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static Type fromLabel(String label) {
            return switch (label) {
                case "blob" -> BLOB;
                case "tree" -> TREE;
                default -> throw new IllegalArgumentException("Unknown tree entry type: " + label);
            };
        }
    }

    private final Type type;
    private final String name;
    private final String hash;

    public TreeEntry(Type type, String name, String hash) {
        if (name == null || name.isEmpty()
                || name.equals(".") || name.equals("..")
                || name.contains("/") || name.contains("\\") || name.contains("\0")) {
            throw new IllegalArgumentException("Invalid entry name: '" + name + "'");
        }
        if (!HashUtils.isValidSha256(hash)) {
            throw new IllegalArgumentException("Invalid entry hash: must be 64 lowercase hexadecimal characters.");
        }
        this.type = type;
        this.name = name;
        this.hash = hash;
    }

    public Type getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public String getHash() {
        return hash;
    }

    @Override
    public int compareTo(TreeEntry other) {
        return this.name.compareTo(other.name);
    }

    @Override
    public String toString() {
        return type.getLabel() + " " + hash + " " + name;
    }
}