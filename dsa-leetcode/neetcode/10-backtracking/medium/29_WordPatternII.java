/*
Problem 29: Word Pattern II  [Backtracking | Medium]
LeetCode: 291 - https://leetcode.com/problems/word-pattern-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a pattern and a string s, return true if s matches the pattern. A string s
matches a pattern if there is a bijective mapping of single characters in pattern
to non-empty substrings in s such that:
  - Each character in pattern maps to exactly one non-empty substring.
  - No two characters map to the same substring (the mapping is one-to-one /
    bijective).
Concatenating the mapped substrings in pattern order must reproduce s exactly.

Constraints:
  - 1 <= pattern.length, s.length <= 20
  - pattern and s consist of only lowercase English letters.

Example:
  Input:  pattern = "abab", s = "redblueredblue"
  Output: true
  Explanation: a->"red", b->"blue" gives "red"+"blue"+"red"+"blue" == s.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every way of cutting s into exactly pattern.length
non-empty pieces (a composition of the string), then for each cutting check
whether assigning piece i to pattern[i] forms a consistent bijection. The number
of compositions is C(|s|-1, k-1), exponential, and each check is O(|s|). With
sizes up to 20 it's feasible but does lots of redundant cutting work.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack over (pattern index, string index) together. At pattern[pi], if it's
already mapped, the next chars of s must start with that mapped substring — if so
advance both, else fail. If unmapped, try every possible non-empty substring of s
starting at si as its mapping; before committing, ensure no OTHER pattern char
already maps to that same substring (enforce the bijection via a "used substrings"
set). Recurse; on failure, undo the map and used-set entries and try a longer
substring. Success when both pattern and s are fully consumed simultaneously.
Pruning from the already-mapped prefix check makes it efficient.
*/

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

class WordPatternII {

    public boolean wordPatternMatch(String pattern, String s) {
        Map<Character, String> map = new HashMap<>(); // pattern char -> substring
        Set<String> used = new HashSet<>();           // substrings already assigned
        return backtrack(pattern, 0, s, 0, map, used);
    }

    private boolean backtrack(String pattern, int pi, String s, int si,
                              Map<Character, String> map, Set<String> used) {
        // Both fully consumed at the same time -> valid match.
        if (pi == pattern.length() && si == s.length()) return true;
        // One ran out before the other -> invalid.
        if (pi == pattern.length() || si == s.length()) return false;

        char c = pattern.charAt(pi);

        if (map.containsKey(c)) {
            // Already mapped: s must continue with that exact substring.
            String mapped = map.get(c);
            if (!s.startsWith(mapped, si)) return false;
            return backtrack(pattern, pi + 1, s, si + mapped.length(), map, used);
        }

        // Unmapped: try every non-empty substring starting at si.
        for (int end = si + 1; end <= s.length(); end++) {
            String candidate = s.substring(si, end);
            // Enforce bijection: this substring must not already be taken.
            if (used.contains(candidate)) continue;

            map.put(c, candidate);
            used.add(candidate);

            if (backtrack(pattern, pi + 1, s, end, map, used)) return true;

            // Undo and try a longer substring.
            map.remove(c);
            used.remove(candidate);
        }
        return false;
    }

    public static void main(String[] args) {
        WordPatternII sol = new WordPatternII();
        System.out.println(sol.wordPatternMatch("abab", "redblueredblue")); // true
        System.out.println(sol.wordPatternMatch("aaaa", "asdasdasdasd"));   // true
        System.out.println(sol.wordPatternMatch("aabb", "xyzabcxzyabc"));   // false
    }
}

/* COMPLEXITY: Time exponential in |s| worst case (~O(|s|^pattern.length)),
   Space O(|s|) for the map/set + recursion.
   TIPS/GOTCHAS: Must enforce BOTH directions of the bijection — track a "used
   substrings" set so two pattern chars can't map to the same substring. */
