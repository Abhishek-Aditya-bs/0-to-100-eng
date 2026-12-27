/*
Problem 08: Neighboring Bitwise XOR  [Bit Manipulation | Medium]
LeetCode: 2683 - https://leetcode.com/problems/neighboring-bitwise-xor/

--- PROBLEM STATEMENT ---
A 0-indexed array derived of length n is derived by computing the bitwise XOR of adjacent
values of a binary array original of length n. For each index i in [0, n-1]:
  - if i == n - 1, derived[i] = original[i] XOR original[0]   (wraps around)
  - otherwise,      derived[i] = original[i] XOR original[i+1]
Given derived, determine whether a valid binary array original (only 0s and 1s) could have
produced it. Return true if such an original exists, otherwise false.

Constraints:
  n == derived.length,  1 <= n <= 10^5
  derived[i] is either 0 or 1.

Example:
  Input:  derived = [1,1,0]
  Output: true   (original = [0,1,0] works)
  Input:  derived = [1,0]  ->  false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since original is binary, original[0] is either 0 or 1. Try both: fix original[0], then
reconstruct each subsequent original[i+1] = original[i] XOR derived[i] forward. After filling
the array, verify the wrap-around condition derived[n-1] == original[n-1] XOR original[0].
If either starting choice validates, return true. This is O(n) time but O(n) space for the
reconstructed array and does two passes - fine, but we can do better with one observation.

--- OPTIMAL (how I'd explain it in an interview) ---
XOR every element of derived together. Expanding the definition, each original[i] appears in
exactly two derived terms (once as the left operand, once as the right, including the wrap),
so every original value cancels itself out. Therefore the XOR of all derived entries must be 0
for any valid original to exist; if it is nonzero, no original works. Just return whether the
total XOR equals 0. O(n) time, O(1) space.
*/

class NeighboringBitwiseXOR {
    public boolean doesValidArrayExist(int[] derived) {
        int xor = 0;
        // Each original[i] contributes to exactly two derived terms, so it cancels in the
        // total XOR. A valid original exists iff that total is 0.
        for (int d : derived) xor ^= d;
        return xor == 0;
    }

    public static void main(String[] args) {
        NeighboringBitwiseXOR s = new NeighboringBitwiseXOR();
        System.out.println(s.doesValidArrayExist(new int[]{1,1,0})); // true
        System.out.println(s.doesValidArrayExist(new int[]{1,1}));   // true
        System.out.println(s.doesValidArrayExist(new int[]{1,0}));   // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The circular (wrap-around) definition is exactly why every original value
   appears twice and cancels - that's what makes "total XOR == 0" the necessary & sufficient test. */
