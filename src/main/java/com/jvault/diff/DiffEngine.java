package com.jvault.diff;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class DiffEngine {

    /**
     * Computes a unified-style line-by-line diff between oldBytes and newBytes using LCS.
     * Returns formatted diff lines prefixed with "- ", "+ ", or "  " (context),
     * or an empty list if contents are identical.
     */
    public List<String> diff(byte[] oldBytes, byte[] newBytes) {
        List<String> oldLines = splitLines(oldBytes);
        List<String> newLines = splitLines(newBytes);

        if (oldLines.equals(newLines)) {
            return Collections.emptyList();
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

    private List<String> splitLines(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return Collections.emptyList();
        }
        String text = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n");
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        return Arrays.asList(text.split("\n", -1));
    }
}