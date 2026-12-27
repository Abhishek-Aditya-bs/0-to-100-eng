/*
Problem 57: Maximum Product Difference Between Two Pairs  [Arrays & Hashing | Easy]
LeetCode: 1913 - https://leetcode.com/problems/maximum-product-difference-between-two-pairs/

--- PROBLEM STATEMENT ---
The product difference between two pairs (a, b) and (c, d) is defined as (a*b) - (c*d).
Given an integer array `nums`, choose four DISTINCT indices w, x, y, z such that the
product difference (nums[w]*nums[x]) - (nums[y]*nums[z]) is MAXIMIZED. Return that
maximum product difference.

Constraints:
- 4 <= nums.length <= 10^4
- 1 <= nums[i] <= 10^4   (all values are positive)

Example:
  Input:  nums = [5,6,2,7,4]
  Output: 34
  Explanation: Pick (6,7) and (2,4): (6*7) - (2*4) = 42 - 8 = 34.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could try every combination of four distinct indices, compute the product difference
for each, and keep the maximum. With nested loops that is O(n^4) which is far too slow for
n up to 10^4. Even smarter brute force over all pair-of-pairs is O(n^2) pairs, still too
much. So brute force is conceptually simple but impractical here.

--- OPTIMAL (how I'd explain it in an interview) ---
Because all numbers are positive, to maximize (a*b) - (c*d) I want the FIRST product as
large as possible and the SECOND product as small as possible. The largest product comes
from the two biggest numbers, and the smallest product from the two smallest numbers. So I
scan once tracking the top-2 maximums and the bottom-2 minimums, then return
max1*max2 - min1*min2. O(n) time, O(1) space.
*/

class MaximumProductDifferenceBetweenTwoPairs {

    static int maxProductDifference(int[] nums) {
        // Track two largest (max1 >= max2) and two smallest (min1 <= min2).
        int max1 = Integer.MIN_VALUE, max2 = Integer.MIN_VALUE;
        int min1 = Integer.MAX_VALUE, min2 = Integer.MAX_VALUE;
        for (int v : nums) {
            // Update the top-2 maximums.
            if (v > max1) { max2 = max1; max1 = v; }
            else if (v > max2) { max2 = v; }
            // Update the bottom-2 minimums.
            if (v < min1) { min2 = min1; min1 = v; }
            else if (v < min2) { min2 = v; }
        }
        // Biggest possible product minus smallest possible product.
        return max1 * max2 - min1 * min2;
    }

    public static void main(String[] args) {
        System.out.println(maxProductDifference(new int[]{5, 6, 2, 7, 4})); // 34
        System.out.println(maxProductDifference(new int[]{4, 2, 5, 9, 7, 4, 8})); // 9*8 - 2*4 = 64
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Works only because all nums are positive;
   if negatives were allowed the "smallest product" reasoning would break. */
