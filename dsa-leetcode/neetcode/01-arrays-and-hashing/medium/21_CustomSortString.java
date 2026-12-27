/*
Problem 21: Custom Sort String  [Arrays & Hashing | Medium]
LeetCode: 791 - https://leetcode.com/problems/custom-sort-string/

--- PROBLEM STATEMENT ---
You are given two strings `order` and `s`. All characters of `order` are unique
and were sorted in some custom order previously. Permute the characters of `s`
so that they match the order that `order` was sorted in. More specifically, if a
character `x` occurs before a character `y` in `order`, then `x` should occur
before `y` in the permuted string. Characters of `s` that do not appear in
`order` can be placed anywhere in the result. Return any permutation of `s` that
satisfies this property.

Constraints:
- 1 <= order.length <= 26, all characters of order are unique
- 1 <= s.length <= 200
- order and s consist of lowercase English letters
- All characters of order are unique

Example:
  Input:  order = "cba", s = "abcd"
  Output: "cbad"  (c,b,a in custom order; d unconstrained, appended)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to sort `s` using a comparator that, for each pair of
characters, looks up their index in `order` (e.g., via indexOf or a scan). That
gives O(n log n) comparisons, each costing up to O(26) to find positions, plus
characters not in `order` need special handling to sort to the end. It works but
the repeated lookups and comparator-driven sort are more machinery than needed.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the alphabet is tiny and fixed (26 lowercase letters), we don't need a
comparison sort at all. Count the frequency of every character in `s`. Then walk
`order` left to right and, for each character, append it `count` times to the
result, zeroing its count as we go. Finally append any remaining characters
(those not in `order`, whose counts are still non-zero). This is a counting sort
keyed by `order`, running in O(n) time.
*/

class CustomSortString {
    public String customSortString(String order, String s) {
        // Count occurrences of each lowercase letter in s.
        int[] count = new int[26];
        for (char c : s.toCharArray()) count[c - 'a']++;

        StringBuilder sb = new StringBuilder();
        // Emit characters following the custom order first.
        for (char c : order.toCharArray()) {
            while (count[c - 'a'] > 0) {   // append as many copies as appear in s
                sb.append(c);
                count[c - 'a']--;
            }
        }
        // Append leftover characters not present in `order` (order among them is free).
        for (char c = 'a'; c <= 'z'; c++) {
            while (count[c - 'a'] > 0) {
                sb.append(c);
                count[c - 'a']--;
            }
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        CustomSortString sol = new CustomSortString();
        System.out.println(sol.customSortString("cba", "abcd"));   // cbad
        System.out.println(sol.customSortString("bcafg", "abcd")); // bcad
    }
}

/* COMPLEXITY: Time O(n + k) where n=s.length, k=order.length (<=26), Space O(1) ignoring output (fixed 26 counts).
   TIPS/GOTCHAS: Use counting sort, not a comparator. Don't forget characters in s that are NOT in `order`. */
