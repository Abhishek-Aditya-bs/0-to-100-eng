/*
Problem 19: Maximize Y-Sum by Picking a Triplet of Distinct X-Values  [Greedy | Medium]
LeetCode: 3572 - https://leetcode.com/problems/maximize-ysum-by-picking-a-triplet-of-distinct-xvalues/

--- PROBLEM STATEMENT ---
You are given two integer arrays x and y, each of length n. Choose three distinct indices i, j, k such
that the chosen x-values are pairwise distinct (x[i] != x[j], x[j] != x[k], x[k] != x[i]). Maximize
y[i] + y[j] + y[k]. Return the maximum achievable sum, or -1 if no such triplet exists.
Constraints: 3 <= n <= 10^5, 1 <= x[i], y[i] <= 10^6 (typical contest bounds).
Example: Input x = [1,2,1,3,2], y = [5,3,4,6,2]  Output: 14  (pick x-values 1,2,3 with y = 5,3,6).
Counterexample: x = [1,2,1,2], y = [4,5,6,7] -> -1 (only two distinct x-values).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every triple of indices (i,j,k), check that their x-values are pairwise distinct, and track the
maximum y-sum among valid triples. With three nested loops this is O(n^3) time and O(1) space, which is
hopeless for n up to 10^5. The redundancy is obvious: within one x-group only the largest y can ever help.

--- OPTIMAL (how I'd explain it in an interview) ---
For each distinct x-value, only its maximum y is ever useful (a smaller y in the same group can always be
swapped up without breaking distinctness). So collapse the data: for every distinct x keep the max y via a
hash map. Then the problem becomes "pick the three largest values among these per-group maxima". Track the
top three maxima in a single pass over the map (or sort it). If fewer than three distinct x-values exist,
return -1. Time O(n), space O(d) where d is the number of distinct x-values.
*/

import java.util.HashMap;
import java.util.Map;

class MaximizeYSumByPickingATripletOfDistinctXValues {
    public int maxSumDistinctTriplet(int[] x, int[] y) {
        // for each distinct x-value, keep only the maximum y (the only candidate that matters)
        Map<Integer, Integer> bestY = new HashMap<>();
        for (int i = 0; i < x.length; i++) {
            bestY.merge(x[i], y[i], Math::max);
        }
        if (bestY.size() < 3) return -1; // need at least three distinct x-values

        // find the top three per-group maxima in one pass
        long first = Long.MIN_VALUE, second = Long.MIN_VALUE, third = Long.MIN_VALUE;
        for (int v : bestY.values()) {
            if (v > first) { third = second; second = first; first = v; }
            else if (v > second) { third = second; second = v; }
            else if (v > third) { third = v; }
        }
        return (int) (first + second + third);
    }

    public static void main(String[] args) {
        MaximizeYSumByPickingATripletOfDistinctXValues s = new MaximizeYSumByPickingATripletOfDistinctXValues();
        System.out.println(s.maxSumDistinctTriplet(new int[]{1, 2, 1, 3, 2}, new int[]{5, 3, 4, 6, 2})); // 14
        System.out.println(s.maxSumDistinctTriplet(new int[]{1, 2, 1, 2}, new int[]{4, 5, 6, 7}));        // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(d) distinct x-values.
   TIPS/GOTCHAS: Per x-group, only the max y is a candidate -> collapse first, then take top 3.
   Check distinct-count >= 3 before summing, and watch top-3 update order so values shift down correctly. */
