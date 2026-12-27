/*
Problem 78: Dot Product of Two Sparse Vectors  [Arrays & Hashing | Medium]
LeetCode: 1570 - https://leetcode.com/problems/dot-product-of-two-sparse-vectors/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given two sparse vectors (most entries are 0), compute their dot product. Implement SparseVector:
  - SparseVector(int[] nums): constructs the object from the dense array nums.
  - int dotProduct(SparseVector vec): returns the dot product of this vector and vec.
A sparse vector should be stored efficiently (store only non-zero entries).
Follow-up: handle the case where only one of the two vectors is sparse.

Constraints:
  n == nums.length,  1 <= n <= 10^5,  100 <= nums[i] <= 100,  same length for both vectors.

Example:
  Input:  nums1 = [1,0,0,2,3], nums2 = [0,3,0,4,0]
  Output: 8
  Explanation: 1*0 + 0*3 + 0*0 + 2*4 + 3*0 = 8.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive design keeps both vectors as full dense arrays and multiplies element by element across
all n positions, summing the products. That is O(n) time and O(n) space per vector, wasting work on
the many zero entries that contribute nothing to the dot product — the whole point of "sparse."

--- OPTIMAL (how I'd explain it in an interview) ---
Store only the non-zero entries as a HashMap from index to value (or a list of [index, value] pairs).
For dotProduct, iterate over the SMALLER map's entries and look up the matching index in the other
vector's map, accumulating the product only when both are non-zero. This makes the cost proportional
to the number of non-zero overlaps rather than n. Iterating the smaller map handles the follow-up where
only one vector is truly sparse.
*/

import java.util.*;

class DotProductOfTwoSparseVectors {

    static class SparseVector {
        // index -> non-zero value
        private final Map<Integer, Integer> nonZero = new HashMap<>();

        SparseVector(int[] nums) {
            for (int i = 0; i < nums.length; i++) {
                if (nums[i] != 0) nonZero.put(i, nums[i]); // skip zeros entirely
            }
        }

        int dotProduct(SparseVector vec) {
            // Iterate the smaller map for efficiency (follow-up friendly).
            Map<Integer, Integer> small = this.nonZero;
            Map<Integer, Integer> large = vec.nonZero;
            if (small.size() > large.size()) { Map<Integer, Integer> t = small; small = large; large = t; }

            int sum = 0;
            for (Map.Entry<Integer, Integer> e : small.entrySet()) {
                Integer other = large.get(e.getKey()); // matching index in the other vector
                if (other != null) sum += e.getValue() * other; // both non-zero -> contributes
            }
            return sum;
        }
    }

    public static void main(String[] args) {
        SparseVector v1 = new SparseVector(new int[]{1, 0, 0, 2, 3});
        SparseVector v2 = new SparseVector(new int[]{0, 3, 0, 4, 0});
        System.out.println(v1.dotProduct(v2)); // 8

        SparseVector a = new SparseVector(new int[]{0, 1, 0, 0, 0});
        SparseVector b = new SparseVector(new int[]{0, 0, 0, 0, 2});
        System.out.println(a.dotProduct(b)); // 0
    }
}

/* COMPLEXITY: Build O(n); dotProduct O(min(nz1, nz2)).  Space O(nz) for non-zero entries.
   TIPS/GOTCHAS: Iterate the smaller map and look up the other to keep the follow-up case fast. */
