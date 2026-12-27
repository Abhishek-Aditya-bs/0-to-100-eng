/*
Problem 26: Product of Array Except Self  [Arrays & Hashing | Medium]
LeetCode: 238 - https://leetcode.com/problems/product-of-array-except-self/

--- PROBLEM STATEMENT ---
Given an integer array `nums`, return an array `answer` such that `answer[i]` is
equal to the product of all the elements of `nums` except `nums[i]`. The product
of any prefix or suffix of `nums` is guaranteed to fit in a 32-bit integer. You
must write an algorithm that runs in O(n) time and WITHOUT using the division
operation.

Constraints:
- 2 <= nums.length <= 10^5
- -30 <= nums[i] <= 30
- The product of any prefix or suffix of nums is guaranteed to fit in 32-bit int
- Follow-up: O(1) extra space (the output array does not count as extra space)

Example:
  Input:  nums = [1,2,3,4]
  Output: [24,12,8,6]   (24=2*3*4, 12=1*3*4, 8=1*2*4, 6=1*2*3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach computes, for each index i, the product of all other elements
by looping over the whole array again - that is O(n^2). A faster-but-disallowed
trick is to compute the total product once and divide by nums[i], which is O(n)
but breaks when any element is zero and the problem explicitly forbids division.

--- OPTIMAL (how I'd explain it in an interview) ---
The product except self at index i is (product of everything to the left of i) *
(product of everything to the right of i). Do two passes: first a left-to-right
pass storing the running prefix product directly into the answer array, then a
right-to-left pass maintaining a single suffix-product variable and multiplying it
into each answer slot. This needs no division, runs in O(n), and uses only O(1)
extra space beyond the output array.
*/

import java.util.*;

class ProductOfArrayExceptSelf {
    public int[] productExceptSelf(int[] nums) {
        int n = nums.length;
        int[] answer = new int[n];

        // Pass 1: answer[i] = product of all elements to the LEFT of i.
        answer[0] = 1;
        for (int i = 1; i < n; i++) {
            answer[i] = answer[i - 1] * nums[i - 1];
        }

        // Pass 2: multiply in the product of all elements to the RIGHT of i.
        int suffix = 1; // running product of elements seen from the right
        for (int i = n - 1; i >= 0; i--) {
            answer[i] *= suffix;     // left product * right product
            suffix *= nums[i];       // extend suffix to include current element
        }
        return answer;
    }

    public static void main(String[] args) {
        ProductOfArrayExceptSelf sol = new ProductOfArrayExceptSelf();
        System.out.println(Arrays.toString(sol.productExceptSelf(new int[]{1,2,3,4})));   // [24, 12, 8, 6]
        System.out.println(Arrays.toString(sol.productExceptSelf(new int[]{-1,1,0,-3,3}))); // [0, 0, 9, 0, 0]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (output array excluded).
   TIPS/GOTCHAS: No division allowed (and it fails on zeros anyway). Reuse the output array as the prefix buffer to hit O(1) space. */
