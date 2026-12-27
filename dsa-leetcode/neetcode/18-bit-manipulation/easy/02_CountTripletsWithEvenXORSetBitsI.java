/*
Problem 02: Count Triplets with Even XOR Set Bits I  [Bit Manipulation | Easy]
LeetCode: 3199 - https://leetcode.com/problems/count-triplets-with-even-xor-set-bits-i/

--- PROBLEM STATEMENT ---
Given three integer arrays `a`, `b`, and `c`, return the number of triplets
(a[i], b[j], c[k]) such that the bitwise XOR of the three elements,
a[i] ^ b[j] ^ c[k], has an EVEN number of set bits (1-bits).

Constraints:
  - 1 <= a.length, b.length, c.length <= 100
  - 0 <= a[i], b[i], c[i] <= 100

Example:
  Input:  a = [1], b = [2], c = [3]
  Output: 1
  Explanation: The only triplet is (1,2,3). 1^2^3 = 0, which has 0 set bits
  (0 is even), so it is valid.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach is a triple nested loop over all i, j, k. For each
triplet compute a[i]^b[j]^c[k], call Integer.bitCount, and check if it is even.
With sizes up to 100 each that is 100^3 = 1,000,000 iterations - fine for these
constraints but O(n*m*p) in general.

--- OPTIMAL (how I'd explain it in an interview) ---
The parity (even/odd) of set bits of an XOR equals the XOR of the parities of
each operand's popcount. So a[i]^b[j]^c[k] has even set bits exactly when the
sum of the three individual popcount-parities is even. Count how many numbers in
each array have an even popcount (e0) vs odd (o0... per array). The valid combos
are: even+even+even, and the three arrangements of even+odd+odd. Multiply the
respective counts and sum -> O(n+m+p) time.
*/

class CountTripletsWithEvenXORSetBitsI {
    static long tripletCount(int[] a, int[] b, int[] c) {
        // parity[arr][p] = how many elements have popcount parity p (0=even,1=odd)
        long[] pa = parity(a), pb = parity(b), pc = parity(c);
        long ans = 0;
        // enumerate the parity choice for each array (0 or 1)
        for (int i = 0; i < 2; i++)
            for (int j = 0; j < 2; j++)
                for (int k = 0; k < 2; k++)
                    if (((i ^ j ^ k) & 1) == 0)              // combined parity even
                        ans += pa[i] * pb[j] * pc[k];        // multiply counts
        return ans;
    }

    // returns {countEvenPopcount, countOddPopcount}
    private static long[] parity(int[] arr) {
        long[] cnt = new long[2];
        for (int x : arr) cnt[Integer.bitCount(x) & 1]++;
        return cnt;
    }

    public static void main(String[] args) {
        System.out.println(tripletCount(new int[]{1}, new int[]{2}, new int[]{3})); // 1
        System.out.println(tripletCount(new int[]{0, 1}, new int[]{0, 1}, new int[]{0, 1})); // 4
    }
}

/* COMPLEXITY: Time O(n+m+p), Space O(1).
   TIPS/GOTCHAS: parity of XOR-of-popcounts == XOR of parities; use long for the
   answer since products of counts can exceed int range in the general case. */
