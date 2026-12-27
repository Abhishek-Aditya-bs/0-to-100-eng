/*
Problem 33: Make Lexicographically Smallest Array by Swapping Elements  [Greedy | Medium]
LeetCode: 2948 - https://leetcode.com/problems/make-lexicographically-smallest-array-by-swapping-elements/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array of positive integers nums and a positive integer limit.
In one operation, you can choose any two indices i and j and swap nums[i] and nums[j]
if |nums[i] - nums[j]| <= limit. Return the lexicographically smallest array that can be
obtained by performing the operation any number of times.

An array a is lexicographically smaller than b (same length) if at the first index where
they differ, a has a smaller element.

Constraints:
- 1 <= nums.length <= 10^5
- 1 <= nums[i] <= 10^9
- 1 <= limit <= 10^9

Example:
Input: nums = [1,5,3,9,8], limit = 2
Output: [1,3,5,8,9]
Explanation: Swap 5 and 3 (|5-3|=2<=2), then swap 9 and 8 (|9-8|=1<=2) -> [1,3,5,8,9].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan for any swap that reduces the array lexicographically and apply it until no
improvement is possible (a bubble-sort-like fixpoint constrained by the limit). This is hard
to reason about and can be O(n^2) or worse per pass, and it isn't obvious it converges to the
optimum. We need to understand which elements are mutually reachable.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: if we sort by value, any two adjacent sorted values whose difference <= limit are
in the same "swap group", and swaps are transitive, so a whole contiguous run of sorted values
forms one connected group that can be freely permuted among their original positions. So: sort
indices by value, split into groups where consecutive sorted values differ by <= limit, then for
each group sort its original positions ascending and place the group's sorted values into those
positions. This greedily puts the smallest available value at the earliest reachable index.
O(n log n) time.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class MakeLexicographicallySmallestArrayBySwappingElements {

    public int[] lexicographicallySmallestArray(int[] nums, int limit) {
        int n = nums.length;

        // Sort indices by their value (stable order of indices not required).
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Integer.compare(nums[a], nums[b]));

        int[] result = new int[n];

        int start = 0; // start of current group within idx
        while (start < n) {
            int end = start + 1;
            // Extend the group while consecutive sorted values differ by <= limit.
            while (end < n && nums[idx[end]] - nums[idx[end - 1]] <= limit) {
                end++;
            }

            // Original positions in this group; sort them ascending so the smallest
            // value goes to the earliest index.
            List<Integer> positions = new ArrayList<>();
            for (int k = start; k < end; k++) positions.add(idx[k]);
            positions.sort(Integer::compareTo);

            // Assign the group's already value-sorted elements into ascending positions.
            for (int k = 0; k < positions.size(); k++) {
                result[positions.get(k)] = nums[idx[start + k]];
            }

            start = end; // move to next group
        }
        return result;
    }

    public static void main(String[] args) {
        MakeLexicographicallySmallestArrayBySwappingElements sol =
                new MakeLexicographicallySmallestArrayBySwappingElements();
        System.out.println(Arrays.toString(
                sol.lexicographicallySmallestArray(new int[]{1, 5, 3, 9, 8}, 2))); // [1, 3, 5, 8, 9]
        System.out.println(Arrays.toString(
                sol.lexicographicallySmallestArray(new int[]{1, 7, 6, 18, 2, 1}, 3))); // [1, 6, 7, 18, 1, 2]
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Groups are formed on CONSECUTIVE SORTED values (transitive), not pairwise on
   the original array. Within a group, keep original positions but fill with sorted values. */
