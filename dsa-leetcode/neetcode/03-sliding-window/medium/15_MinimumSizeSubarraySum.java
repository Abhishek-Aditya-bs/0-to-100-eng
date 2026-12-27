/*
Problem 15: Minimum Size Subarray Sum  [Sliding Window | Medium]
LeetCode: 209 - https://leetcode.com/problems/minimum-size-subarray-sum/

--- PROBLEM STATEMENT ---
Given an array of positive integers nums and a positive integer target, return the
minimal length of a contiguous subarray of which the sum is greater than or equal to
target. If there is no such subarray, return 0 instead.

Constraints: 1 <= target <= 1e9; 1 <= nums.length <= 1e5; 1 <= nums[i] <= 1e4.

Example:
  Input:  target = 7, nums = [2,3,1,2,4,3]
  Output: 2
  Explanation: The subarray [4,3] has the minimal length 2 with sum >= 7.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every starting index, then extend to the right accumulating the sum until it reaches
target, recording the length, then move to the next start. That is O(n^2) time and O(1)
space. (A prefix-sum + binary-search variant gives O(n log n).) The pure double loop is
too slow at n = 1e5 in the worst case.

--- OPTIMAL (how I'd explain it in an interview) ---
Because all numbers are positive, the window sum is monotonic: expanding the right grows
it, shrinking the left reduces it. Use a variable-size sliding window: extend right and
add to a running sum; whenever sum >= target, record the window length and shrink from
the left (subtracting) as far as still valid, greedily minimizing length. Each index is
added and removed once, so it is O(n) time and O(1) space.
*/

class MinimumSizeSubarraySum {

    public int minSubArrayLen(int target, int[] nums) {
        int left = 0, sum = 0;
        int best = Integer.MAX_VALUE;
        for (int right = 0; right < nums.length; right++) {
            sum += nums[right];                  // grow window to the right
            while (sum >= target) {              // window is valid -> try to shrink it
                best = Math.min(best, right - left + 1);
                sum -= nums[left];               // drop leftmost element
                left++;
            }
        }
        return best == Integer.MAX_VALUE ? 0 : best; // 0 if no valid subarray ever found
    }

    public static void main(String[] args) {
        MinimumSizeSubarraySum s = new MinimumSizeSubarraySum();
        System.out.println(s.minSubArrayLen(7, new int[]{2, 3, 1, 2, 4, 3})); // 2
        System.out.println(s.minSubArrayLen(4, new int[]{1, 4, 4}));          // 1
        System.out.println(s.minSubArrayLen(11, new int[]{1, 1, 1, 1, 1}));   // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Shrink with a while-loop (not if) so the window stays minimal. The positive-only constraint is what makes the monotonic sliding window valid; with negatives you'd need prefix sums + a deque. */
