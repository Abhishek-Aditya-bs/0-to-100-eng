/*
Problem 80: Apply Substitutions  [Arrays & Hashing | Medium]
LeetCode: 3481 - https://leetcode.com/problems/apply-substitutions/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a replacements mapping (a list of [key, value] pairs) and a string text containing
placeholders formatted as %var%, where var is a key in the mapping. Each replacement value may itself
contain placeholders. Replace every placeholder with its associated value, recursively expanding any
nested placeholders, and return the fully substituted string (with no placeholders remaining).

Constraints:
  All keys are unique. Each value is a non-empty string (<= 8 chars) possibly containing %key%
  placeholders. text is key placeholders joined by underscores. No cyclic dependencies (guarantees
  termination).

Example:
  Input:  replacements = [["A","bce"],["B","ace"],["C","abc%B%"]], text = "%A%_%B%_%C%"
  Output: "bce_ace_abcace"
  Explanation: %C% = "abc%B%" -> "abcace" after expanding %B%. Final: "bce_ace_abcace".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach repeatedly scans the text and replaces any %key% with its raw value, looping until no
placeholders remain. Each pass is O(length) and many passes may be needed as nested placeholders
unfold, and the same key can be re-expanded many times across different occurrences — leading to
redundant, potentially exponential repeated work for deeply nested values.

--- OPTIMAL (how I'd explain it in an interview) ---
Put the mapping in a HashMap key -> value. Fully RESOLVE each key once with DFS + memoization: to
resolve a key, expand its value by recursively resolving every nested placeholder it contains, then
cache the fully-expanded result so any later reference is an O(1) lookup. Because there are no cycles,
the recursion terminates; memoization makes each key's expansion computed exactly once. Finally split
text on '_', resolve each placeholder's key, and join with '_'.
*/

import java.util.*;

class ApplySubstitutions {

    private final Map<String, String> raw = new HashMap<>();      // key -> unexpanded value
    private final Map<String, String> resolved = new HashMap<>(); // key -> fully expanded value (memo)

    ApplySubstitutions(List<List<String>> replacements) {
        for (List<String> r : replacements) raw.put(r.get(0), r.get(1));
    }

    String applySubstitutions(List<List<String>> replacements, String text) {
        // text is %K1%_%K2%_... ; resolve each segment's key and rejoin with '_'.
        String[] parts = text.split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String key = stripPercent(parts[i]); // "%A%" -> "A"
            if (i > 0) sb.append('_');
            sb.append(resolve(key));
        }
        return sb.toString();
    }

    // Fully expand a value string, replacing every %key% recursively.
    private String resolve(String key) {
        if (resolved.containsKey(key)) return resolved.get(key); // memoized
        String value = raw.get(key);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < value.length()) {
            if (value.charAt(i) == '%') {
                int end = value.indexOf('%', i + 1); // find closing %
                String nestedKey = value.substring(i + 1, end);
                out.append(resolve(nestedKey)); // recurse + memo handles repeats
                i = end + 1;
            } else {
                out.append(value.charAt(i));
                i++;
            }
        }
        String full = out.toString();
        resolved.put(key, full); // cache fully-expanded form
        return full;
    }

    private static String stripPercent(String token) {
        return token.substring(1, token.length() - 1); // drop leading/trailing '%'
    }

    public static void main(String[] args) {
        List<List<String>> r1 = Arrays.asList(
                Arrays.asList("A", "bce"), Arrays.asList("B", "ace"), Arrays.asList("C", "abc%B%"));
        System.out.println(new ApplySubstitutions(r1).applySubstitutions(r1, "%A%_%B%_%C%"));
        // bce_ace_abcace

        List<List<String>> r2 = Arrays.asList(
                Arrays.asList("A", "abc"), Arrays.asList("B", "def"));
        System.out.println(new ApplySubstitutions(r2).applySubstitutions(r2, "%A%_%B%"));
        // abc_def
    }
}

/* COMPLEXITY: Time/Space O(total expanded length) thanks to memoization (each key expanded once).
   TIPS/GOTCHAS: No cycles guaranteed, so DFS terminates; memoize the FULLY expanded value, not the raw. */
