/*
Problem 09: Shuffle the Array  [Bit Manipulation | Easy]
LeetCode: 1470 - https://leetcode.com/problems/shuffle-the-array/

--- PROBLEM STATEMENT ---
Given the array `nums` consisting of 2n elements in the form
[x1, x2, ..., xn, y1, y2, ..., yn], return the array in the form
[x1, y1, x2, y2, ..., xn, yn].

Constraints:
  - 1 <= n <= 500
  - nums.length == 2n
  - 1 <= nums[i] <= 10^3

Example:
  Input:  nums = [2,5,1,3,4,7], n = 3
  Output: [2,3,5,4,1,7]
  Explanation: x = [2,5,1], y = [3,4,7]; interleaved -> [2,3,5,4,1,7].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Allocate a fresh result array of size 2n and fill it by walking i from 0 to n-1,
placing nums[i] (an x) and nums[i+n] (a y) into positions 2i and 2i+1. This is
the natural O(n) time, O(n) space approach and is perfectly acceptable.

--- OPTIMAL (how I'd explain it in an interview) ---
The simple two-pointer fill above is already optimal in time. To do it truly
in place with O(1) extra space, you can pack two values into each slot using bit
manipulation: since each value fits in 10 bits (<= 1000 < 1024), store the new
value in the high 10 bits while keeping the old value in the low 10 bits, then a
second pass right-shifts every slot by 10 to extract the final answer. I show
the clear O(n)-space version, since it's the expected interview answer.
*/

import java.util.Arrays;

class ShuffleTheArray {
    static int[] shuffle(int[] nums, int n) {
        int[] res = new int[2 * n];
        for (int i = 0; i < n; i++) {
            res[2 * i] = nums[i];           // x_i goes to even index
            res[2 * i + 1] = nums[i + n];   // y_i goes to next odd index
        }
        return res;
    }

    public static void main(String[] args) {
        System.out.println(Arrays.toString(shuffle(new int[]{2,5,1,3,4,7}, 3))); // [2,3,5,4,1,7]
        System.out.println(Arrays.toString(shuffle(new int[]{1,2,3,4,4,3,2,1}, 4))); // [1,4,2,3,3,2,4,1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) (output). An in-place O(1)-extra variant
   exists via 10-bit packing since values <= 1000 < 2^10.
   TIPS/GOTCHAS: Index mapping is x_i -> 2i, y_i (= nums[i+n]) -> 2i+1. */
