/*
Problem 08: One Edit Distance  [Arrays & Hashing | Medium]
LeetCode: 161 - https://leetcode.com/problems/one-edit-distance/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given two strings s and t, return true if they are EXACTLY one edit distance apart,
otherwise false. One edit means exactly one of: insert a character, delete a character, or
replace a character. Note: identical strings (zero edits) return false.

Constraints: 0 <= s.length, t.length <= 1e4; s and t consist of lowercase letters,
uppercase letters, and digits.

Example:
  Input:  s = "ab", t = "acb"
  Output: true
  Explanation: Insert 'c' into s to get t. Exactly one edit.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach computes the full edit-distance DP between s and t (O(m*n) time and space)
and checks whether the result equals exactly 1. That is correct but overkill: we don't need
the exact distance for arbitrary values, only to decide whether it is precisely one.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: if lengths differ by more than 1, the answer is immediately false. Scan
both strings together until the first mismatch. If lengths are equal, the rest after the
mismatch must be identical (a replace). If they differ by one, skipping the mismatched char
in the longer string and comparing the remainders handles insert/delete. If no mismatch is
found, they are one apart only if their lengths differ by exactly 1 (a trailing insert).
Single pass, O(min(m,n)) time, O(1) space.
*/

class OneEditDistance {

    static boolean isOneEditDistance(String s, String t) {
        int m = s.length(), n = t.length();
        // Ensure s is the shorter (or equal) string to simplify casework.
        if (m > n) return isOneEditDistance(t, s);
        if (n - m > 1) return false;   // more than one length gap -> can't be one edit

        for (int i = 0; i < m; i++) {
            if (s.charAt(i) != t.charAt(i)) {            // first mismatch
                if (m == n) {
                    // Same length -> must be a replace; remainders must match.
                    return s.substring(i + 1).equals(t.substring(i + 1));
                } else {
                    // t is longer by 1 -> treat as insert: skip t[i], compare rest.
                    return s.substring(i).equals(t.substring(i + 1));
                }
            }
        }
        // No mismatch in the common prefix: one edit iff t has exactly one extra trailing char.
        return n - m == 1;
    }

    public static void main(String[] args) {
        System.out.println(isOneEditDistance("ab", "acb"));  // true (insert)
        System.out.println(isOneEditDistance("cab", "ad"));  // false
        System.out.println(isOneEditDistance("abc", "abc"));  // false (zero edits)
        System.out.println(isOneEditDistance("a", "ab"));    // true (trailing insert)
    }
}

/* COMPLEXITY: Time O(min(m,n)), Space O(1) (substring views aside).
   TIPS/GOTCHAS: Identical strings return FALSE (must be exactly one edit); normalize so the
   shorter string is first to collapse insert/delete into one case. */
