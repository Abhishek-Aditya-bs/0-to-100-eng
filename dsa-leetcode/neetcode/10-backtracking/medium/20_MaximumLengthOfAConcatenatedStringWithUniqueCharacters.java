/*
Problem 20: Maximum Length of a Concatenated String With Unique Characters  [Backtracking | Medium]
LeetCode: 1239 - https://leetcode.com/problems/maximum-length-of-a-concatenated-string-with-unique-characters/

--- PROBLEM STATEMENT ---
You are given an array of strings arr. A string s is formed by the concatenation
of a SUBSEQUENCE of arr that has UNIQUE characters (no repeated letters across
the whole concatenation). Return the maximum possible length of s. The order of
selection does not matter (we just need a valid subset whose combined characters
are all distinct).

Constraints:
- 1 <= arr.length <= 16
- 1 <= arr[i].length <= 26
- arr[i] contains only lowercase English letters.

Example:
  Input:  arr = ["un","iq","ue"]
  Output: 4
  Explanation: Valid concatenations include "uniq" (un+iq) and "ique" (iq+ue),
  each of length 4. "unique" repeats letters so it's invalid.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute-force approach is to enumerate all 2^n subsets of arr, concatenate the
strings in each subset, check whether the concatenation has all unique characters
(e.g. via a frequency count), and track the maximum length among the valid ones.
With n up to 16 there are 2^16 subsets, and validating each by scanning its
characters costs up to O(26 * n), so the total is roughly O(2^n * n) but with
repeated re-scanning of overlapping work.

--- OPTIMAL (how I'd explain it in an interview) ---
Represent each candidate string as a 26-bit bitmask of the letters it contains;
discard any string that already has internal duplicates (popcount != length).
Then backtrack/DFS over the items, maintaining a running mask of letters used so
far. A string can be added only if its mask AND the running mask is zero (no
shared letters); on adding, OR it into the running mask and recurse, tracking the
max total length. Bitmasks make the "are all characters unique?" check O(1) per
step, turning the validity test into a single bitwise AND.
*/

import java.util.ArrayList;
import java.util.List;

class MaximumLengthOfAConcatenatedStringWithUniqueCharacters {

    public int maxLength(List<String> arr) {
        // Pre-filter: keep only strings whose own characters are all unique, as bitmasks
        List<Integer> masks = new ArrayList<>();
        for (String s : arr) {
            int mask = 0;
            boolean ok = true;
            for (char c : s.toCharArray()) {
                int bit = 1 << (c - 'a');
                if ((mask & bit) != 0) { ok = false; break; } // internal duplicate -> skip
                mask |= bit;
            }
            if (ok) masks.add(mask);
        }
        return dfs(masks, 0, 0);
    }

    // used = bitmask of letters chosen so far; returns max additional length achievable
    private int dfs(List<Integer> masks, int idx, int used) {
        int best = Integer.bitCount(used); // current concatenation length = number of set bits
        for (int i = idx; i < masks.size(); i++) {
            int m = masks.get(i);
            if ((used & m) == 0) { // no overlapping letters -> can add this string
                best = Math.max(best, dfs(masks, i + 1, used | m)); // choose & explore
            }
            // implicit "skip i" handled by the loop advancing
        }
        return best;
    }

    public static void main(String[] args) {
        MaximumLengthOfAConcatenatedStringWithUniqueCharacters sol =
            new MaximumLengthOfAConcatenatedStringWithUniqueCharacters();
        System.out.println("[un,iq,ue]    -> " + sol.maxLength(List.of("un", "iq", "ue")));      // 4
        System.out.println("[cha,r,act,ers]-> " + sol.maxLength(List.of("cha", "r", "act", "ers"))); // 6
        System.out.println("[aa,bb]       -> " + sol.maxLength(List.of("aa", "bb")));            // 0 (aa,bb have internal dupes)
    }
}

/* COMPLEXITY: Time O(2^n) over subsets (bitmask checks are O(1)), Space O(n) recursion depth.
   TIPS/GOTCHAS: Pre-filter strings with internal duplicate letters; use 26-bit masks so the uniqueness test is a single AND. */
