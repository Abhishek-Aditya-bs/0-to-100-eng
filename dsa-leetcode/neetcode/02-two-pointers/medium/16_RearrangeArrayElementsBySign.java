/*
Problem 16: Rearrange Array Elements by Sign  [Two Pointers | Medium]
LeetCode: 2149 - https://leetcode.com/problems/rearrange-array-elements-by-sign/

--- PROBLEM STATEMENT ---
You are given a 0-indexed integer array nums of EVEN length consisting of an EQUAL number of
positive and negative integers. Rearrange the elements so that:
  1. Every consecutive pair of elements has OPPOSITE signs.
  2. For all integers with the SAME sign, their relative ORDER is preserved.
  3. The rearranged array begins with a POSITIVE integer.
Return the resulting array (it is guaranteed a valid answer exists).

Key constraints:
  - 2 <= nums.length <= 2 * 10^5, nums.length is even.
  - 1 <= |nums[i]| <= 10^6; equal counts of positives and negatives; no zeros.

Example:
  Input:  nums = [3,1,-2,-5,2,-4]
  Output: [3,-2,1,-5,2,-4]
  Explanation: positives in order [3,1,2], negatives in order [-2,-5,-4]; interleave starting positive.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to repeatedly scan for the next element of the needed sign and append it,
swapping/shifting as you go to maintain order. Searching for the next correctly-signed element
each time is O(n) per placement, giving O(n^2) overall. We can do better by exploiting that the
positives go to even indices and negatives to odd indices.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: in the final array, positives occupy even indices (0,2,4,...) and negatives occupy
odd indices (1,3,5,...), each group keeping its original relative order. So I keep two write
pointers: pos starting at index 0 (steps by 2) and neg starting at index 1 (steps by 2). I scan
nums once; each positive goes to result[pos] and pos += 2, each negative goes to result[neg] and
neg += 2. One pass, O(n) time, O(n) output space.
*/

import java.util.Arrays;

class RearrangeArrayElementsBySign {

    public int[] rearrangeArray(int[] nums) {
        int n = nums.length;
        int[] res = new int[n];
        int pos = 0;   // write pointer for positives -> even indices 0,2,4,...
        int neg = 1;   // write pointer for negatives -> odd indices  1,3,5,...

        for (int x : nums) {
            if (x > 0) {                 // positive value
                res[pos] = x;
                pos += 2;                // next even slot
            } else {                     // negative value
                res[neg] = x;
                neg += 2;                // next odd slot
            }
        }
        return res;
    }

    public static void main(String[] args) {
        RearrangeArrayElementsBySign sol = new RearrangeArrayElementsBySign();

        System.out.println(Arrays.toString(
                sol.rearrangeArray(new int[]{3, 1, -2, -5, 2, -4}))); // [3, -2, 1, -5, 2, -4]
        System.out.println(Arrays.toString(
                sol.rearrangeArray(new int[]{-1, 1})));               // [1, -1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the output array.
   TIPS/GOTCHAS: Positives -> even indices, negatives -> odd indices, both stepping by 2 keeps
   relative order automatically. Result must START with a positive (so pos begins at 0). */
