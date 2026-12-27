/*
Problem 25: Merge Triplets to Form Target Triplet  [Greedy | Medium]
LeetCode: 1899 - https://leetcode.com/problems/merge-triplets-to-form-target-triplet/

--- PROBLEM STATEMENT ---
You are given a 2D array triplets where triplets[i] = [ai, bi, ci], and a target triplet
[x, y, z]. You may repeatedly pick two triplets and merge them: choosing triplets i and j updates
triplet i to [max(ai,aj), max(bi,bj), max(ci,cj)]. Return true if it is possible to obtain the
target triplet [x, y, z] as one of the triplets (in any number of merge operations), else false.

Constraints: 1 <= triplets.length <= 10^5; 1 <= ai,bi,ci,x,y,z <= 1000.

Example:
  Input:  triplets = [[2,5,3],[1,8,4],[1,7,5]], target = [2,7,5]
  Output: true   (merge [2,5,3] with [1,7,5] -> [2,7,5])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would try all subsets of triplets to merge, computing the elementwise max of
each subset and checking whether any equals the target. With up to 10^5 triplets, the number of
subsets is 2^n - astronomically infeasible. Even pairwise/iterative search over merge sequences
balloons combinatorially, so we need a structural shortcut.

--- OPTIMAL (how I'd explain it in an interview) ---
Merging only ever takes elementwise maxima, so a triplet can contribute to the target only if it
never exceeds the target in any coordinate: a <= x AND b <= y AND c <= z. Any triplet exceeding
the target in some position would push that coordinate too high and can never be "undone." So
filter to valid (component-wise <=) triplets, then check whether collectively they can reach x in
position 0, y in position 1, and z in position 2 - i.e., among valid triplets, some has a == x,
some has b == y, and some has c == z. If all three flags are set, return true. One O(n) pass.
*/

class MergeTripletsToFormTargetTriplet {
    public boolean mergeTriplets(int[][] triplets, int[] target) {
        boolean hasX = false, hasY = false, hasZ = false; // can we hit each target coordinate?
        for (int[] t : triplets) {
            // Skip any triplet that overshoots the target in any coordinate - it's poison.
            if (t[0] > target[0] || t[1] > target[1] || t[2] > target[2]) continue;
            // This triplet is safe to merge; record which target coords it can match exactly.
            if (t[0] == target[0]) hasX = true;
            if (t[1] == target[1]) hasY = true;
            if (t[2] == target[2]) hasZ = true;
        }
        return hasX && hasY && hasZ;                 // all three reachable -> mergeable to target
    }

    public static void main(String[] args) {
        MergeTripletsToFormTargetTriplet s = new MergeTripletsToFormTargetTriplet();
        System.out.println(s.mergeTriplets(
                new int[][]{{2, 5, 3}, {1, 8, 4}, {1, 7, 5}}, new int[]{2, 7, 5})); // true
        System.out.println(s.mergeTriplets(
                new int[][]{{3, 4, 5}, {4, 5, 6}}, new int[]{3, 2, 5}));            // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: A triplet exceeding target in ANY coordinate is unusable (max is irreversible).
   Among usable triplets, just confirm each target coordinate is hit exactly by some triplet. */
