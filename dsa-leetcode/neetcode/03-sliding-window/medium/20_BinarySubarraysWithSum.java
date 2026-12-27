/*
Problem 20: Binary Subarrays with Sum  [Sliding Window | Medium]
LeetCode: 930 - https://leetcode.com/problems/binary-subarrays-with-sum/

--- PROBLEM STATEMENT ---
Given a binary array nums and an integer goal, return the number of non-empty subarrays
with a sum equal to goal. A subarray is a contiguous part of the array.

Constraints: 1 <= nums.length <= 3e4; nums[i] is 0 or 1; 0 <= goal <= nums.length.

Example:
  Input:  nums = [1,0,1,0,1], goal = 2
  Output: 4
  Explanation: The 4 subarrays summing to 2 are [1,0,1], [1,0,1,0], [0,1,0,1], [1,0,1] (different index ranges).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every starting index and extend to the right accumulating the sum, incrementing a
counter whenever the running sum equals goal. That is O(n^2) time and O(1) space. For
n = 3e4 the ~9e8 operations are too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Counting subarrays with sum EXACTLY goal is awkward with a sliding window because shrinking
isn't uniquely determined (zeros). Trick: atMost(goal) counts subarrays with sum <= goal,
which IS a clean sliding window (non-negative values, shrink while sum > goal, and every
window adds (right-left+1) subarrays). Then exactly(goal) = atMost(goal) - atMost(goal-1).
Each atMost call is O(n), so the whole thing is O(n) time and O(1) space.
*/

class BinarySubarraysWithSum {

    public int numSubarraysWithSum(int[] nums, int goal) {
        // exactly(goal) = atMost(goal) - atMost(goal - 1)
        return atMost(nums, goal) - atMost(nums, goal - 1);
    }

    // counts subarrays whose sum is <= k
    private int atMost(int[] nums, int k) {
        if (k < 0) return 0;          // no subarray can have negative sum; guards goal-1 = -1
        int left = 0, sum = 0, count = 0;
        for (int right = 0; right < nums.length; right++) {
            sum += nums[right];       // extend window
            while (sum > k) {         // shrink until sum within bound
                sum -= nums[left];
                left++;
            }
            // all subarrays ending at `right` with start in [left..right] have sum <= k
            count += right - left + 1;
        }
        return count;
    }

    public static void main(String[] args) {
        BinarySubarraysWithSum s = new BinarySubarraysWithSum();
        System.out.println(s.numSubarraysWithSum(new int[]{1, 0, 1, 0, 1}, 2)); // 4
        System.out.println(s.numSubarraysWithSum(new int[]{0, 0, 0, 0, 0}, 0)); // 15
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The atMost(k) - atMost(k-1) decomposition is the clean way to count EXACT sums with a sliding window. Must guard k < 0 (so atMost(goal-1) works when goal == 0). Zeros are why a direct exact-sum window is tricky — atMost sidesteps it. */
