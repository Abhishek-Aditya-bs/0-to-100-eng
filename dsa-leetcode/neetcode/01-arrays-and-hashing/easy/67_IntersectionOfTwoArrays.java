/*
Problem 67: Intersection of Two Arrays  [Arrays & Hashing | Easy]
LeetCode: 349 - https://leetcode.com/problems/intersection-of-two-arrays/

--- PROBLEM STATEMENT ---
Given two integer arrays nums1 and nums2, return an array of their intersection.
Each element in the result must be UNIQUE and you may return the result in any order.

Constraints:
  - 1 <= nums1.length, nums2.length <= 1000
  - 0 <= nums1[i], nums2[i] <= 1000

Example:
  Input:  nums1 = [4,9,5], nums2 = [9,4,9,8,4]
  Output: [9,4]   (or [4,9] - any order; each value appears once)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every element of nums1, scan nums2 to check membership; if found, add it to a
result collection while skipping duplicates. The nested scan plus duplicate-checking
costs O(n*m) time. It works but is wasteful since repeated linear membership tests
re-scan nums2 over and over.

--- OPTIMAL (how I'd explain it in an interview) ---
Use sets to get O(1) membership and automatic de-duplication. Put all of nums1 into a
HashSet, then iterate nums2; for each value present in that set, add it to a result set
(which keeps results unique) and remove it from the first set to avoid re-adding. Copy
the result set to an array. This is O(n + m) time and O(n) space - the linear membership
of sets replaces the inner scan of the brute force.
*/

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

class IntersectionOfTwoArrays {

    public int[] intersection(int[] nums1, int[] nums2) {
        // Set of all distinct values in nums1 for O(1) membership tests.
        Set<Integer> seen = new HashSet<>();
        for (int x : nums1) seen.add(x);

        // Result set guarantees uniqueness in the output.
        Set<Integer> result = new HashSet<>();
        for (int x : nums2) {
            if (seen.contains(x)) {
                result.add(x); // Common value; Set dedupes automatically.
            }
        }

        // Convert the result set to a primitive int[].
        int[] out = new int[result.size()];
        int i = 0;
        for (int v : result) out[i++] = v;
        return out;
    }

    public static void main(String[] args) {
        IntersectionOfTwoArrays sol = new IntersectionOfTwoArrays();
        System.out.println(Arrays.toString(sol.intersection(
                new int[]{4, 9, 5}, new int[]{9, 4, 9, 8, 4}))); // [4, 9] (any order)
        System.out.println(Arrays.toString(sol.intersection(
                new int[]{1, 2, 2, 1}, new int[]{2, 2}))); // [2]
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n + m).  TIPS/GOTCHAS: Output must be UNIQUE values (use a Set);
   order doesn't matter. If both arrays were pre-sorted, two pointers would give O(1) extra space. */
