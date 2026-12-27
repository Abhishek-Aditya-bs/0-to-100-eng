/*
Problem 38: Unique Length 3 Palindromic Subsequences  [Arrays & Hashing | Medium]
LeetCode: 1930 - https://leetcode.com/problems/unique-length-3-palindromic-subsequences/

--- PROBLEM STATEMENT ---
Given a string s, return the number of UNIQUE palindromes of length three that are a
subsequence of s. Even if a palindrome can be formed multiple ways, it is counted once.
A palindrome reads the same forwards and backwards; a subsequence keeps relative order
but may drop characters.

Constraints:
- 3 <= s.length <= 10^5
- s consists only of lowercase English letters.

Example:
Input:  s = "aabca"
Output: 3
(The unique length-3 palindromic subsequences are "aba", "aaa", and "aca".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates every triple of indices (i < j < k), checks whether s[i] ==
s[k] (which makes s[i]s[j]s[k] a palindrome), and stores the resulting 3-char string in a
set to deduplicate. Counting the set size gives the answer. This is O(n^3) time plus set
overhead, which is hopeless for n up to 10^5. Correct in principle but completely infeasible
for the constraints.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a length-3 palindrome has the shape x?x — the outer characters are equal and
the middle can be anything. For each of the 26 letters as the outer character x, find its
FIRST and LAST occurrence in s. Any distinct character strictly between those two positions
can serve as the middle, producing a unique palindrome x?x. So I count the number of distinct
characters in that inner window. Summing over all 26 letters gives the answer in O(26 * n)
time and O(1) extra space.
*/

class UniqueLength3PalindromicSubsequences {
    public int countPalindromicSubsequence(String s) {
        int total = 0;

        // try each lowercase letter as the outer (first == last) character
        for (char c = 'a'; c <= 'z'; c++) {
            int first = s.indexOf(c);      // leftmost occurrence
            int last = s.lastIndexOf(c);   // rightmost occurrence
            if (last - first < 2) continue; // need at least one slot strictly between them

            // count DISTINCT middle characters in the open interval (first, last)
            boolean[] seen = new boolean[26];
            for (int i = first + 1; i < last; i++) {
                seen[s.charAt(i) - 'a'] = true;
            }
            for (boolean b : seen) if (b) total++; // each distinct middle => one unique palindrome
        }
        return total;
    }

    public static void main(String[] args) {
        UniqueLength3PalindromicSubsequences sol = new UniqueLength3PalindromicSubsequences();
        System.out.println(sol.countPalindromicSubsequence("aabca"));   // expected 3
        System.out.println(sol.countPalindromicSubsequence("adc"));     // expected 0
        System.out.println(sol.countPalindromicSubsequence("bbcbaba")); // expected 4
    }
}

/* COMPLEXITY: Time O(26 * n), Space O(26) = O(1).
   TIPS/GOTCHAS: Only first/last occurrence of the outer letter matter; the middle just
   needs to be DISTINCT, so dedupe with a boolean[26]. Skip letters appearing < 2 times. */
