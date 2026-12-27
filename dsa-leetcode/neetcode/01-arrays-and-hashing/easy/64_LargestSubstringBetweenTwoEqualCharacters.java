/*
Problem 64: Largest Substring Between Two Equal Characters  [Arrays & Hashing | Easy]
LeetCode: 1624 - https://leetcode.com/problems/largest-substring-between-two-equal-characters/

--- PROBLEM STATEMENT ---
Given a string s, return the length of the longest substring between two equal
characters, EXCLUDING the two characters. If there is no such substring, return -1.
A substring is a contiguous sequence of characters within a string.

Constraints:
  - 1 <= s.length <= 300
  - s contains only lowercase English letters.

Example:
  Input:  s = "cabbac"
  Output: 4
  Explanation: The optimal substring is "abba" (between the first and last 'c'),
               whose length is 4. ("aa" -> 0, "abca" -> 2, "cbzxy" -> -1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every pair of indices (i, j) with i < j where s[i] == s[j]. For each such
matching pair, the substring strictly between them has length j - i - 1. Track the
maximum over all matching pairs, and return -1 if no two characters are ever equal.
Enumerating all pairs is O(n^2) time and O(1) extra space, which is fine for n=300
but does redundant work because we only ever care about the farthest-apart match.

--- OPTIMAL (how I'd explain it in an interview) ---
For any character, the largest gap comes from its FIRST and LAST occurrence, so we
don't need every pair. Make a single pass recording the first index at which each of
the 26 letters appears. Whenever we revisit a letter we've seen, the candidate length
is currentIndex - firstIndex[letter] - 1; we keep the max. This is one linear scan
with a fixed-size table, giving O(n) time and O(1) space.
*/

import java.util.Arrays;

class LargestSubstringBetweenTwoEqualCharacters {

    public int maxLengthBetweenEqualCharacters(String s) {
        // first[c] = the earliest index at which letter c appeared, or -1 if unseen.
        int[] first = new int[26];
        Arrays.fill(first, -1); // -1 marks "not yet encountered".

        int best = -1; // Default answer when no character repeats.

        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i) - 'a'; // Map letter to 0..25.
            if (first[c] == -1) {
                // First time we see this letter: remember its position only.
                first[c] = i;
            } else {
                // Repeat: the chars strictly between span (i - first[c] - 1) length.
                best = Math.max(best, i - first[c] - 1);
            }
        }
        return best;
    }

    public static void main(String[] args) {
        LargestSubstringBetweenTwoEqualCharacters sol = new LargestSubstringBetweenTwoEqualCharacters();
        System.out.println(sol.maxLengthBetweenEqualCharacters("cabbac")); // 4
        System.out.println(sol.maxLengthBetweenEqualCharacters("aa"));     // 0
        System.out.println(sol.maxLengthBetweenEqualCharacters("cbzxy"));  // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed 26-entry table).  TIPS/GOTCHAS: Store only the FIRST
   occurrence (last is implied by the current index); exclude both endpoints, hence the "-1". */
