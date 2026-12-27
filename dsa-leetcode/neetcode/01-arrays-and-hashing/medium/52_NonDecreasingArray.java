/*
Problem 52: Non Decreasing Array  [Arrays & Hashing | Medium]
LeetCode: 665 - https://leetcode.com/problems/non-decreasing-array/

--- PROBLEM STATEMENT ---
Given an integer array nums, return true if it could become non-decreasing by
modifying at most one element. An array is non-decreasing if nums[i] <= nums[i+1]
holds for every adjacent pair (1-based: for all i in 0..n-2).

Constraints:
  1 <= nums.length <= 10^4
  -10^5 <= nums[i] <= 10^5

Example:
  Input:  nums = [4, 2, 3]
  Output: true   (change 4 -> 1 (or 2) giving [1,2,3])

  Input:  nums = [4, 2, 1]
  Output: false  (needs two changes)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every index, try replacing nums[i] with every neighbor-friendly value (or
just try removing/lowering it) and re-check whether the whole array becomes
non-decreasing. With one allowed change you could even try setting each position
to its predecessor/successor and validate in O(n) each time, giving O(n^2).
That works but is unnecessary; the decision can be made in a single pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Scan adjacent pairs and count "drops" where nums[i] > nums[i+1]. If there are
two or more drops, one fix can't save it -> return false. For the single drop,
greedily decide which element to adjust: prefer lowering nums[i] down to nums[i-1]
(i.e. set nums[i+1] conceptually) so future elements stay flexible. Concretely,
when nums[i-1] <= nums[i+1] we can lower nums[i]; otherwise we must raise
nums[i+1] up to nums[i]. One pass, O(n) time, O(1) space.
*/

class NonDecreasingArray {

    public boolean checkPossibility(int[] nums) {
        int changes = 0;                       // how many modifications used so far
        for (int i = 1; i < nums.length; i++) {
            if (nums[i - 1] > nums[i]) {       // found a violation (a "drop")
                if (++changes > 1) return false; // a second fix is not allowed
                // Decide which value to modify so we keep the array flexible.
                // If the element two-back is <= the current, we can safely lower
                // nums[i-1] (no real assignment needed for the count, but doing it
                // keeps the array consistent for subsequent comparisons).
                if (i < 2 || nums[i - 2] <= nums[i]) {
                    nums[i - 1] = nums[i];     // lower the bigger left element
                } else {
                    nums[i] = nums[i - 1];     // otherwise raise the right element
                }
            }
        }
        return true;
    }

    public static void main(String[] args) {
        NonDecreasingArray sol = new NonDecreasingArray();
        System.out.println(sol.checkPossibility(new int[]{4, 2, 3})); // true
        System.out.println(sol.checkPossibility(new int[]{4, 2, 1})); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The trap is greedily choosing which side to fix; check nums[i-2] vs nums[i] to decide whether to lower the left or raise the right element. */
