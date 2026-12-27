/*
Problem 05: Longest Substring with At Most K Distinct Characters  [Sliding Window | Medium]
LeetCode: 340 - https://leetcode.com/problems/longest-substring-with-at-most-k-distinct-characters/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s and an integer k, return the length of the longest substring of s that contains
at most k distinct characters.

Constraints:
  1 <= s.length <= 5 * 10^4
  0 <= k <= 50
  s consists of English letters.

Worked example:
  Input: s = "eceba", k = 2
  Output: 3
  Explanation: "ece" contains 2 distinct characters and has length 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every substring with two nested loops. For each, count its distinct characters using a set
or frequency map; if the count is at most k, update the best length. Counting distinctness while
extending the end keeps it at O(n^2) overall (or O(n^3) if recounted from scratch). This is too
slow when n is large, and it does a lot of redundant recomputation across overlapping substrings.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a variable-size sliding window with a frequency map (char -> count). Extend the right
end and add the new char. Whenever the number of distinct characters (map size) exceeds k,
shrink from the left—decrement the leftmost char's count and erase it from the map when it hits
zero—until at most k distinct remain. After each adjustment the window is valid, so update the
max length. Handle k == 0 as a trivial 0. Each char is added and removed at most once: O(n) time,
O(k) space.
*/

import java.util.HashMap;
import java.util.Map;

class LongestSubstringWithAtMostKDistinctCharacters {

    public int lengthOfLongestSubstringKDistinct(String s, int k) {
        if (k == 0) return 0; // no characters allowed -> empty substring only

        Map<Character, Integer> count = new HashMap<>(); // char -> frequency in window
        int left = 0;
        int best = 0;

        for (int right = 0; right < s.length(); right++) {
            char c = s.charAt(right);
            count.merge(c, 1, Integer::sum); // include incoming char

            // Shrink while the window has more than k distinct characters.
            while (count.size() > k) {
                char leftChar = s.charAt(left);
                int newCount = count.get(leftChar) - 1;
                if (newCount == 0) {
                    count.remove(leftChar); // char left the window entirely
                } else {
                    count.put(leftChar, newCount);
                }
                left++;
            }

            best = Math.max(best, right - left + 1); // valid window length
        }

        return best;
    }

    public static void main(String[] args) {
        LongestSubstringWithAtMostKDistinctCharacters sol =
                new LongestSubstringWithAtMostKDistinctCharacters();
        System.out.println(sol.lengthOfLongestSubstringKDistinct("eceba", 2)); // 3
        System.out.println(sol.lengthOfLongestSubstringKDistinct("aa", 1));    // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(k).
   TIPS/GOTCHAS: Guard k == 0. Erase a key at count 0 so map.size() equals the distinct-char count. */
