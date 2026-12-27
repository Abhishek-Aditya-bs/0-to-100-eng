/*
Problem 04: Counting Bits  [Bit Manipulation | Easy]
LeetCode: 338 - https://leetcode.com/problems/counting-bits/

--- PROBLEM STATEMENT ---
Given an integer `n`, return an array `ans` of length n + 1 such that for each i
(0 <= i <= n), ans[i] is the number of set bits (1s) in the binary
representation of i.

Constraints:
  - 0 <= n <= 10^5

Example:
  Input:  n = 5
  Output: [0,1,1,2,1,2]
  Explanation: 0->0, 1->1, 2->10, 3->11, 4->100, 5->101.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every number i from 0 to n, count its set bits independently (e.g. via
Brian Kernighan or Integer.bitCount). That is O(n * 32) = O(n log maxVal). It
works but recomputes overlapping bit info from scratch for each value.

--- OPTIMAL (how I'd explain it in an interview) ---
Use dynamic programming over previously computed answers. Key recurrence:
ans[i] = ans[i >> 1] + (i & 1). Dropping the lowest bit (i >> 1) gives a smaller
already-solved number; add back 1 if the bit we dropped was set. This builds the
whole array in a single O(n) pass with O(1) work per element. (Alternative:
ans[i] = ans[i & (i-1)] + 1.)
*/

import java.util.Arrays;

class CountingBits {
    static int[] countBits(int n) {
        int[] ans = new int[n + 1];     // ans[0] = 0 by default
        for (int i = 1; i <= n; i++) {
            // bits in i = bits in i with lowest bit removed, plus that lowest bit
            ans[i] = ans[i >> 1] + (i & 1);
        }
        return ans;
    }

    public static void main(String[] args) {
        System.out.println(Arrays.toString(countBits(5))); // [0,1,1,2,1,2]
        System.out.println(Arrays.toString(countBits(2))); // [0,1,1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the output array (O(1) extra).
   TIPS/GOTCHAS: i >> 1 is the same number with its last bit shifted off; that
   subproblem is always already computed since i>>1 < i. */
