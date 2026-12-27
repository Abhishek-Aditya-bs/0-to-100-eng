/*
Problem 02: Combination Sum  [Backtracking | Medium]
LeetCode: 39 - https://leetcode.com/problems/combination-sum/

--- PROBLEM STATEMENT ---
Given an array of DISTINCT integers `candidates` and a target integer `target`,
return a list of all UNIQUE combinations of candidates where the chosen numbers
sum to `target`. The SAME number may be chosen an UNLIMITED number of times. Two
combinations are unique if the frequency of at least one chosen number differs.

Constraints:
- 1 <= candidates.length <= 30
- 2 <= candidates[i] <= 40
- All elements of candidates are distinct.
- 1 <= target <= 40

Example:
  Input:  candidates = [2,3,6,7], target = 7
  Output: [[2,2,3],[7]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try generating all multisets of candidates up to the target and filter
those summing to target, but enumerating combinations with repetition blindly
produces duplicates like [2,3] and [3,2]. To dedup you'd sort each result and put
it in a set. That extra normalization and the unbounded branching make it
wasteful; effectively exponential time with large constant overhead for set
hashing.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack while enforcing a non-decreasing pick order to avoid permutations of
the same combination. Track a `start` index: at each step we may either reuse the
current candidate (recurse with the SAME index, since reuse is allowed) or move
forward. Subtract the chosen value from the remaining target; if remaining hits 0
we found a valid combination, and if it goes negative we prune. Passing `start`
(not start+1) when reusing is the key trick that allows unlimited repeats while
still preventing duplicate combinations.
*/

import java.util.ArrayList;
import java.util.List;

class CombinationSum {
    public List<List<Integer>> combinationSum(int[] candidates, int target) {
        List<List<Integer>> result = new ArrayList<>();
        backtrack(0, target, candidates, new ArrayList<>(), result);
        return result;
    }

    private void backtrack(int start, int remaining, int[] candidates,
                           List<Integer> current, List<List<Integer>> result) {
        if (remaining == 0) {                       // exact target hit -> record combo
            result.add(new ArrayList<>(current));
            return;
        }
        if (remaining < 0) return;                  // overshot -> prune this branch

        // Iterate from `start` to keep combinations in non-decreasing index order
        for (int i = start; i < candidates.length; i++) {
            current.add(candidates[i]);             // choose candidates[i]
            // pass i (NOT i+1) so the same number can be reused
            backtrack(i, remaining - candidates[i], candidates, current, result);
            current.remove(current.size() - 1);     // un-choose
        }
    }

    public static void main(String[] args) {
        CombinationSum s = new CombinationSum();
        System.out.println(s.combinationSum(new int[]{2, 3, 6, 7}, 7)); // [[2,2,3],[7]]
        System.out.println(s.combinationSum(new int[]{2, 3, 5}, 8));    // [[2,2,2,2],[2,3,3],[3,5]]
    }
}

/* COMPLEXITY: Time O(N^(T/M)) where T=target, M=min candidate (tree depth ~ T/M,
   branching ~ N); Space O(T/M) recursion depth plus output.
   TIPS/GOTCHAS: Recurse with `i` not `i+1` to allow reuse; the `start` index is
   what prevents duplicate combinations. Prune on remaining < 0. */
