/*
Problem 03: Max Consecutive Ones II  [Sliding Window | Medium]
LeetCode: 487 - https://leetcode.com/problems/max-consecutive-ones-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a binary array nums, return the maximum number of consecutive 1's in the array if you can
flip at most one 0.

Constraints:
  1 <= nums.length <= 10^5
  nums[i] is either 0 or 1

Worked example:
  Input: nums = [1,0,1,1,0]
  Output: 4
  Explanation: Flip the first 0 -> [1,1,1,1,0] or the last 0 -> [1,0,1,1,1]; longest run is 4.

Follow-up: What if the input numbers come in as an infinite stream? Then you can't store the
whole array, but the sliding-window approach below already only needs the window state, so it
naturally handles a stream (track the window with left pointer + index of the last seen zero).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try flipping each individual 0 (or none). For each candidate flip position, scan outward / over
the array to measure the longest run of 1's achievable, and keep the maximum. With O(n) flip
candidates and an O(n) scan each, this is O(n^2) time, O(1) space, which is too slow for large
inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a sliding window [left, right] that is allowed to contain at most ONE zero. Expand
right, and whenever the window accumulates a second zero, advance left until only one zero
remains (i.e., past the leftmost zero in the window). The window length at each step is a valid
candidate (we'd flip its single zero). Track the maximum window length seen. Each pointer moves
forward only, giving O(n) time and O(1) space.
*/

class MaxConsecutiveOnesII {

    public int findMaxConsecutiveOnes(int[] nums) {
        int left = 0;
        int zeroCount = 0; // number of zeros currently inside the window
        int best = 0;

        for (int right = 0; right < nums.length; right++) {
            if (nums[right] == 0) {
                zeroCount++; // a new zero entered the window
            }

            // Window invalid if it holds more than one zero: shrink from the left
            // until we drop a zero and are back to at most one.
            while (zeroCount > 1) {
                if (nums[left] == 0) {
                    zeroCount--;
                }
                left++;
            }

            // Current window [left, right] has <= 1 zero -> flipping it yields all ones.
            best = Math.max(best, right - left + 1);
        }

        return best;
    }

    public static void main(String[] args) {
        MaxConsecutiveOnesII sol = new MaxConsecutiveOnesII();
        System.out.println(sol.findMaxConsecutiveOnes(new int[]{1, 0, 1, 1, 0})); // 4
        System.out.println(sol.findMaxConsecutiveOnes(new int[]{1, 0, 1, 1, 0, 1})); // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: "at most one zero" window; the answer is window length (we don't subtract the flip). Generalizes to "at most k zeros". */
