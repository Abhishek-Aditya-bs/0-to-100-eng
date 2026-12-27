/*
Problem 04: Bitwise XOR of All Pairings  [Bit Manipulation | Medium]
LeetCode: 2425 - https://leetcode.com/problems/bitwise-xor-of-all-pairings/

--- PROBLEM STATEMENT ---
You are given two 0-indexed arrays nums1 and nums2, consisting of non-negative integers.
There exists another array nums3, which contains the bitwise XOR of all pairings of integers
between nums1 and nums2 (every integer in nums1 is paired with every integer in nums2 exactly
once). Return the bitwise XOR of all integers in nums3.

Constraints:
  1 <= nums1.length, nums2.length <= 10^5
  0 <= nums1[i], nums2[j] <= 10^9

Example:
  Input:  nums1 = [2,1,3], nums2 = [10,2,5,0]
  Output: 13
  (nums3 = [8,0,7,2,11,3,4,1,9,1,6,3], XOR of all = 13)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every pairing nums1[i] ^ nums2[j], building the full nums3 of size n*m, then XOR all
of them into a single accumulator. This is O(n*m) time and (if you materialize nums3) O(n*m)
space. With both arrays up to 1e5 that is up to 1e10 operations, far too slow. We need a
counting argument to avoid enumerating pairs.

--- OPTIMAL (how I'd explain it in an interview) ---
Each element of nums1 is XOR'd once with every element of nums2, so it appears exactly
m = nums2.length times in nums3; likewise each nums2 element appears n = nums1.length times.
Since x ^ x = 0, a value contributes only if it appears an ODD number of times. Therefore
nums1's elements survive only when m is odd, and nums2's elements survive only when n is odd.
So XOR all of nums1 iff nums2.length is odd, and XOR all of nums2 iff nums1.length is odd.
O(n + m) time, O(1) space.
*/

class BitwiseXOROfAllPairings {
    public int xorAllNums(int[] nums1, int[] nums2) {
        int ans = 0;
        // Each nums1 element appears nums2.length times -> survives only if that count is odd.
        if ((nums2.length & 1) == 1) {
            for (int v : nums1) ans ^= v;
        }
        // Each nums2 element appears nums1.length times -> survives only if that count is odd.
        if ((nums1.length & 1) == 1) {
            for (int v : nums2) ans ^= v;
        }
        return ans;
    }

    public static void main(String[] args) {
        BitwiseXOROfAllPairings s = new BitwiseXOROfAllPairings();
        System.out.println(s.xorAllNums(new int[]{2,1,3}, new int[]{10,2,5,0})); // 13
        System.out.println(s.xorAllNums(new int[]{1,2}, new int[]{3,4}));         // 0
    }
}

/* COMPLEXITY: Time O(n + m), Space O(1).
   TIPS/GOTCHAS: Parity is the whole trick - if both lengths are even, every value cancels and
   the answer is 0. Note the cross dependency: nums1 survives based on nums2's length parity. */
