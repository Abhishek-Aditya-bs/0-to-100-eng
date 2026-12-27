/*
Problem 10: Find Anagram Mappings  [Arrays & Hashing | Easy]
LeetCode: 760 - https://leetcode.com/problems/find-anagram-mappings/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given two integer arrays nums1 and nums2 where nums2 is an anagram of nums1
(it contains the same elements, just shuffled). Both arrays contain only DISTINCT
values. Build a mapping array ans of the same length such that ans[i] is the index j
in nums2 at which nums1[i] appears, i.e. nums2[ans[i]] == nums1[i]. If multiple valid
answers exist any is fine, but the constraints guarantee distinct values so the index
is unique.

Constraints:
- 1 <= nums1.length == nums2.length <= 100
- 0 <= nums1[i], nums2[i] <= 1e5
- nums2 is an anagram of nums1; all values within an array are distinct.

Example:
  Input:  nums1 = [12, 28, 46, 32, 50], nums2 = [50, 12, 32, 46, 28]
  Output: [1, 4, 3, 2, 0]
  Explanation: nums1[0]=12 sits at index 1 in nums2, nums1[1]=28 at index 4, etc.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every element of nums1 I'd linearly scan nums2 to find the matching value and
record its index into the answer. That is a nested loop: for each of the n elements
of nums1, up to n comparisons in nums2. This is simple and needs no extra memory
beyond the output array, but it runs in O(n^2) time, which is wasteful since we repeat
the same scans of nums2 over and over.

--- OPTIMAL (how I'd explain it in an interview) ---
Since values are distinct, I can pre-index nums2 once into a hash map from value ->
index in a single pass. Then for each value in nums1 I do an O(1) lookup to fetch its
index in nums2 and write it into the answer. This trades a little hash-map space for a
single linear pass over each array, giving O(n) time overall.
*/

import java.util.HashMap;
import java.util.Arrays;

class FindAnagramMappings {
    public int[] anagramMappings(int[] nums1, int[] nums2) {
        // Map each value in nums2 to its index; values are distinct so no collisions.
        HashMap<Integer, Integer> valueToIndex = new HashMap<>();
        for (int j = 0; j < nums2.length; j++) {
            valueToIndex.put(nums2[j], j); // record where each value lives in nums2
        }

        int[] ans = new int[nums1.length];        // answer has same length as nums1
        for (int i = 0; i < nums1.length; i++) {
            // O(1) lookup of where nums1[i] appears in nums2
            ans[i] = valueToIndex.get(nums1[i]);
        }
        return ans;
    }

    public static void main(String[] args) {
        FindAnagramMappings sol = new FindAnagramMappings();
        int[] nums1 = {12, 28, 46, 32, 50};
        int[] nums2 = {50, 12, 32, 46, 28};
        System.out.println(Arrays.toString(sol.anagramMappings(nums1, nums2))); // [1, 4, 3, 2, 0]

        int[] a = {84, 46};
        int[] b = {84, 46};
        System.out.println(Arrays.toString(sol.anagramMappings(a, b)));         // [0, 1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Distinct values guarantee a unique
   index per value; if duplicates were allowed you'd need a list of indices per value. */
