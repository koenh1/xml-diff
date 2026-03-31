package com.wolterskluwer.wkbe.xmldiff.engine;

import com.wolterskluwer.wkbe.xmldiff.model.StringEdit;

import java.util.ArrayList;
import java.util.List;

/**
 * Computes the shortest edit sequence between two strings at the character
 * level,
 * using the Myers diff algorithm. Consecutive same-type edits are consolidated
 * into chunks.
 */
public class StringDiffEngine {

    /**
     * Compute character-level diff between two strings.
     */
    public List<StringEdit> diff(String oldStr, String newStr) {
        if (oldStr.equals(newStr)) {
            return List.of(new StringEdit.Keep(oldStr));
        }
        if (oldStr.isEmpty()) {
            return List.of(new StringEdit.Insert(newStr));
        }
        if (newStr.isEmpty()) {
            return List.of(new StringEdit.Remove(oldStr));
        }

        // Myers diff on characters
        char[] a = oldStr.toCharArray();
        char[] b = newStr.toCharArray();
        int n = a.length;
        int m = b.length;
        int max = n + m;

        // V arrays for forward search, indexed by k + max
        int[] v = new int[2 * max + 1];
        List<int[]> trace = new ArrayList<>();

        for (int d = 0; d <= max; d++) {
            trace.add(v.clone());
            for (int k = -d; k <= d; k += 2) {
                int x;
                if (k == -d || (k != d && v[k - 1 + max] < v[k + 1 + max])) {
                    x = v[k + 1 + max]; // move down (insert)
                } else {
                    x = v[k - 1 + max] + 1; // move right (delete)
                }
                int y = x - k;
                // Follow diagonal (match)
                while (x < n && y < m && a[x] == b[y]) {
                    x++;
                    y++;
                }
                v[k + max] = x;
                if (x >= n && y >= m) {
                    return backtrack(trace, a, b, d, max);
                }
            }
        }

        // Should not reach here
        throw new IllegalStateException("Diff computation failed");
    }

    private List<StringEdit> backtrack(List<int[]> trace, char[] a, char[] b, int d, int max) {
        List<StringEdit> edits = new ArrayList<>();
        int x = a.length;
        int y = b.length;

        for (int i = d; i > 0; i--) {
            int[] v = trace.get(i);
            int k = x - y;

            int prevK;
            if (k == -i || (k != i && v[k - 1 + max] < v[k + 1 + max])) {
                prevK = k + 1;
            } else {
                prevK = k - 1;
            }

            int prevX = v[prevK + max];
            int prevY = prevX - prevK;

            // Diagonal moves (matches)
            while (x > prevX && y > prevY) {
                x--;
                y--;
                edits.add(new StringEdit.Keep(String.valueOf(a[x])));
            }

            if (x == prevX) {
                // Insert
                y--;
                edits.add(new StringEdit.Insert(String.valueOf(b[y])));
            } else {
                // Delete
                x--;
                edits.add(new StringEdit.Remove(String.valueOf(a[x])));
            }
        }

        // Remaining diagonal
        while (x > 0 && y > 0) {
            x--;
            y--;
            edits.add(new StringEdit.Keep(String.valueOf(a[x])));
        }

        // Reverse to get correct order
        List<StringEdit> reversed = new ArrayList<>(edits.size());
        for (int i = edits.size() - 1; i >= 0; i--) {
            reversed.add(edits.get(i));
        }

        return consolidate(reversed);
    }

    /**
     * Consolidate consecutive edits of the same type into single chunks.
     */
    private List<StringEdit> consolidate(List<StringEdit> edits) {
        if (edits.isEmpty())
            return edits;

        List<StringEdit> result = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        Class<?> currentType = null;

        for (StringEdit edit : edits) {
            if (edit.getClass() == currentType) {
                buffer.append(getText(edit));
            } else {
                if (currentType != null) {
                    result.add(createEdit(currentType, buffer.toString()));
                }
                currentType = edit.getClass();
                buffer.setLength(0);
                buffer.append(getText(edit));
            }
        }
        if (currentType != null) {
            result.add(createEdit(currentType, buffer.toString()));
        }

        return result;
    }

    private String getText(StringEdit edit) {
        if (edit instanceof StringEdit.Keep k)
            return k.text();
        if (edit instanceof StringEdit.Insert i)
            return i.text();
        if (edit instanceof StringEdit.Remove r)
            return r.text();
        throw new IllegalArgumentException("Unknown edit type: " + edit.getClass());
    }

    private StringEdit createEdit(Class<?> type, String text) {
        if (type == StringEdit.Keep.class)
            return new StringEdit.Keep(text);
        if (type == StringEdit.Insert.class)
            return new StringEdit.Insert(text);
        if (type == StringEdit.Remove.class)
            return new StringEdit.Remove(text);
        throw new IllegalArgumentException("Unknown edit type: " + type);
    }
}
