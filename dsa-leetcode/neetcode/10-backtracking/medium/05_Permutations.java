/*
Problem 05: Permutations  [Backtracking | Medium]
LeetCode: 46 - https://leetcode.com/problems/permutations/

--- PROBLEM STATEMENT ---
Given an array `nums` of DISTINCT integers, return all the possible permutations.
You may return the answer in any order.

Constraints:
- 1 <= nums.length <= 6
- -10 <= nums[i] <= 10
- All integers of nums are unique.

Example:
  Input:  nums = [1,2,3]
  Output: [[1,2,3],[1,3,2],[2,1,3],[2,3,1],[3,1,2],[3,2,1]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could insert each element into every possible position of the permutations
built so far, growing the result set one element at a time. Or generate all n^n
tuples and keep those using each index exactly once. Both reach all n!
permutations but with clumsy bookkeeping; the n^n filtering approach in
particular wastes most of its work on invalid tuples. Time is at least O(n * n!).

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack by building the permutation position by position, tracking which
elements are already used with a boolean array (or a visited set). At each step
loop over all elements; skip any already used, otherwise choose it, recurse, then
un-choose. When the current list reaches length n we record a permutation. This
explores exactly the n! valid arrangements. An in-place swap variant avoids the
used[] array but the used[] version is the clearest to reason about.
*/

import java.util.ArrayList;
import java.util.List;

class Permutations {
    public List<List<Integer>> permute(int[] nums) {
        List<List<Integer>> result = new ArrayList<>();
        backtrack(nums, new boolean[nums.length], new ArrayList<>(), result);
        return result;
    }

    private void backtrack(int[] nums, boolean[] used,
                           List<Integer> current, List<List<Integer>> result) {
        if (current.size() == nums.length) {        // full-length permutation built
            result.add(new ArrayList<>(current));
            return;
        }
        for (int i = 0; i < nums.length; i++) {
            if (used[i]) continue;                   // skip elements already placed
            used[i] = true;                          // choose nums[i]
            current.add(nums[i]);
            backtrack(nums, used, current, result);
            current.remove(current.size() - 1);      // un-choose
            used[i] = false;
        }
    }

    public static void main(String[] args) {
        Permutations s = new Permutations();
        System.out.println(s.permute(new int[]{1, 2, 3})); // 6 permutations
        System.out.println(s.permute(new int[]{0, 1}));    // [[0,1],[1,0]]
    }
}

/* COMPLEXITY: Time O(n * n!), Space O(n) recursion + used[] plus output.
   TIPS/GOTCHAS: The used[] array (or swapping) is essential to avoid reusing an
   element. Distinct inputs mean no dedup; for duplicates see Permutations II. */
