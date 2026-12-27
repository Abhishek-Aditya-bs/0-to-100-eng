/*
Problem 11: Array With Elements Not Equal to Average of Neighbors  [Two Pointers | Medium]
LeetCode: 1968 - https://leetcode.com/problems/array-with-elements-not-equal-to-average-of-neighbors/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array nums of DISTINCT integers. You want to rearrange the
elements so that EVERY element (except the first and last) is NOT equal to the average of
its two neighbors. Formally, for every i in the range 1 <= i <= n-2, the condition
(nums[i-1] + nums[i+1]) / 2 != nums[i] should hold. Return ANY valid rearrangement (a valid
answer is guaranteed to exist).

Key constraints:
  - 3 <= nums.length <= 10^5
  - 0 <= nums[i] <= 10^5, all elements are distinct.

Example:
  Input:  nums = [1,2,3,4,5]
  Output: [1,2,4,5,3]   (one valid answer; e.g. element 4 has neighbors 2 and 5 -> avg 3.5 != 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try permutations of the array and, for each, check whether every middle
element avoids being the average of its neighbors, returning the first valid one. Generating
permutations is O(n!) which is hopelessly slow. Even a randomized "shuffle then check" loop
has no good worst-case bound. We want a deterministic construction instead.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: if I sort the array and then interleave it as a "wave" / zig-zag, no element ends
up being the average of both neighbors. The clean trick: sort the array, then split into a
lower half and an upper half and alternate placing one element from each. Equivalently (and
simplest): sort, then swap every adjacent pair (indices 0&1, 2&3, ...). After this pass each
interior element is either a local peak or a local valley relative to its sorted neighbors, so
it can't equal their average. This is O(n log n) from the sort and O(n) for the rearrange.
*/

import java.util.Arrays;

class ArrayWithElementsNotEqualToAverageOfNeighbors {

    public int[] rearrangeArray(int[] nums) {
        Arrays.sort(nums);                         // sort ascending first
        // swap each adjacent pair (i, i+1) to create a zig-zag / wave pattern
        for (int i = 0; i + 1 < nums.length; i += 2) {
            int tmp = nums[i];
            nums[i] = nums[i + 1];
            nums[i + 1] = tmp;
        }
        return nums;
    }

    // helper to verify the produced array satisfies the condition
    private static boolean isValid(int[] a) {
        for (int i = 1; i + 1 < a.length; i++) {
            // use 2*a[i] vs sum to avoid floating point
            if (2 * a[i] == a[i - 1] + a[i + 1]) return false;
        }
        return true;
    }

    public static void main(String[] args) {
        ArrayWithElementsNotEqualToAverageOfNeighbors sol =
                new ArrayWithElementsNotEqualToAverageOfNeighbors();

        int[] r1 = sol.rearrangeArray(new int[]{1, 2, 3, 4, 5});
        System.out.println(Arrays.toString(r1) + " valid=" + isValid(r1));

        int[] r2 = sol.rearrangeArray(new int[]{6, 2, 0, 9, 7});
        System.out.println(Arrays.toString(r2) + " valid=" + isValid(r2));
    }
}

/* COMPLEXITY: Time O(n log n) (sort), Space O(1) extra (sorts in place; output is the input array).
   TIPS/GOTCHAS: Use 2*nums[i] == nums[i-1]+nums[i+1] instead of dividing by 2 to dodge float
   rounding. Any valid arrangement is accepted, so the swap-adjacent-pairs wave is enough. */
