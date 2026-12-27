/*
Problem 02: Russian Doll Envelopes  [1-D Dynamic Programming | Hard]
LeetCode: 354 - https://leetcode.com/problems/russian-doll-envelopes/

--- PROBLEM STATEMENT ---
You are given a 2D array envelopes where envelopes[i] = [w_i, h_i] is the width and height of
an envelope. One envelope can fit into another if and only if both its width AND height are
strictly greater. Return the maximum number of envelopes you can Russian-doll (nest) inside
one another. Rotation is not allowed.

Constraints:
  - 1 <= envelopes.length <= 10^5
  - envelopes[i].length == 2
  - 1 <= w_i, h_i <= 10^5

Example:
  Input: envelopes = [[5,4],[6,4],[6,7],[2,3]]
  Output: 3
  (Nesting: [2,3] -> [5,4] -> [6,7])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is a classic O(n^2) Longest Increasing Subsequence: sort by one dimension,
then for each envelope look back at all earlier envelopes and take the best chain it can extend
where both dimensions strictly increase. With n up to 10^5 this O(n^2) DP performs ~10^10
operations and times out. It is correct but too slow for the upper constraint.

--- OPTIMAL (how I'd explain it in an interview) ---
Reduce the 2D problem to a 1D LIS. Sort envelopes by width ascending; for ties in width, sort
height DESCENDING. The descending-height tie-break prevents two envelopes of equal width from
ever both being picked (since heights would then be non-increasing, breaking the strict LIS).
Now run the standard O(n log n) LIS on the heights using a patience-sorting "tails" array with
binary search. The length of that strictly increasing subsequence of heights is the answer.
*/

import java.util.Arrays;

class RussianDollEnvelopes {
    public int maxEnvelopes(int[][] envelopes) {
        // Sort by width ascending; on width tie, height DESCENDING so equal widths can't chain.
        Arrays.sort(envelopes, (a, b) ->
                a[0] != b[0] ? a[0] - b[0] : b[1] - a[1]);

        // tails[i] = smallest possible tail height of an increasing subsequence of length i+1.
        int[] tails = new int[envelopes.length];
        int len = 0;

        for (int[] env : envelopes) {
            int h = env[1];
            // Binary search for leftmost tail >= h (strict increase => lower_bound).
            int lo = 0, hi = len;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (tails[mid] < h) lo = mid + 1;
                else hi = mid;
            }
            tails[lo] = h;          // extend or replace to keep tails minimal
            if (lo == len) len++;   // we appended a new longest length
        }
        return len;
    }

    public static void main(String[] args) {
        RussianDollEnvelopes s = new RussianDollEnvelopes();
        System.out.println(s.maxEnvelopes(new int[][]{{5,4},{6,4},{6,7},{2,3}})); // 3
        System.out.println(s.maxEnvelopes(new int[][]{{1,1},{1,1},{1,1}}));       // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: The descending height tie-break is THE trick - without it, equal-width
   envelopes wrongly count as nestable. We do lower_bound (tails[mid] < h) because nesting
   requires STRICT increase. */
