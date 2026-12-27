/*
Problem 08: Rotate Array  [Two Pointers | Medium]
LeetCode: 189 - https://leetcode.com/problems/rotate-array/

--- PROBLEM STATEMENT ---
Given an integer array nums, rotate it to the RIGHT by k steps, where k is
non-negative. Do it in place. Follow-up: solve with O(1) extra space.

Constraints:
  1 <= nums.length <= 10^5
  -2^31 <= nums[i] <= 2^31 - 1
  0 <= k <= 10^5

Example:
  Input:  nums = [1,2,3,4,5,6,7], k = 3
  Output: [5,6,7,1,2,3,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest correct approach copies each element to its destination index
((i + k) % n) in a new array of size n, then copies back. That is O(n) time but O(n)
extra space. An even more naive version rotates by one position k times, shifting all
n elements each step, costing O(n * k) time which is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the reversal trick in place. First reduce k modulo n (rotating by n is a no-op).
Then reverse the whole array, reverse the first k elements, and reverse the remaining
n - k elements. The composition of these three reversals yields a right rotation by k.
It is three linear passes, so O(n) time and O(1) extra space, using a two-pointer
reverse helper.
*/

import java.util.Arrays;

class RotateArray {

    public void rotate(int[] nums, int k) {
        int n = nums.length;
        k %= n;                 // rotating by multiples of n changes nothing
        reverse(nums, 0, n - 1);     // reverse the whole array
        reverse(nums, 0, k - 1);     // reverse the first k
        reverse(nums, k, n - 1);     // reverse the rest
    }

    // two-pointer in-place reverse of nums[i..j]
    private void reverse(int[] nums, int i, int j) {
        while (i < j) {
            int tmp = nums[i];
            nums[i] = nums[j];
            nums[j] = tmp;
            i++;
            j--;
        }
    }

    public static void main(String[] args) {
        RotateArray sol = new RotateArray();
        int[] a = {1, 2, 3, 4, 5, 6, 7};
        sol.rotate(a, 3);
        System.out.println(Arrays.toString(a)); // [5, 6, 7, 1, 2, 3, 4]

        int[] b = {-1, -100, 3, 99};
        sol.rotate(b, 2);
        System.out.println(Arrays.toString(b)); // [3, 99, -1, -100]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Always do k %= n first or k >= n breaks the reversals. Three reversals:
   whole, first k, last n-k. */
