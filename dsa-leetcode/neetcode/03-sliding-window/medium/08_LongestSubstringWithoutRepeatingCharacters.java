/*
Problem 08: Longest Substring Without Repeating Characters  [Sliding Window | Medium]
LeetCode: 3 - https://leetcode.com/problems/longest-substring-without-repeating-characters/

--- PROBLEM STATEMENT ---
Given a string s, find the length of the longest substring without repeating characters.

Constraints:
  0 <= s.length <= 5 * 10^4
  s consists of English letters, digits, symbols and spaces.

Worked example:
  Input: s = "abcabcbb"
  Output: 3
  Explanation: The answer is "abc", with length 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every substring with two nested loops over start and end indices. For each substring,
check whether all its characters are unique (e.g., add them to a set and stop early on a
duplicate). Track the longest substring that passes. Uniqueness checking makes this O(n^2) at
best (incremental) and O(n^3) if recomputed from scratch—too slow and very repetitive.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sliding window with a map from character to its most recent index. Move the right end over
the string; if the current char was seen and its last index is inside the current window, jump the
left boundary to just past that previous occurrence (so the window stays duplicate-free). Update
the char's latest index each step and record the maximum window length (right - left + 1). Every
character is visited once: O(n) time, O(min(n, alphabet)) space.
*/

import java.util.HashMap;
import java.util.Map;

class LongestSubstringWithoutRepeatingCharacters {

    public int lengthOfLongestSubstring(String s) {
        Map<Character, Integer> lastIndex = new HashMap<>(); // char -> last index it appeared at
        int left = 0;
        int best = 0;

        for (int right = 0; right < s.length(); right++) {
            char c = s.charAt(right);

            // If c is already in the window, shift left to just past its previous position.
            if (lastIndex.containsKey(c) && lastIndex.get(c) >= left) {
                left = lastIndex.get(c) + 1;
            }

            lastIndex.put(c, right);                  // record/refresh latest position of c
            best = Math.max(best, right - left + 1);  // window [left, right] has no repeats
        }

        return best;
    }

    public static void main(String[] args) {
        LongestSubstringWithoutRepeatingCharacters sol =
                new LongestSubstringWithoutRepeatingCharacters();
        System.out.println(sol.lengthOfLongestSubstring("abcabcbb")); // 3
        System.out.println(sol.lengthOfLongestSubstring("bbbbb"));    // 1
        System.out.println(sol.lengthOfLongestSubstring("pwwkew"));   // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(min(n, charset)).
   TIPS/GOTCHAS: Only jump left FORWARD (guard lastIndex >= left) so a stale earlier index doesn't shrink the window backward. */
