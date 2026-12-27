/*
Problem 23: Max Consecutive Ones III  [Sliding Window | Medium]
LeetCode: 1004 - https://leetcode.com/problems/max-consecutive-ones-iii/

--- PROBLEM STATEMENT ---
Given a binary array nums and an integer k, return the maximum number of consecutive 1's in
the array if you can flip at most k 0's.

Constraints: 1 <= nums.length <= 10^5, nums[i] is 0 or 1, 0 <= k <= nums.length.

Example:
  Input: nums = [1,1,1,0,0,0,1,1,1,1,0], k = 2
  Output: 6
  Explanation: Flip the two 0's at indices 3 and 4 -> [1,1,1,1,1,1,1,1,1,1,0], window length 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every starting index, scan to the right counting how many 0's we encounter. As long as the
count of zeros stays <= k we can keep extending (flipping those zeros). Track the longest such
run for every start. This checks O(n^2) windows giving O(n^2) time and O(1) space, too slow at
n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
This is "longest subarray containing at most k zeros". I slide a window with a left and right
pointer, counting zeros inside. I expand right; whenever the zero count exceeds k I shrink from
the left until it's <= k again. The window is always a valid candidate, so I track its max length
as right - left + 1. Each pointer moves at most n times -> O(n) time, O(1) space.
*/

class MaxConsecutiveOnesIII {

    public static int longestOnes(int[] nums, int k) {
        int left = 0, zeros = 0, best = 0;
        for (int right = 0; right < nums.length; right++) {
            if (nums[right] == 0) zeros++;          // a 0 entering the window costs one flip
            while (zeros > k) {                     // too many flips needed -> shrink
                if (nums[left] == 0) zeros--;
                left++;
            }
            best = Math.max(best, right - left + 1); // valid window length
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(longestOnes(new int[]{1, 1, 1, 0, 0, 0, 1, 1, 1, 1, 0}, 2)); // expect 6
        System.out.println(longestOnes(new int[]{0, 0, 1, 1, 0, 0, 1, 1, 1, 0, 1, 1, 0, 0, 0, 1, 1, 1, 1}, 3)); // expect 10
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: We never shrink below the best window seen, so this is the classic "at most k"
   max-length template. The window need not be fully valid every step in some variants, but here
   we keep it strictly valid. */
