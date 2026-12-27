/*
Problem 05: Two Sum II Input Array Is Sorted  [Two Pointers | Medium]
LeetCode: 167 - https://leetcode.com/problems/two-sum-ii-input-array-is-sorted/

--- PROBLEM STATEMENT ---
Given a 1-indexed array numbers sorted in non-decreasing order, find two numbers that
add up to a specific target. Return their 1-based indices [index1, index2] with
index1 < index2. There is exactly one solution; each element may be used once. You
must use only O(1) extra space.

Constraints:
  2 <= numbers.length <= 3 * 10^4
  -1000 <= numbers[i], target <= 1000
  numbers is sorted non-decreasing; exactly one valid answer exists

Example:
  Input:  numbers = [2,7,11,15], target = 9
  Output: [1,2]  (2 + 7 = 9)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Check every pair (i, j) and test whether their sum equals target. That is O(n^2) time
and O(1) space. A hash map keyed by complement reduces it to O(n) time but needs O(n)
extra space, which violates the explicit O(1) space requirement of this variant.

--- OPTIMAL (how I'd explain it in an interview) ---
Exploit the sorted order with two pointers at the ends. If the pair sum is too small,
the only way to grow it is to advance the left pointer; if too large, retreat the right
pointer. Each move strictly narrows the search and never skips the answer, so we find
the unique pair in one pass with O(1) space. Convert the 0-based indices to 1-based on
return.
*/

import java.util.Arrays;

class TwoSumIIInputArrayIsSorted {

    public int[] twoSum(int[] numbers, int target) {
        int lo = 0, hi = numbers.length - 1; // pointers at both ends of sorted array
        while (lo < hi) {
            int sum = numbers[lo] + numbers[hi];
            if (sum == target) {
                return new int[]{lo + 1, hi + 1}; // convert to 1-based indices
            } else if (sum < target) {
                lo++; // need a bigger sum -> move left pointer up
            } else {
                hi--; // need a smaller sum -> move right pointer down
            }
        }
        return new int[]{-1, -1}; // problem guarantees a solution; unreachable
    }

    public static void main(String[] args) {
        TwoSumIIInputArrayIsSorted sol = new TwoSumIIInputArrayIsSorted();
        System.out.println(Arrays.toString(sol.twoSum(new int[]{2, 7, 11, 15}, 9)));   // [1, 2]
        System.out.println(Arrays.toString(sol.twoSum(new int[]{2, 3, 4}, 6)));        // [1, 3]
        System.out.println(Arrays.toString(sol.twoSum(new int[]{-1, 0}, -1)));         // [1, 2]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Indices are 1-based on output. The sorted property is what makes the
   two-pointer move decisions valid; do NOT sort if asked for original indices (use a map). */
