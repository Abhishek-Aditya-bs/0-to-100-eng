/*
Problem 25: Tuple with Same Product  [Math & Geometry | Medium]
LeetCode: 1726 - https://leetcode.com/problems/tuple-with-same-product/

--- PROBLEM STATEMENT ---
Given an array `nums` of DISTINCT positive integers, return the number of tuples
(a, b, c, d) such that a*b == c*d, where a, b, c, d are distinct elements of nums.

Constraints: 1 <= nums.length <= 1000; 1 <= nums[i] <= 1e4; all elements distinct.

Example:
  Input: nums = [2,3,4,6]
  Output: 8
  (Products: 2*6 == 3*4 == 12. From this pair-of-pairs we get 8 ordered tuples.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try all 4-element ordered combinations of distinct indices and count those where
a*b == c*d. That is O(n^4), which for n up to 1000 is 1e12 operations — far too
slow. Space is O(1). Clearly we need to exploit the product structure rather than
brute-forcing quadruples.

--- OPTIMAL (how I'd explain it in an interview) ---
Iterate over all unordered pairs (i<j) and record how many pairs produce each
product value in a hashmap. If a given product is formed by k different pairs, any
2 of those k pairs can combine into a valid quadruple: choose 2 of k = k*(k-1)/2
pair-of-pairs, and each pair-of-pairs maps to 8 ordered tuples (2 orderings within
each pair times 2 ways to assign which pair is (a,b) vs (c,d)). So add
8 * k*(k-1)/2 = 4*k*(k-1) for each product group. This is O(n^2) time.
*/

import java.util.HashMap;
import java.util.Map;

class TupleWithSameProduct {

    public int tupleSameProduct(int[] nums) {
        int n = nums.length;
        // Count how many index-pairs produce each product.
        Map<Integer, Integer> productCount = new HashMap<>();
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                int p = nums[i] * nums[j];
                productCount.merge(p, 1, Integer::sum);
            }
        }

        int total = 0;
        // For each product made by k pairs: choose 2 pairs (k*(k-1)/2), each yields 8 ordered tuples.
        for (int k : productCount.values()) {
            if (k > 1) total += 4 * k * (k - 1); // 8 * (k*(k-1)/2)
        }
        return total;
    }

    public static void main(String[] args) {
        TupleWithSameProduct sol = new TupleWithSameProduct();
        System.out.println(sol.tupleSameProduct(new int[]{2, 3, 4, 6}));      // 8
        System.out.println(sol.tupleSameProduct(new int[]{1, 2, 4, 5, 10}));  // 16
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2) worst-case for distinct products.
   TIPS/GOTCHAS: The factor 8 = 2 (swap within pair1) * 2 (swap within pair2) * 2 (swap the two pairs). Products fit in int (<=1e8). */
