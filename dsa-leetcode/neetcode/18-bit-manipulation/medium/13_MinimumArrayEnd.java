/*
Problem 13: Minimum Array End  [Bit Manipulation | Medium]
LeetCode: 3133 - https://leetcode.com/problems/minimum-array-end/

--- PROBLEM STATEMENT ---
Given integers n and x, construct an array nums of n positive integers that is strictly
increasing (nums[i+1] > nums[i]) and whose bitwise AND of ALL elements equals x.
Return the minimum possible value of nums[n-1] (the last / largest element).
Constraints: 1 <= n, x <= 10^8.
Example: n = 3, x = 4 -> Output 6  (nums = [4,5,6], 4 & 5 & 6 = 4).
Example: n = 2, x = 7 -> Output 15 (nums = [7,15]).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Every element must keep all set bits of x (since AND must stay x), so the smallest valid
array starts at x and increases. You could iterate candidate values above x, greedily
picking the next number that is a superset of x's bits, until you have collected n of them,
returning the n-th. Walking values one by one is roughly O(answer) which can be enormous
(answer can exceed 10^8 with n up to 10^8), so this is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Insight: the n smallest supersets of x's bits are formed by taking the binary numbers
0,1,...,n-1 and "scattering" their bits into the ZERO-bit positions of x (x's set bits are
fixed on). The last element corresponds to v = n-1: we distribute the bits of (n-1) into the
gaps of x. Start with ans = x; walk the bits of (n-1) from low to high, and for each, find
the next zero-bit slot in ans and place that bit there. Equivalently scan bit positions: if a
position is a 0 in ans, consume the next bit of k=(n-1). O(number of bits) ~ O(log). Use long.
*/

class MinimumArrayEnd {

    public long minEnd(int n, int x) {
        long ans = x;       // all set bits of x are mandatory in every element
        long k = n - 1;     // we scatter the binary of (n-1) into x's zero slots

        // Walk bit positions of the result. Whenever ans has a 0 at position i,
        // it is a free slot: drop the next-lowest remaining bit of k into it.
        int i = 0;
        while (k > 0) {
            // If bit i of ans is 0, this is an available slot.
            if ((ans & (1L << i)) == 0) {
                // Place the lowest remaining bit of k into slot i.
                if ((k & 1L) == 1L) {
                    ans |= (1L << i);
                }
                k >>= 1; // consumed one bit of k
            }
            i++;
        }
        return ans;
    }

    public static void main(String[] args) {
        MinimumArrayEnd s = new MinimumArrayEnd();
        System.out.println(s.minEnd(3, 4)); // expected 6
        System.out.println(s.minEnd(2, 7)); // expected 15
    }
}

/* COMPLEXITY: Time O(log n + log x) ~ O(64), Space O(1).
   TIPS/GOTCHAS: Use long — result can overflow int. We scatter (n-1), not n. Only x's ZERO
   bits are writable slots; x's set bits stay fixed so the AND is preserved. */
