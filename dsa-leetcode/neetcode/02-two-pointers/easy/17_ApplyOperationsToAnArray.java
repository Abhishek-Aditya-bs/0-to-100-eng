/*
Problem 17: Apply Operations to an Array  [Two Pointers | Easy]
LeetCode: 2460 - https://leetcode.com/problems/apply-operations-to-an-array/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array nums of size n consisting of non-negative integers.
Apply n - 1 operations in order. For the i-th operation (0 <= i < n - 1): if
nums[i] == nums[i+1], multiply nums[i] by 2 and set nums[i+1] to 0; otherwise skip.
After performing all operations, shift all 0's to the END of the array. After shifting,
every element that comes after a non-zero element should be 0. Return the resulting
array. (Operations are applied sequentially on the array as it is being modified.)

Constraints:
  2 <= nums.length <= 2000
  0 <= nums[i] <= 1000

Example:
  Input:  nums = [1,2,2,1,1,0]
  Output: [1,4,2,0,0,0]
  (i=1: 2==2 -> [1,4,0,1,1,0]; i=3: 1==1 -> [1,4,0,2,0,0]; shift zeros -> [1,4,2,0,0,0].)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Do the n-1 merge operations in a first pass, then move zeros to the end by repeatedly
scanning the array and swapping/removing zeros, or by copying all non-zero values into a
new array and padding the rest with zeros. Building a separate output array works and is
O(n) time but uses O(n) extra space; repeated scan-and-shift of zeros can degrade to
O(n^2) if done naively.

--- OPTIMAL (how I'd explain it in an interview) ---
First pass: apply the n-1 merge operations left to right exactly as described (double
nums[i] and zero nums[i+1] on a match). Second pass: compact the array in place with a
write pointer. Walk a read pointer over the array; whenever it sees a non-zero value,
write it at the write-pointer position and advance the write pointer. After the read
pass, fill the remaining tail (from write pointer to end) with zeros. This is O(n) time
and O(1) extra space, and the stable write order preserves the relative order of
non-zero elements.
*/

import java.util.Arrays;

class ApplyOperationsToAnArray {

    public int[] applyOperations(int[] nums) {
        int n = nums.length;

        // Pass 1: apply the n-1 merge operations in order
        for (int i = 0; i < n - 1; i++) {
            if (nums[i] == nums[i + 1]) {
                nums[i] *= 2;     // double the current element
                nums[i + 1] = 0;  // zero out the next element
            }
        }

        // Pass 2: move zeros to the end using a write pointer (stable compaction)
        int write = 0; // next position to place a non-zero value
        for (int read = 0; read < n; read++) {
            if (nums[read] != 0) {
                nums[write++] = nums[read];
            }
        }
        // fill the remaining tail with zeros
        while (write < n) {
            nums[write++] = 0;
        }
        return nums;
    }

    public static void main(String[] args) {
        ApplyOperationsToAnArray sol = new ApplyOperationsToAnArray();
        System.out.println(Arrays.toString(sol.applyOperations(new int[]{1, 2, 2, 1, 1, 0}))); // [1,4,2,0,0,0]
        System.out.println(Arrays.toString(sol.applyOperations(new int[]{0, 1})));             // [1,0]
    }
}

/* COMPLEXITY: Time O(n) (two linear passes), Space O(1) in place. TIPS/GOTCHAS: Do the
   merges FIRST then compact; the operations use the already-updated array, so a merge
   that zeros nums[i+1] is then a 0 and won't re-merge with the following element. */
