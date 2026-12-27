/*
Problem 22: Max Consecutive Ones  [Arrays & Hashing | Easy]
LeetCode: 485 - https://leetcode.com/problems/max-consecutive-ones/

--- PROBLEM STATEMENT ---
Given a binary array `nums`, return the maximum number of consecutive 1's in the array.

Constraints:
  - 1 <= nums.length <= 10^5
  - nums[i] is either 0 or 1.

Example:
  Input:  nums = [1, 1, 0, 1, 1, 1]
  Output: 3
  Explanation: The first run of 1's has length 2 and the last has length 3, so 3 wins.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would be, for each starting index, walk forward counting 1's until you
hit a 0, record that run length, then move the start forward and repeat. You'd track the
maximum across all starts. This re-walks overlapping runs many times, giving O(n^2) time
in the worst case (a long block of 1's) with O(1) space, which is unnecessary work.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that a single left-to-right pass can track the current run length: I
keep a `current` counter that increments on each 1 and resets to 0 on each 0, and a `best`
counter that I update with the larger of itself and `current` after every step. Since each
element is visited once and updates are O(1), this is an O(n) time, O(1) space scan.
*/

class MaxConsecutiveOnes {

    public int findMaxConsecutiveOnes(int[] nums) {
        int best = 0;    // longest run of 1's seen so far
        int current = 0; // length of the run of 1's ending at the current index

        for (int n : nums) {
            if (n == 1) {
                current++;                      // extend the current run
                best = Math.max(best, current); // update the best if this run is longer
            } else {
                current = 0;                    // a 0 breaks the run, so reset
            }
        }

        return best;
    }

    public static void main(String[] args) {
        MaxConsecutiveOnes s = new MaxConsecutiveOnes();
        System.out.println(s.findMaxConsecutiveOnes(new int[]{1, 1, 0, 1, 1, 1})); // 3
        System.out.println(s.findMaxConsecutiveOnes(new int[]{1, 0, 1, 1, 0, 1})); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Update `best` right after each
   increment (not only on hitting a 0), otherwise a trailing run of 1's gets missed. */
