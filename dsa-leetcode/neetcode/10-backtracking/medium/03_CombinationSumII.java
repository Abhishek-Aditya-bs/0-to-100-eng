/*
Problem 03: Combination Sum II  [Backtracking | Medium]
LeetCode: 40 - https://leetcode.com/problems/combination-sum-ii/

--- PROBLEM STATEMENT ---
Given a collection of candidate numbers `candidates` (which MAY contain
duplicates) and a target number `target`, find all UNIQUE combinations where the
candidate numbers sum to `target`. Each number in `candidates` may be used ONLY
ONCE in the combination. The solution set must not contain duplicate combinations.

Constraints:
- 1 <= candidates.length <= 100
- 1 <= candidates[i] <= 50
- 1 <= target <= 30

Example:
  Input:  candidates = [10,1,2,7,6,1,5], target = 8
  Output: [[1,1,6],[1,2,5],[1,7],[2,6]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate all subsets (2^n of them) and keep those summing to target, then
deduplicate by normalizing each kept subset (sort it) and inserting into a hash
set. This works but wastes effort exploring many subsets that overshoot the
target, and the set-based dedup adds hashing overhead. Time is O(2^n) subsets
times O(n) for summing/normalizing, with extra space for the dedup set.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort `candidates` first so equal values are adjacent. Backtrack with a `start`
index and use each element at most once by recursing with i+1. The crucial dedup
rule: within the SAME recursion level (loop), skip a candidate if it equals the
previous one (i > start && candidates[i] == candidates[i-1]) because choosing it
would regenerate a combination already produced by its earlier twin. Sorting also
enables early break when candidates[i] exceeds the remaining target.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class CombinationSumII {
    public List<List<Integer>> combinationSum2(int[] candidates, int target) {
        Arrays.sort(candidates);                    // group duplicates + enable pruning
        List<List<Integer>> result = new ArrayList<>();
        backtrack(0, target, candidates, new ArrayList<>(), result);
        return result;
    }

    private void backtrack(int start, int remaining, int[] candidates,
                           List<Integer> current, List<List<Integer>> result) {
        if (remaining == 0) {
            result.add(new ArrayList<>(current));
            return;
        }
        for (int i = start; i < candidates.length; i++) {
            // Skip duplicates at the same tree level to avoid duplicate combinations
            if (i > start && candidates[i] == candidates[i - 1]) continue;
            // Since sorted, once this exceeds remaining, all later ones do too -> stop
            if (candidates[i] > remaining) break;

            current.add(candidates[i]);             // choose
            // i+1: each element used at most once
            backtrack(i + 1, remaining - candidates[i], candidates, current, result);
            current.remove(current.size() - 1);     // un-choose
        }
    }

    public static void main(String[] args) {
        CombinationSumII s = new CombinationSumII();
        System.out.println(s.combinationSum2(new int[]{10, 1, 2, 7, 6, 1, 5}, 8));
        // [[1,1,6],[1,2,5],[1,7],[2,6]]
        System.out.println(s.combinationSum2(new int[]{2, 5, 2, 1, 2}, 5));
        // [[1,2,2],[5]]
    }
}

/* COMPLEXITY: Time O(2^n) worst case, Space O(n) recursion depth plus output.
   TIPS/GOTCHAS: MUST sort first. The dedup check uses `i > start` (same level),
   NOT i > 0 — that distinction is what allows duplicates within a chosen path
   while preventing duplicate combinations across siblings. */
