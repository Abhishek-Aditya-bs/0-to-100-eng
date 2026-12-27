/*
Problem 79: Find the Difference of Two Arrays  [Arrays & Hashing | Easy]
LeetCode: 2215 - https://leetcode.com/problems/find-the-difference-of-two-arrays/

--- PROBLEM STATEMENT ---
Given two 0-indexed integer arrays nums1 and nums2, return a list answer of size 2
where:
  answer[0] = the DISTINCT integers in nums1 that are NOT present in nums2.
  answer[1] = the DISTINCT integers in nums2 that are NOT present in nums1.
Each value in the result lists must be distinct; the order does not matter.

Constraints:
- 1 <= nums1.length, nums2.length <= 1000
- -1000 <= nums1[i], nums2[i] <= 1000

Example:
Input:  nums1 = [1,2,3], nums2 = [2,4,6]
Output: [[1,3],[4,6]]   (1,3 are in nums1 not nums2; 4,6 are in nums2 not nums1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive way is, for each element of nums1, linearly scan nums2 to see if it
exists; if not, add it to the first result (taking care to skip duplicates). Then
do the symmetric scan for nums2 against nums1. The membership checks make this
O(n*m) time, and de-duplicating each list adds more work. It's correct but slow and
the duplicate handling is fiddly.

--- OPTIMAL (how I'd explain it in an interview) ---
Put each array's values into a HashSet, which both removes duplicates and gives O(1)
membership tests. Then for every value in set1, if it is not in set2, it belongs in
answer[0]; symmetrically for set2 vs set1 into answer[1]. Iterating the sets
naturally yields distinct values. Total work is O(n + m) time and O(n + m) space.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class FindTheDifferenceOfTwoArrays {

    static List<List<Integer>> findDifference(int[] nums1, int[] nums2) {
        Set<Integer> set1 = new HashSet<>();  // distinct values of nums1
        Set<Integer> set2 = new HashSet<>();  // distinct values of nums2
        for (int v : nums1) set1.add(v);
        for (int v : nums2) set2.add(v);

        List<Integer> onlyIn1 = new ArrayList<>();
        for (int v : set1) {
            if (!set2.contains(v)) onlyIn1.add(v);   // in nums1 but absent from nums2
        }
        List<Integer> onlyIn2 = new ArrayList<>();
        for (int v : set2) {
            if (!set1.contains(v)) onlyIn2.add(v);   // in nums2 but absent from nums1
        }
        return Arrays.asList(onlyIn1, onlyIn2);      // size-2 answer
    }

    public static void main(String[] args) {
        System.out.println(findDifference(new int[]{1,2,3}, new int[]{2,4,6}));
        // [[1, 3], [4, 6]]   (order within each list may vary)
        System.out.println(findDifference(new int[]{1,2,3,3}, new int[]{1,1,2,2}));
        // [[3], []]
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n + m).  TIPS/GOTCHAS: HashSet handles both
   distinctness and O(1) lookup at once. Result order doesn't matter, so iterating
   the sets directly is fine. */
