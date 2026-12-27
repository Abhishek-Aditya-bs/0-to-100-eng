/*
Problem 16: Longest Nice Subarray  [Bit Manipulation | Medium]
LeetCode: 2401 - https://leetcode.com/problems/longest-nice-subarray/

--- PROBLEM STATEMENT ---
Given a 0-indexed array nums of positive integers, a subarray is "nice" if the bitwise AND of
EVERY pair of elements in distinct positions within it equals 0 (i.e. no two elements share a
set bit). Return the length of the longest nice subarray. (A subarray of length 1 is nice.)
Constraints: 1 <= nums.length <= 10^5, 1 <= nums[i] <= 10^9.
Example: nums = [1,3,8,48,10] -> Output 3.
  The subarray [3,8,48] is nice: 3 & 8 = 0, 3 & 48 = 0, 8 & 48 = 0.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every starting index, extend the subarray to the right, checking each new element against
all previously included elements to ensure pairwise AND is 0, stopping when a conflict appears.
Tracking the longest valid length gives roughly O(n^2) (the pairwise check can be folded into a
running OR, but the double loop over start/end remains). Too slow for n up to 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
"Pairwise AND is 0" means all elements in the window use DISJOINT bits, which is exactly the
condition that their bitwise OR has no overlap — i.e. element AND (OR of the rest) == 0. Use a
sliding window with a running OR mask of the window's bits. When adding nums[right]: while
(mask & nums[right]) != 0 there's a bit conflict, so shrink from the left, removing nums[left]
from the mask via XOR (safe because bits are disjoint). Then OR in nums[right] and update the
best length. Each index enters and leaves the window once: O(n) time, O(1) space.
*/

class LongestNiceSubarray {

    public int longestNiceSubarray(int[] nums) {
        int mask = 0;   // OR of all bits currently in the window (all disjoint)
        int left = 0;
        int best = 0;

        for (int right = 0; right < nums.length; right++) {
            // Shrink window while the incoming element shares any bit with the window.
            while ((mask & nums[right]) != 0) {
                mask ^= nums[left]; // remove leftmost element's bits (disjoint => XOR clears them)
                left++;
            }
            // Now nums[right] is disjoint from the window; add its bits.
            mask |= nums[right];
            best = Math.max(best, right - left + 1);
        }
        return best;
    }

    public static void main(String[] args) {
        LongestNiceSubarray s = new LongestNiceSubarray();
        System.out.println(s.longestNiceSubarray(new int[]{1, 3, 8, 48, 10})); // expected 3
        System.out.println(s.longestNiceSubarray(new int[]{3, 1, 5, 11, 13})); // expected 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Pairwise-AND-zero == disjoint bits == window OR has no overlap. Removing from
   the OR mask works only because bits are disjoint, so XOR exactly clears that element's bits. */
