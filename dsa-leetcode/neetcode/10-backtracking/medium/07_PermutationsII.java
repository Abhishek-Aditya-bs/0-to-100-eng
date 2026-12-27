/*
Problem 07: Permutations II  [Backtracking | Medium]
LeetCode: 47 - https://leetcode.com/problems/permutations-ii/

--- PROBLEM STATEMENT ---
Given a collection of numbers `nums` that MIGHT contain duplicates, return all
possible UNIQUE permutations in any order.

Constraints:
- 1 <= nums.length <= 8
- -10 <= nums[i] <= 10

Example:
  Input:  nums = [1,1,2]
  Output: [[1,1,2],[1,2,1],[2,1,1]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate all n! permutations as if every element were distinct, then deduplicate
by converting each permutation to a canonical key (e.g., a string) and storing it
in a hash set. Correct, but for arrays with many duplicates the vast majority of
the n! generated permutations are repeats, so we waste enormous effort plus the
hashing/space overhead of the dedup set.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort `nums` so equal values are adjacent, then backtrack with a `used[]` array.
The dedup rule: when an element equals its predecessor (nums[i] == nums[i-1]) we
only use it if the predecessor is currently USED (!used[i-1] means the twin was
not yet placed at this level, so picking this one would create a duplicate
ordering — skip it). This enforces a canonical left-to-right consumption order
among equal elements, generating each distinct permutation exactly once with no
post-filtering.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class PermutationsII {
    public List<List<Integer>> permuteUnique(int[] nums) {
        Arrays.sort(nums);                          // group equal values
        List<List<Integer>> result = new ArrayList<>();
        backtrack(nums, new boolean[nums.length], new ArrayList<>(), result);
        return result;
    }

    private void backtrack(int[] nums, boolean[] used,
                           List<Integer> current, List<List<Integer>> result) {
        if (current.size() == nums.length) {
            result.add(new ArrayList<>(current));
            return;
        }
        for (int i = 0; i < nums.length; i++) {
            if (used[i]) continue;                   // element already placed
            // Skip duplicate: if equal to previous AND previous not yet used at
            // this level, using it now would duplicate an earlier branch.
            if (i > 0 && nums[i] == nums[i - 1] && !used[i - 1]) continue;

            used[i] = true;                          // choose
            current.add(nums[i]);
            backtrack(nums, used, current, result);
            current.remove(current.size() - 1);      // un-choose
            used[i] = false;
        }
    }

    public static void main(String[] args) {
        PermutationsII s = new PermutationsII();
        System.out.println(s.permuteUnique(new int[]{1, 1, 2}));
        // [[1,1,2],[1,2,1],[2,1,1]]
        System.out.println(s.permuteUnique(new int[]{1, 2, 3}));
        // 6 permutations (no dups)
    }
}

/* COMPLEXITY: Time O(n * n!) worst case, Space O(n) recursion + used[].
   TIPS/GOTCHAS: Must sort first. The dedup condition `!used[i-1]` is the subtle
   part: it enforces that equal elements are consumed in fixed left-to-right
   order, eliminating duplicate permutations without a hash set. */
