/*
Problem 20: Sort Colors  [Arrays & Hashing | Medium]
LeetCode: 75 - https://leetcode.com/problems/sort-colors/

--- PROBLEM STATEMENT ---
Given an array nums with n objects colored red, white, or blue, sort them in-place so that objects of
the same color are adjacent, in the order red, white, blue. We use integers 0, 1, 2 to represent red,
white, and blue respectively. You must solve this without using the library's sort function.
Follow-up: a one-pass, O(1) extra space algorithm.

Constraints:
  1 <= n <= 300
  nums[i] is 0, 1, or 2.

Example:
  Input:  nums = [2,0,2,1,1,0]
  Output: [0,0,1,1,2,2]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is counting sort in two passes: first count how many 0s, 1s, and 2s exist, then
overwrite the array with that many 0s, followed by 1s, then 2s. It is O(n) time and O(1) space and is
perfectly correct, but it touches the array twice and isn't the single-pass solution the follow-up asks
for.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the Dutch National Flag one-pass partition with three pointers: low (boundary for 0s), mid (current
scanner), and high (boundary for 2s). Scan with mid: if nums[mid] is 0 swap it down to low and advance
both low and mid; if it's 2 swap it up to high and shrink high WITHOUT advancing mid (the swapped-in
value is unexamined); if it's 1 just advance mid. When mid passes high, everything is partitioned into
0s | 1s | 2s in a single in-place pass, O(1) space.
*/

import java.util.*;

class SortColors {

    void sortColors(int[] nums) {
        int low = 0, mid = 0, high = nums.length - 1;
        while (mid <= high) {
            if (nums[mid] == 0) {
                swap(nums, low, mid); // send 0 to the front region
                low++;
                mid++;                // value moved to low is already settled (was 0 or 1)
            } else if (nums[mid] == 2) {
                swap(nums, mid, high); // send 2 to the back region
                high--;
                // do NOT advance mid: the swapped-in value still needs inspection
            } else {
                mid++;                 // 1 stays in the middle, move on
            }
        }
    }

    private void swap(int[] a, int i, int j) {
        int t = a[i]; a[i] = a[j]; a[j] = t;
    }

    public static void main(String[] args) {
        SortColors s = new SortColors();
        int[] a = {2, 0, 2, 1, 1, 0};
        s.sortColors(a);
        System.out.println(Arrays.toString(a)); // [0, 0, 1, 1, 2, 2]
        int[] b = {2, 0, 1};
        s.sortColors(b);
        System.out.println(Arrays.toString(b)); // [0, 1, 2]
    }
}

/* COMPLEXITY: Time O(n) single pass, Space O(1) in-place. TIPS/GOTCHAS: when you swap a 2 to the back,
   do NOT increment mid, because the element pulled in from high is unexamined; only advance mid on 0s
   and 1s. */
