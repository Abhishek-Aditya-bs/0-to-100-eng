/*
Problem 03: Minimum Number of One Bit Operations to Make Integers Zero  [Math & Geometry | Hard]
LeetCode: 1611 - https://leetcode.com/problems/minimum-one-bit-operations-to-make-integers-zero/

--- PROBLEM STATEMENT ---
Given an integer n, transform it into 0 using the minimum number of these operations:
  1. Flip the rightmost (0th) bit of n's binary representation.
  2. Flip the i-th bit, but ONLY if the (i-1)-th bit is 1 and bits (i-2)..0 are all 0.
Return the minimum number of operations.

Constraints:
  0 <= n <= 10^9

Example:
  Input:  n = 6        (binary "110")
  Output: 4
  Explanation: "110" -> "010" -> "011" -> "001" -> "000".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat each reachable integer as a graph node and the two allowed flips as edges, then
BFS from n until we reach 0, returning the level. Each state has at most O(log n)
outgoing moves, but the reachable state space is huge (values up to ~2^30), so BFS
blows up in both time and memory. It works for tiny n only and gives no insight.

--- OPTIMAL (how I'd explain it in an interview) ---
The allowed operations are exactly the transitions of a Gray code: each move flips one
bit and the constraint mirrors how Gray-code neighbours differ. So n, read as a Gray
code, is the K-th value in the Gray sequence, and reaching 0 takes exactly K moves --
i.e. the answer is the binary number whose Gray code equals n. Converting a Gray code
to its binary rank is the standard prefix-XOR: ans ^= n while right-shifting n. This
runs in O(log n) with O(1) space and avoids the fragile recursive 2^k-1 derivation.
*/

class MinimumNumberOfOneBitOperationsToMakeIntegersZero {

    public int minimumOneBitOperations(int n) {
        // n is a Gray code; we want its binary index (the rank in the Gray sequence).
        // Gray -> binary: each binary bit is the XOR of all Gray bits at or above it,
        // which we accumulate by XOR-ing successive right shifts of n.
        int ans = 0;
        while (n != 0) {
            ans ^= n;   // fold in the current (shifted) Gray bits
            n >>= 1;    // move to the next more-significant prefix
        }
        return ans;
    }

    public static void main(String[] args) {
        MinimumNumberOfOneBitOperationsToMakeIntegersZero s =
                new MinimumNumberOfOneBitOperationsToMakeIntegersZero();
        System.out.println(s.minimumOneBitOperations(0)); // 0
        System.out.println(s.minimumOneBitOperations(3)); // 2
        System.out.println(s.minimumOneBitOperations(6)); // 4
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: The whole problem collapses to "convert Gray code n to binary". n <= 10^9
   fits in int with this shift form (no (1<<k)-1 intermediate that could overflow). */
