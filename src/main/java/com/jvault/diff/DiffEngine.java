package com.jvault.diff;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DiffEngine {

    private static final int MAX_DIFF_BYTES = 1_048_576; // 1 MB limit
    private static final int MAX_DIFF_LINES = 5_000;     // Prevents O(m*n) memory blowup

    /**
     * Computes a unified-style line-by-line diff between oldBytes and newBytes using LCS.
     * Detects binary content (0x00 byte) and enforces size/line limits safely.
     */
    public List<String> diff(byte[] oldBytes, byte[] newBytes) {
        byte[] safeOld = oldBytes == null ? new byte[0] : oldBytes;
        byte[] safeNew = newBytes == null ? new byte[0] : newBytes;

        if (Arrays.equals(safeOld, safeNew)) {
            return Collections.emptyList();
        }

        // 1. Detect binary content (contains NUL byte 0x00)
        if (isBinary(safeOld) || isBinary(safeNew)) {
            return List.of("Binary files differ");
        }

        // 2. Guard against excessively large files before allocating the LCS matrix
        if (safeOld.length > MAX_DIFF_BYTES || safeNew.length > MAX_DIFF_BYTES) {
            return List.of("Diff skipped: file exceeds maximum diff size (" + MAX_DIFF_BYTES + " bytes)");
        }

        List<String> oldLines = splitLines(safeOld);
        List<String> newLines = splitLines(safeNew);

        if (oldLines.equals(newLines)) {
            return Collections.emptyList();
        }

        if (oldLines.size() > MAX_DIFF_LINES || newLines.size() > MAX_DIFF_LINES) {
            return List.of("Diff skipped: file exceeds maximum line limit (" + MAX_DIFF_LINES + " lines)");
        }

        int m = oldLines.size();
        int n = newLines.size();

        // Build LCS DP table bottom-up
        int[][] dp = new int[m + 1][n + 1];
        for (int i = m - 1; i >= 0; i--) {
            for (int j = n - 1; j >= 0; j--) {
                if (oldLines.get(i).equals(newLines.get(j))) {
                    dp[i][j] = 1 + dp[i + 1][j + 1];
                } else {
                    dp[i][j] = Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
        }

        // Backtrack to emit context, removed (-), and added (+) lines
        List<String> result = new ArrayList<>();
        int i = 0, j = 0;
        while (i < m && j < n) {
            if (oldLines.get(i).equals(newLines.get(j))) {
                result.add("  " + oldLines.get(i));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                result.add("- " + oldLines.get(i));
                i++;
            } else {
                result.add("+ " + newLines.get(j));
                j++;
            }
        }

        while (i < m) {
            result.add("- " + oldLines.get(i));
            i++;
        }

        while (j < n) {
            result.add("+ " + newLines.get(j));
            j++;
        }

        return result;
    }

    private boolean isBinary(byte[] bytes) {
        int checkLimit = Math.min(bytes.length, 8192);
        for (int i = 0; i < checkLimit; i++) {
            if (bytes[i] == 0x00) {
                return true;
            }
        }
        return false;
    }

    private List<String> splitLines(byte[] bytes) {
        if (bytes.length == 0) {
            return Collections.emptyList();
        }
        String text = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n");
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        return Arrays.asList(text.split("\n", -1));
    }
}