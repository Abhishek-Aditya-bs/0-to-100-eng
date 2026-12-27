/*
Problem 07: Merge Two 2D Arrays by Summing Values  [Two Pointers | Easy]
LeetCode: 2570 - https://leetcode.com/problems/merge-two-2d-arrays-by-summing-values/

--- PROBLEM STATEMENT ---
You are given two 2D integer arrays nums1 and nums2. nums1[i] = [id_i, val_i] and
nums2[i] = [id_i, val_i] indicate the number with id id_i has value val_i. Each array
contains unique ids and is sorted in ascending order by id. Merge the two arrays into one
sorted ascending by id, where only ids appearing in at least one array are included, each
id appears once, and its value is the sum of its values across both arrays (treat a missing
id's value as 0). Return the resulting array sorted ascending by id.

Constraints:
  - 1 <= nums1.length, nums2.length <= 200
  - nums1[i].length == nums2[j].length == 2
  - 1 <= id_i, val_i <= 1000
  - Both arrays contain unique ids and are sorted ascending by id.

Example:
  Input:  nums1 = [[1,2],[2,3],[4,5]], nums2 = [[1,4],[3,2],[4,1]]
  Output: [[1,6],[2,3],[3,2],[4,6]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach uses a hash map / TreeMap keyed by id, iterating both arrays and summing
values per id, then reading keys back in sorted order. With a TreeMap that is O((p+q) log)
time and O(p+q) space; it works but ignores that the inputs are already sorted by id.

--- OPTIMAL (how I'd explain it in an interview) ---
Since both arrays are sorted by id, do a classic two-pointer merge. Compare current ids:
if equal, emit one entry with the summed value and advance both pointers; if nums1's id is
smaller, emit it and advance i; otherwise emit nums2's and advance j. Drain whatever remains
in either array. This produces sorted output in a single O(p + q) pass with no extra map.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class MergeTwo2DArraysBySummingValues {

    public int[][] mergeArrays(int[][] nums1, int[][] nums2) {
        List<int[]> result = new ArrayList<>();
        int i = 0, j = 0;
        while (i < nums1.length && j < nums2.length) {
            if (nums1[i][0] == nums2[j][0]) {
                // same id: combine values, advance both
                result.add(new int[]{nums1[i][0], nums1[i][1] + nums2[j][1]});
                i++;
                j++;
            } else if (nums1[i][0] < nums2[j][0]) {
                result.add(new int[]{nums1[i][0], nums1[i][1]}); // smaller id from nums1
                i++;
            } else {
                result.add(new int[]{nums2[j][0], nums2[j][1]}); // smaller id from nums2
                j++;
            }
        }
        // drain leftovers (only one of these loops runs)
        while (i < nums1.length) { result.add(new int[]{nums1[i][0], nums1[i][1]}); i++; }
        while (j < nums2.length) { result.add(new int[]{nums2[j][0], nums2[j][1]}); j++; }
        return result.toArray(new int[result.size()][]);
    }

    public static void main(String[] args) {
        MergeTwo2DArraysBySummingValues sol = new MergeTwo2DArraysBySummingValues();
        int[][] out1 = sol.mergeArrays(
                new int[][]{{1, 2}, {2, 3}, {4, 5}},
                new int[][]{{1, 4}, {3, 2}, {4, 1}});
        System.out.println(Arrays.deepToString(out1)); // [[1, 6], [2, 3], [3, 2], [4, 6]]

        int[][] out2 = sol.mergeArrays(
                new int[][]{{2, 4}, {3, 6}, {5, 5}},
                new int[][]{{1, 3}, {4, 3}});
        System.out.println(Arrays.deepToString(out2)); // [[1, 3], [2, 4], [3, 6], [4, 3], [5, 5]]
    }
}

/* COMPLEXITY: Time O(p + q), Space O(p + q) for the output.
   TIPS/GOTCHAS: Don't forget to drain the leftover tail of whichever array is longer; equal ids sum and advance BOTH pointers. */
