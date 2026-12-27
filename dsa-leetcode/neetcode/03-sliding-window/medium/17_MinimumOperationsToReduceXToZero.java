/*
Problem 17: Minimum Operations to Reduce X to Zero  [Sliding Window | Medium]
LeetCode: 1658 - https://leetcode.com/problems/minimum-operations-to-reduce-x-to-zero/

--- PROBLEM STATEMENT ---
You are given an integer array nums and an integer x. In one operation, you may remove
the leftmost OR the rightmost element from nums, and subtract its value from x. Return
the minimum number of operations to reduce x to exactly 0, or -1 if it is not possible.
(You must reduce x to exactly 0.)

Constraints: 1 <= nums.length <= 1e5; 1 <= nums[i] <= 1e4; 1 <= x <= 1e9.

Example:
  Input:  nums = [1,1,4,2,3], x = 5
  Output: 2
  Explanation: Remove the last two elements (3 then 2) to reduce x = 5 to 0.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Explore all ways of removing elements from the two ends (a recursion/BFS over prefix and
suffix lengths whose values sum to x), tracking the fewest removals. The state space of
(prefix length, suffix length) is O(n^2), making this O(n^2) time and space — too slow
and memory-heavy for n = 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
Removing a prefix and a suffix summing to x is equivalent to KEEPING a contiguous middle
subarray whose sum equals total - x. To minimize removals we maximize the kept subarray's
length. So the problem becomes: find the LONGEST subarray with sum == (total - x). Use a
positive-numbers sliding window: expand right adding to a running sum; while the sum
exceeds the target, shrink from the left. Whenever the sum equals the target, update the
best (longest) length. Answer is n - longest, or -1 if no such subarray exists.
*/

class MinimumOperationsToReduceXToZero {

    public int minOperations(int[] nums, int x) {
        int total = 0;
        for (int v : nums) total += v;
        int target = total - x;            // we want a kept subarray summing to this
        if (target < 0) return -1;         // even removing everything can't reach x
        if (target == 0) return nums.length; // keep nothing -> remove all n elements

        int left = 0, sum = 0, longest = -1;
        for (int right = 0; right < nums.length; right++) {
            sum += nums[right];            // grow window
            while (sum > target) {         // all positives -> shrink to reduce sum
                sum -= nums[left];
                left++;
            }
            if (sum == target) {           // found a valid kept subarray
                longest = Math.max(longest, right - left + 1);
            }
        }
        // removals = n - keptLength; -1 if no valid window
        return longest == -1 ? -1 : nums.length - longest;
    }

    public static void main(String[] args) {
        MinimumOperationsToReduceXToZero s = new MinimumOperationsToReduceXToZero();
        System.out.println(s.minOperations(new int[]{1, 1, 4, 2, 3}, 5));        // 2
        System.out.println(s.minOperations(new int[]{5, 6, 7, 8, 9}, 4));        // -1
        System.out.println(s.minOperations(new int[]{3, 2, 20, 1, 1, 3}, 10));   // 5
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The key reframe is "longest middle subarray summing to total-x". Handle target < 0 (impossible) and target == 0 (remove everything) up front. Positive values are what make the sliding window valid. */
