/*
Problem 04: Partition Array According to Given Pivot  [Two Pointers | Medium]
LeetCode: 2161 - https://leetcode.com/problems/partition-array-according-to-given-pivot/

--- PROBLEM STATEMENT ---
Given a 0-indexed integer array nums and an integer pivot, rearrange nums so that:
  - every element < pivot appears before every element > pivot,
  - elements == pivot sit in between the < group and the > group,
  - the relative order of the < group and of the > group is preserved.
Return the rearranged array.

Constraints:
  1 <= nums.length <= 10^5
  -10^6 <= nums[i], pivot <= 10^6
  pivot is guaranteed to appear at least once in nums

Example:
  Input:  nums = [9,12,5,10,14,3,10], pivot = 10
  Output: [9,5,3,10,10,12,14]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach builds three separate lists - less-than, equal, and
greater-than - in one pass, then concatenates them. This is O(n) time but uses O(n)
extra space for the three lists. A comparison-based stable sort with a custom
comparator (sign of value - pivot) also works at O(n log n), which is slower than
necessary and overkill for a three-way partition.

--- OPTIMAL (how I'd explain it in an interview) ---
A clean two-pointer trick avoids any list objects. First fill the result left-to-right
with all elements less than pivot (preserving order). Then run a left pointer forward
filling the "less" elements and a right pointer backward filling the "greater"
elements while scanning nums simultaneously from both ends; the gap left in the middle
is exactly the count of pivot-equal elements, which we fill in. Net O(n) time and O(n)
output with O(1) auxiliary bookkeeping.
*/

import java.util.Arrays;

class PartitionArrayAccordingToGivenPivot {

    public int[] pivotArray(int[] nums, int pivot) {
        int n = nums.length;
        int[] res = new int[n];
        int left = 0;        // next write position from the front (for < pivot)
        int right = n - 1;   // next write position from the back (for > pivot)

        // forward scan places elements < pivot at the front in original order;
        // backward scan (mirror index) places elements > pivot at the back in original order
        for (int i = 0; i < n; i++) {
            if (nums[i] < pivot) {
                res[left++] = nums[i];           // smaller elements go left, order kept
            }
            int j = n - 1 - i;                   // mirror index for the > pivot pass
            if (nums[j] > pivot) {
                res[right--] = nums[j];          // larger elements go right, order kept
            }
        }
        // everything between left..right (inclusive) is the pivot value
        while (left <= right) {
            res[left++] = pivot;
        }
        return res;
    }

    public static void main(String[] args) {
        PartitionArrayAccordingToGivenPivot sol = new PartitionArrayAccordingToGivenPivot();
        System.out.println(Arrays.toString(sol.pivotArray(new int[]{9, 12, 5, 10, 14, 3, 10}, 10)));
        // Expected: [9, 5, 3, 10, 10, 12, 14]
        System.out.println(Arrays.toString(sol.pivotArray(new int[]{-3, 4, 3, 2}, 2)));
        // Expected: [-3, 2, 4, 3]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for output (O(1) auxiliary).
   TIPS/GOTCHAS: Run both passes in the SAME loop using a mirror index so the > group
   keeps original order. The middle gap is exactly the count of pivot-equal values. */
