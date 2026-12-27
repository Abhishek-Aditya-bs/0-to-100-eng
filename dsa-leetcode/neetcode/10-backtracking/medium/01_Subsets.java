/*
Problem 01: Subsets  [Backtracking | Medium]
LeetCode: 78 - https://leetcode.com/problems/subsets/

--- PROBLEM STATEMENT ---
Given an integer array `nums` of UNIQUE elements, return all possible subsets
(the power set). The solution set must NOT contain duplicate subsets; the order
of the subsets and the order of elements within them does not matter.

Constraints:
- 1 <= nums.length <= 10
- -10 <= nums[i] <= 10
- All elements of nums are unique.

Example:
  Input:  nums = [1,2,3]
  Output: [[],[1],[2],[3],[1,2],[1,3],[2,3],[1,2,3]]   (any order accepted)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A clean brute force is to iterate i from 0 to 2^n - 1, treating each integer as
a bitmask over the n elements; bit j set means include nums[j] in that subset.
Build each subset by scanning the bits. This enumerates exactly 2^n subsets and
is straightforward. Time is O(n * 2^n) since each of the 2^n masks costs O(n) to
decode, and space is O(n * 2^n) for the output.

--- OPTIMAL (how I'd explain it in an interview) ---
Same asymptotic cost but expressed as a decision tree via backtracking. At each
index we make a binary choice: include nums[index] or skip it, then recurse on
index+1. When index reaches the end we record a copy of the current partial
subset. The recursion naturally generates the power set without duplicates
because each element is decided exactly once and we never revisit earlier
indices. Adding/removing the element around the recursive call ("choose, explore,
un-choose") keeps a single shared list.
*/

import java.util.ArrayList;
import java.util.List;

class Subsets {
    public List<List<Integer>> subsets(int[] nums) {
        List<List<Integer>> result = new ArrayList<>();
        backtrack(0, nums, new ArrayList<>(), result);
        return result;
    }

    private void backtrack(int index, int[] nums, List<Integer> current, List<List<Integer>> result) {
        // Every node in the decision tree is itself a valid subset, so record at the leaf
        if (index == nums.length) {
            result.add(new ArrayList<>(current)); // copy: current is mutated as we backtrack
            return;
        }
        // Choice 1: include nums[index]
        current.add(nums[index]);
        backtrack(index + 1, nums, current, result);
        // Un-choose so we can explore the "skip" branch with a clean state
        current.remove(current.size() - 1);
        // Choice 2: skip nums[index]
        backtrack(index + 1, nums, current, result);
    }

    public static void main(String[] args) {
        Subsets s = new Subsets();
        System.out.println(s.subsets(new int[]{1, 2, 3})); // 8 subsets
        System.out.println(s.subsets(new int[]{0}));        // [[0], []]
    }
}

/* COMPLEXITY: Time O(n * 2^n), Space O(n * 2^n) output (O(n) recursion depth).
   TIPS/GOTCHAS: Always add a COPY of `current` (it is mutated in place). Unique
   inputs mean no dedup needed; if duplicates were allowed you'd sort + skip. */
