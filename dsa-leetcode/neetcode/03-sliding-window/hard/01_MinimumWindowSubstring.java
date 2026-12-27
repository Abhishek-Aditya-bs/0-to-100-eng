/*
Problem 01: Minimum Window Substring  [Sliding Window | Hard]
LeetCode: 76 - https://leetcode.com/problems/minimum-window-substring/

--- PROBLEM STATEMENT ---
Given two strings s and t, return the minimum window substring of s such that every
character in t (including duplicates) is included in the window. If there is no such
substring, return the empty string "".
Constraints:
  - 1 <= s.length, t.length <= 10^5
  - s and t consist of uppercase and lowercase English letters.
  - The answer is guaranteed to be unique.
Example:
  Input:  s = "ADOBECODEBANC", t = "ABC"
  Output: "BANC"   (smallest window containing A, B, and C)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every possible substring of s by choosing a start index and an end index, then
check whether that substring contains all characters of t (with multiplicity) using a
frequency-count comparison. Track the shortest valid substring seen. There are O(n^2)
substrings and each containment check costs up to O(n + m), giving roughly O(n^2 * (n+m))
time, which is far too slow for n up to 10^5. Space is O(m) for the count map.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a variable-size sliding window with two pointers. Keep a need-count map for t and a
"have" counter of how many distinct required characters are currently satisfied in the
window. Expand the right pointer to include characters; whenever the window satisfies all
of t (have == required), try to shrink from the left to minimize length, recording the
best window. Each character enters and leaves the window at most once, so the whole scan
is O(n + m) time. Space is O(charset) for the count maps.
*/

import java.util.HashMap;

class MinimumWindowSubstring {

    public String minWindow(String s, String t) {
        if (s.length() < t.length() || t.isEmpty()) return "";

        // need[c] = how many of char c we still need to cover t
        HashMap<Character, Integer> need = new HashMap<>();
        for (char c : t.toCharArray()) need.merge(c, 1, Integer::sum);

        int required = need.size();   // distinct chars we must satisfy
        int have = 0;                 // distinct chars currently satisfied
        HashMap<Character, Integer> window = new HashMap<>();

        int bestLen = Integer.MAX_VALUE, bestStart = 0;
        int left = 0;

        for (int right = 0; right < s.length(); right++) {
            char c = s.charAt(right);
            window.merge(c, 1, Integer::sum);                 // add right char to window
            // if this char's count now matches the need exactly, one more requirement met
            if (need.containsKey(c) && window.get(c).intValue() == need.get(c).intValue()) {
                have++;
            }

            // shrink while the window covers all of t
            while (have == required) {
                int curLen = right - left + 1;
                if (curLen < bestLen) {                        // record smaller window
                    bestLen = curLen;
                    bestStart = left;
                }
                char lc = s.charAt(left);
                window.merge(lc, -1, Integer::sum);            // remove left char
                // if removing dropped a required char below its need, lose a satisfied req
                if (need.containsKey(lc) && window.get(lc) < need.get(lc)) {
                    have--;
                }
                left++;                                        // move left pointer forward
            }
        }

        return bestLen == Integer.MAX_VALUE ? "" : s.substring(bestStart, bestStart + bestLen);
    }

    public static void main(String[] args) {
        MinimumWindowSubstring sol = new MinimumWindowSubstring();
        System.out.println(sol.minWindow("ADOBECODEBANC", "ABC")); // BANC
        System.out.println(sol.minWindow("a", "aa"));              // "" (not enough a's)
    }
}

/* COMPLEXITY: Time O(n + m), Space O(charset) for the two count maps.
   TIPS/GOTCHAS: Compare counts with .intValue() to avoid Integer autoboxing == pitfalls;
   only adjust `have` when a required char crosses its exact threshold. */
