/*
Problem 01: Remove Interval  [Intervals | Medium]
LeetCode: 1272 - https://leetcode.com/problems/remove-interval/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a sorted list of disjoint intervals `intervals` where
intervals[i] = [a_i, b_i] represents the interval [a_i, b_i), and an interval
`toBeRemoved` = [left, right) to be removed. Return the set of real numbers
that remain, expressed as the sorted list of (still disjoint) intervals after
removing every point in `toBeRemoved`.

Constraints:
- 1 <= intervals.length <= 10^4
- -10^9 <= a_i < b_i <= 10^9
- intervals are sorted and pairwise disjoint.
- All intervals are half-open [a, b).

Example:
  Input:  intervals = [[0,2],[3,4],[5,7]], toBeRemoved = [1,6]
  Output: [[0,1],[6,7]]
  ([0,2)->[0,1) keeps left part, [3,4) fully removed, [5,7)->[6,7) keeps right.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to think in terms of individual points: imagine marking every
covered real point and then re-collapsing the surviving ranges. That is not
feasible with continuous/large coordinates, so a discretized version would map
each interval against the removal range and rebuild. Even so it would just be
the same per-interval case analysis. Time would still be O(n) for one pass but
without a clean structure. The "brute" framing offers no real savings here.

--- OPTIMAL (how I'd explain it in an interview) ---
Since intervals are already sorted and disjoint, do a single linear scan. For
each interval [a,b): if it lies entirely outside [left,right) (b <= left or
a >= right), keep it unchanged. Otherwise it overlaps the removal: keep the
left remnant [a,left) if a < left, and keep the right remnant [right,b) if
b > right. This handles full removal (both remnants empty) automatically.
One O(n) pass, output stays sorted.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class RemoveInterval {

    public List<List<Integer>> removeInterval(int[][] intervals, int[] toBeRemoved) {
        int left = toBeRemoved[0], right = toBeRemoved[1];
        List<List<Integer>> result = new ArrayList<>();

        for (int[] in : intervals) {
            int a = in[0], b = in[1];
            // Case 1: interval is fully outside the removal range -> keep as is.
            if (b <= left || a >= right) {
                result.add(Arrays.asList(a, b));
            } else {
                // Overlap exists. Keep left remnant [a, left) if non-empty.
                if (a < left) result.add(Arrays.asList(a, left));
                // Keep right remnant [right, b) if non-empty.
                if (b > right) result.add(Arrays.asList(right, b));
                // If neither remnant is added, the interval is fully removed.
            }
        }
        return result;
    }

    public static void main(String[] args) {
        RemoveInterval s = new RemoveInterval();
        System.out.println(s.removeInterval(
                new int[][]{{0, 2}, {3, 4}, {5, 7}}, new int[]{1, 6})); // [[0,1],[6,7]]
        System.out.println(s.removeInterval(
                new int[][]{{0, 5}}, new int[]{2, 3})); // [[0,2],[3,5]]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for output (O(1) extra).
   TIPS/GOTCHAS: Intervals are half-open [a,b); use strict comparisons. The same
   source interval can produce TWO output remnants when removal sits inside it. */
