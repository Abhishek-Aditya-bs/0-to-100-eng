/*
Problem 49: Divide Array Into Equal Pairs  [Arrays & Hashing | Easy]
LeetCode: 2206 - https://leetcode.com/problems/divide-array-into-equal-pairs/

--- PROBLEM STATEMENT ---
You are given an integer array nums consisting of 2*n integers. Decide whether you
can divide nums into n pairs such that each element belongs to exactly one pair and
the two elements of every pair are equal. Return true if possible, else false.

Constraints:
- nums.length == 2 * n
- 1 <= n <= 500
- 1 <= nums[i] <= 500

Example:
  Input:  nums = [3, 2, 3, 2, 2, 2]
  Output: true
  (pairs (3,3), (2,2), (2,2))

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive matching idea: repeatedly take the first unmatched element, scan the rest
of the array to find an equal partner, mark both as used, and continue until
everything is matched or some element has no partner. This nested scanning is
O(n^2) time. It works but ignores the simple counting structure of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Pairing equal elements is possible iff EVERY distinct value appears an even number
of times. Since values are bounded (1..500), I tally counts in a fixed-size array
(or hash map) in one pass, then check that no count is odd. If any count is odd
that leftover element has no partner, so return false; otherwise true. This is
O(n) time and O(1) extra space (bounded value range).
*/

class DivideArrayIntoEqualPairs {

    static boolean divideArray(int[] nums) {
        // Values are 1..500, so a fixed count array suffices.
        int[] count = new int[501];
        for (int v : nums) {
            count[v]++; // tally occurrences of each value
        }
        for (int c : count) {
            // Any value with an odd count leaves one element unpaired.
            if (c % 2 != 0) {
                return false;
            }
        }
        return true; // every value appears an even number of times -> all pairable
    }

    public static void main(String[] args) {
        System.out.println(divideArray(new int[]{3, 2, 3, 2, 2, 2})); // true
        System.out.println(divideArray(new int[]{1, 2, 3, 4}));       // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (bounded value range, fixed 501-size array).
   TIPS/GOTCHAS: The condition is "all frequencies even"; a HashMap works if values are unbounded. */
