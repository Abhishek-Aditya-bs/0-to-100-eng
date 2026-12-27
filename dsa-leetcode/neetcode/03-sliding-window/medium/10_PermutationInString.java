/*
Problem 10: Permutation In String  [Sliding Window | Medium]
LeetCode: 567 - https://leetcode.com/problems/permutation-in-string/

--- PROBLEM STATEMENT ---
Given two strings s1 and s2, return true if s2 contains a permutation of s1, or false otherwise.
In other words, return true if one of s1's permutations is a substring of s2.

Constraints:
  1 <= s1.length, s2.length <= 10^4
  s1 and s2 consist of lowercase English letters.

Worked example:
  Input: s1 = "ab", s2 = "eidbaooo"
  Output: true
  Explanation: s2 contains the substring "ba", which is a permutation of "ab".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every substring of s2 having length s1.length, check whether it is a permutation of s1 by
comparing character-frequency counts (e.g., sort both, or compare 26-length frequency arrays).
There are O(n) such substrings and each comparison is O(L) or O(L log L), giving roughly
O(n * L) time. This redundantly recomputes frequencies for heavily overlapping windows.

--- OPTIMAL (how I'd explain it in an interview) ---
A substring is a permutation of s1 iff it has the exact same character frequencies and the same
length. Build a 26-length target count for s1, and slide a fixed-size window of length s1.length
over s2 maintaining its own 26-length count. Add the incoming char and remove the outgoing char
as the window slides; whenever the window's counts match the target counts, return true. To make
the comparison O(1) per step, track a "matches" counter of how many of the 26 letters currently
have equal counts, updating it incrementally. O(n) time, O(1) space.
*/

import java.util.Arrays;

class PermutationInString {

    public boolean checkInclusion(String s1, String s2) {
        int n1 = s1.length(), n2 = s2.length();
        if (n1 > n2) return false; // window can't fit -> no permutation possible

        int[] need = new int[26];   // target frequencies from s1
        int[] window = new int[26]; // frequencies of the current window in s2

        // Build the target counts and the first window of size n1 simultaneously.
        for (int i = 0; i < n1; i++) {
            need[s1.charAt(i) - 'a']++;
            window[s2.charAt(i) - 'a']++;
        }
        if (Arrays.equals(need, window)) return true; // first window already matches

        // Slide the fixed-size window across the rest of s2.
        for (int right = n1; right < n2; right++) {
            window[s2.charAt(right) - 'a']++;        // add incoming char on the right
            window[s2.charAt(right - n1) - 'a']--;   // remove char leaving on the left
            if (Arrays.equals(need, window)) return true; // permutation found
        }

        return false;
    }

    public static void main(String[] args) {
        PermutationInString sol = new PermutationInString();
        System.out.println(sol.checkInclusion("ab", "eidbaooo"));  // true
        System.out.println(sol.checkInclusion("ab", "eidboaoo"));  // false
    }
}

/* COMPLEXITY: Time O(n2 * 26) ~ O(n2), Space O(1) (two 26-slot arrays).
   TIPS/GOTCHAS: Permutation == same multiset of chars == equal frequency arrays of equal length. Early-return when s1 longer than s2. */
