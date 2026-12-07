package com.jvault.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import com.jvault.util.FileUtils;

public class IndexManager {
    private final Repository repository;
    private final ObjectMapper objectMapper;

    public IndexManager(Repository repository) {
        this.repository = repository;
        this.objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    }

    /**
     * Loads the current staging index from .jvault/index (sorted by file path).
     */
    public Map<String, String> load() throws IOException {
        Path indexFile = repository.getIndexFile();
        if (!Files.exists(indexFile) || Files.size(indexFile) == 0) {
            return new TreeMap<>();
        }
        return objectMapper.readValue(indexFile.toFile(), new TypeReference<TreeMap<String, String>>() {});
    }

    /**
     * Saves the staging index map as formatted JSON into .jvault/index.
     */
    public void save(Map<String, String> index) throws IOException {
        byte[] jsonBytes = objectMapper.writeValueAsBytes(index);
        FileUtils.writeBytesAtomically(repository.getIndexFile(), jsonBytes);
    }

    /**
     * Updates or adds a single file entry in the staging index and persists it.
     */
    public void stageFile(String relativePath, String blobHash) throws IOException {
        Map<String, String> index = load();
        String normalizedPath = relativePath.replace("\\", "/");
        index.put(normalizedPath, blobHash);
        save(index);
    }
    /**
     * Removes a file entry from the staging index and persists it.
     */
    public void unstageFile(String relativePath) throws IOException {
        Map<String, String> index = load();
        String normalizedPath = relativePath.replace("\\", "/");
        index.remove(normalizedPath);
        save(index);
    }
}