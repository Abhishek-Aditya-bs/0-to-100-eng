/*
Problem 04: Longest Substring with At Most Two Distinct Characters  [Sliding Window | Medium]
LeetCode: 159 - https://leetcode.com/problems/longest-substring-with-at-most-two-distinct-characters/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s, return the length of the longest substring that contains at most two distinct
characters.

Constraints:
  1 <= s.length <= 10^5
  s consists of English letters.

Worked example:
  Input: s = "ccaabbb"
  Output: 5
  Explanation: "aabbb" contains only two distinct characters ('a','b') and has length 5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every substring via two nested loops (start and end). For each substring, count how
many distinct characters it contains (e.g., with a set) and, if at most two, record its length.
Keep the maximum valid length. Checking distinctness is up to O(n) per substring over O(n^2)
substrings, so this is O(n^3) (or O(n^2) with incremental counting). Far too slow for large n.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a variable-size sliding window with a hash map (or small array) counting character
frequencies inside the window. Expand the right end and add each character. Whenever the window
holds more than two distinct characters, shrink from the left—decrementing counts and removing a
character when its count hits zero—until at most two distinct remain. Track the maximum valid
window length throughout. Each character enters and leaves the window once, giving O(n) time and
O(1) space (alphabet bounded).
*/

import java.util.HashMap;
import java.util.Map;

class LongestSubstringWithAtMostTwoDistinctCharacters {

    public int lengthOfLongestSubstringTwoDistinct(String s) {
        return lengthOfLongestSubstringKDistinct(s, 2); // special case of the K-distinct pattern
    }

    private int lengthOfLongestSubstringKDistinct(String s, int k) {
        Map<Character, Integer> count = new HashMap<>(); // char -> frequency in current window
        int left = 0;
        int best = 0;

        for (int right = 0; right < s.length(); right++) {
            char c = s.charAt(right);
            count.merge(c, 1, Integer::sum); // add incoming char to the window

            // Too many distinct chars: shrink from the left until we're back to <= k.
            while (count.size() > k) {
                char leftChar = s.charAt(left);
                int newCount = count.get(leftChar) - 1;
                if (newCount == 0) {
                    count.remove(leftChar); // char fully left the window -> one fewer distinct
                } else {
                    count.put(leftChar, newCount);
                }
                left++;
            }

            best = Math.max(best, right - left + 1); // window now valid
        }

        return best;
    }

    public static void main(String[] args) {
        LongestSubstringWithAtMostTwoDistinctCharacters sol =
                new LongestSubstringWithAtMostTwoDistinctCharacters();
        System.out.println(sol.lengthOfLongestSubstringTwoDistinct("ccaabbb")); // 5
        System.out.println(sol.lengthOfLongestSubstringTwoDistinct("eceba"));   // 3 ("ece")
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (at most 3 keys in the map).
   TIPS/GOTCHAS: Remove a key when its count hits 0 so map.size() == distinct count. This is the K=2 case of the general K-distinct template. */
