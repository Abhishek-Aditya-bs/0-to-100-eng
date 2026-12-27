/*
Problem 45: Wiggle Sort  [Arrays & Hashing | Medium]
LeetCode: 280 - https://leetcode.com/problems/wiggle-sort/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an unsorted integer array nums, reorder it IN-PLACE so that
  nums[0] <= nums[1] >= nums[2] <= nums[3] >= ...
i.e. each even-indexed element is <= its right neighbor and each odd-indexed element is >= its right
neighbor. You may assume the input always has a valid answer. Follow-up: solve it in O(n) time.
Constraints (typical): 1 <= nums.length <= 5*10^4; values fit in a 32-bit int.
Example: Input nums = [3,5,2,1,6,4]  Output [1,6,2,5,3,4] (one valid wiggle arrangement;
  many valid answers exist, e.g. 1<=6>=2<=5>=3<=4).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort the array ascending, then walk it swapping each adjacent pair (indices 1&2, 3&4, ...). Because
the array is sorted, swapping neighbors in those pairs guarantees the up-down-up pattern. This is
correct and simple but costs O(n log n) for the sort, more than necessary for this looser
(non-strict) wiggle condition.

--- OPTIMAL (how I'd explain it in an interview) ---
A single greedy pass achieves O(n). For each i from 1 to n-1 check whether the local rule is
violated: at an ODD index nums[i] should be >= nums[i-1], at an EVEN index nums[i] should be
<= nums[i-1]. If violated, swap nums[i] and nums[i-1]. The key insight is that fixing the current
pair never breaks the previously satisfied pair, so one left-to-right sweep with constant-time swaps
produces a valid wiggle ordering.
*/

import java.util.Arrays;

class WiggleSort {

    public void wiggleSort(int[] nums) {
        for (int i = 1; i < nums.length; i++) {
            boolean oddNeedsBigger  = (i % 2 == 1) && nums[i] < nums[i - 1]; // want nums[i] >= prev
            boolean evenNeedsSmaller = (i % 2 == 0) && nums[i] > nums[i - 1]; // want nums[i] <= prev
            if (oddNeedsBigger || evenNeedsSmaller) {
                int tmp = nums[i];      // swap the violating pair; this also satisfies the pattern
                nums[i] = nums[i - 1];
                nums[i - 1] = tmp;
            }
        }
    }

    public static void main(String[] args) {
        WiggleSort sol = new WiggleSort();

        int[] a = {3, 5, 2, 1, 6, 4};
        sol.wiggleSort(a);
        System.out.println(Arrays.toString(a)); // valid wiggle, e.g. [3, 5, 1, 6, 4, ...] pattern holds
        System.out.println(verify(a));          // true

        int[] b = {6, 6, 5, 6, 3, 8};
        sol.wiggleSort(b);
        System.out.println(verify(b));          // true
    }

    // Helper to confirm the wiggle property nums[0]<=nums[1]>=nums[2]<=...
    private static boolean verify(int[] nums) {
        for (int i = 1; i < nums.length; i++) {
            if (i % 2 == 1 && nums[i] < nums[i - 1]) return false;
            if (i % 2 == 0 && nums[i] > nums[i - 1]) return false;
        }
        return true;
    }
}

/* COMPLEXITY: Time O(n) single pass, Space O(1) in-place.
   TIPS/GOTCHAS: This is the LOOSE wiggle (<=, >=) so greedy works directly; don't confuse it with
   LeetCode 324 "Wiggle Sort II" (strict < / > with duplicates) which needs median + 3-way partition. */
