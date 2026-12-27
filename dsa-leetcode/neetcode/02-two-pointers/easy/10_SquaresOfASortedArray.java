/*
Problem 10: Squares of a Sorted Array  [Two Pointers | Easy]
LeetCode: 977 - https://leetcode.com/problems/squares-of-a-sorted-array/

--- PROBLEM STATEMENT ---
Given an integer array nums sorted in non-decreasing order, return an array of the squares
of each number sorted in non-decreasing order.

Constraints:
  - 1 <= nums.length <= 10^4
  - -10^4 <= nums[i] <= 10^4
  - nums is sorted in non-decreasing order.

Example:
  Input:  nums = [-4,-1,0,3,10]
  Output: [0,1,9,16,100]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach squares every element, then sorts the resulting array. Squaring is O(n)
but the sort makes it O(n log n) time. It also throws away the fact that the input is
already sorted, which we could exploit to do better.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the input is sorted, the largest squares come from the extremes (most negative or
most positive). Use two pointers at both ends and fill the result array from the back. At
each step compare the absolute values (or squares) of the left and right elements, place
the larger square at the current end slot, and move that pointer inward. This produces a
sorted result in a single O(n) pass with O(n) output space and no sort.
*/

import java.util.Arrays;

class SquaresOfASortedArray {

    public int[] sortedSquares(int[] nums) {
        int n = nums.length;
        int[] result = new int[n];
        int left = 0, right = n - 1;
        int pos = n - 1;            // fill the result from the back (largest first)
        while (left <= right) {
            int leftSq = nums[left] * nums[left];
            int rightSq = nums[right] * nums[right];
            if (leftSq > rightSq) { // the more-negative end has the bigger square
                result[pos--] = leftSq;
                left++;
            } else {
                result[pos--] = rightSq;
                right--;
            }
        }
        return result;
    }

    public static void main(String[] args) {
        SquaresOfASortedArray sol = new SquaresOfASortedArray();
        System.out.println(Arrays.toString(sol.sortedSquares(new int[]{-4, -1, 0, 3, 10}))); // [0, 1, 9, 16, 100]
        System.out.println(Arrays.toString(sol.sortedSquares(new int[]{-7, -3, 2, 3, 11}))); // [4, 9, 9, 49, 121]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the output.
   TIPS/GOTCHAS: Fill the result from the back; use left <= right so the final middle element is captured. */
