/*
Problem 12: Largest Unique Number  [Arrays & Hashing | Easy]
LeetCode: 1133 - https://leetcode.com/problems/largest-unique-number/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an integer array nums, return the largest integer that occurs EXACTLY ONCE in
the array. If no integer occurs exactly once, return -1.

Constraints:
- 1 <= nums.length <= 2000
- 0 <= nums[i] <= 1000

Example:
  Input:  nums = [5, 7, 3, 9, 4, 9, 8, 3, 1]
  Output: 8
  Explanation: 9 and 3 appear twice; among the unique values {5,7,4,8,1} the largest is 8.

  Input:  nums = [9, 9, 8, 8]
  Output: -1   (no value appears exactly once)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate value I'd count how many times it appears by scanning the whole
array, then keep the maximum value whose count is exactly one. Done naively with a
nested loop this is O(n^2) time and O(1) extra space. It works but rescans the array
repeatedly, which is unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Count every value's frequency in one pass. Because values are bounded by 0..1000 I can
use a fixed int[1001] frequency array (a hash map also works). Then I sweep frequencies
once and track the largest index whose count is exactly one. This is O(n + V) time and
O(V) space where V is the value range. Iterating the bounded array from high to low and
returning the first count==1 is an equally clean variant.
*/

class LargestUniqueNumber {
    public int largestUniqueNumber(int[] nums) {
        // Values are bounded by 0..1000, so a fixed-size frequency array is enough.
        int[] freq = new int[1001];
        for (int n : nums) freq[n]++;        // count occurrences in one pass

        // Scan from the largest possible value downward; first count==1 is the answer.
        for (int v = 1000; v >= 0; v--) {
            if (freq[v] == 1) return v;       // largest value occurring exactly once
        }
        return -1;                            // no unique value found
    }

    public static void main(String[] args) {
        LargestUniqueNumber sol = new LargestUniqueNumber();
        System.out.println(sol.largestUniqueNumber(new int[]{5, 7, 3, 9, 4, 9, 8, 3, 1})); // 8
        System.out.println(sol.largestUniqueNumber(new int[]{9, 9, 8, 8}));                 // -1
    }
}

/* COMPLEXITY: Time O(n + V), Space O(V) with V = 1001.  TIPS/GOTCHAS: "Exactly once" not
   "appears" — values seen 2+ times are excluded; return -1 when nothing is unique. */
