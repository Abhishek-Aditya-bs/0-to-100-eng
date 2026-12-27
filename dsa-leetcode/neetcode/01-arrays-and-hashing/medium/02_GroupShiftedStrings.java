/*
Problem 02: Group Shifted Strings  [Arrays & Hashing | Medium]
LeetCode: 249 - https://leetcode.com/problems/group-shifted-strings/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
We can "shift" a string by shifting each of its letters to its successive letter,
wrapping z -> a. For example "abc" -> "bcd" -> "cde". Two strings belong to the same
group if one can be obtained from the other by a sequence of such shifts.
Given an array of strings, group all strings that belong to the same shifting sequence.
Return the groups in any order.

Constraints: 1 <= strings.length <= 200; 1 <= strings[i].length <= 50; lowercase letters.

Example:
  Input:  ["abc","bcd","acef","xyz","az","ba","a","z"]
  Output: [["abc","bcd","xyz"], ["acef"], ["az","ba"], ["a","z"]]
  Explanation: "abc" and "bcd" have the same gap pattern (each adjacent diff = 1),
               so they group together; single chars all group together, etc.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach compares every pair of strings: for two strings of equal length, check
whether shifting one by a constant offset produces the other. That is O(n^2 * L) pair
comparisons and is clunky because it does not give a canonical bucket to drop each string
into. It also needs special handling to avoid double counting groups.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: strings in the same group share the same sequence of consecutive
character differences (mod 26). Compute a canonical key for each string as the tuple of
(s[i] - s[0]) mod 26 for all i. Equal-key strings differ only by a uniform shift, so I use
a hash map from key -> list of strings and bucket each string in one pass. The mod-26 wrap
handles z->a correctly. O(N*L) overall.
*/

import java.util.*;

class GroupShiftedStrings {

    static List<List<String>> groupStrings(String[] strings) {
        Map<String, List<String>> groups = new HashMap<>();
        for (String s : strings) {
            String key = buildKey(s);            // canonical shift-invariant signature
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(s);
        }
        return new ArrayList<>(groups.values());
    }

    // Key = differences of each char from the first char, taken mod 26 (wrap z->a).
    private static String buildKey(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            int diff = (s.charAt(i) - s.charAt(0) + 26) % 26; // +26 to keep non-negative
            sb.append(diff).append(',');                      // delimiter avoids 1|2 vs 12 clash
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        String[] in = {"abc","bcd","acef","xyz","az","ba","a","z"};
        System.out.println(groupStrings(in));
        // e.g. [[abc, bcd, xyz], [acef], [az, ba], [a, z]] (order may vary)
    }
}

/* COMPLEXITY: Time O(N*L), Space O(N*L) for keys/buckets (N strings, L max length).
   TIPS/GOTCHAS: Always +26 before %26 so negative diffs wrap correctly; use a delimiter in
   the key so multi-digit diffs don't collide. */
