/*
Problem 46: Special Array I  [Arrays & Hashing | Easy]
LeetCode: 3151 - https://leetcode.com/problems/special-array-i/

--- PROBLEM STATEMENT ---
An array is considered "special" if the parity of every pair of ADJACENT elements
differs, i.e. for every adjacent pair one element is even and the other is odd.
Given an integer array nums, return true if nums is special, otherwise false.
Note: an array of length 1 is trivially special (no adjacent pairs to check).

Constraints:
- 1 <= nums.length <= 100
- 1 <= nums[i] <= 100

Example:
  Input:  nums = [2, 1, 4]
  Output: true
  (pairs (2,1) and (1,4) each mix one even + one odd)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't really a meaningfully different "brute force" here: the property is
purely about adjacent pairs, so any correct solution must look at each adjacent
pair at least once. A naive phrasing would be to compute the parity of every
element first into a separate array and then scan that array checking neighbours,
which costs O(n) time and O(n) extra space. That extra array is unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Two numbers have the SAME parity exactly when their sum is even (or equivalently
a % 2 == b % 2). So I do a single left-to-right pass, and for each adjacent pair
I check if (nums[i] + nums[i-1]) is even; if it is, parities match and the array
is not special, so return false. If I finish the loop, return true. This is one
linear pass, O(1) extra space.
*/

class SpecialArrayI {

    static boolean isArraySpecial(int[] nums) {
        // Walk each adjacent pair starting from index 1.
        for (int i = 1; i < nums.length; i++) {
            // Same parity <=> their sum is even. If adjacent parities match, fail fast.
            if ((nums[i] + nums[i - 1]) % 2 == 0) {
                return false;
            }
        }
        // No same-parity adjacent pair found -> array is special.
        return true;
    }

    public static void main(String[] args) {
        System.out.println(isArraySpecial(new int[]{2, 1, 4})); // true
        System.out.println(isArraySpecial(new int[]{4, 3, 1, 6})); // false (3 and 1 both odd)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Single-element arrays return true. Using sum-parity avoids two separate %-checks. */
