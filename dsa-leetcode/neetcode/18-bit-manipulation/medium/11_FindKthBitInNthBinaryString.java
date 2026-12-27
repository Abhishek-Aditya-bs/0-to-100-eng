/*
Problem 11: Find Kth Bit in Nth Binary String  [Bit Manipulation | Medium]
LeetCode: 1545 - https://leetcode.com/problems/find-kth-bit-in-nth-binary-string/

--- PROBLEM STATEMENT ---
Given two positive integers n and k, the binary string Sn is built as:
  S1 = "0"
  Si = Si-1 + "1" + reverse(invert(Si-1))   for i > 1
where invert flips every bit (0<->1) and reverse reverses the string.
Examples: S1="0", S2="011", S3="0111001", S4="011100110110001".
Return the k-th bit (1-indexed) of Sn as a char.
Constraints: 1 <= n <= 20, 1 <= k <= 2^n - 1.
Example: n = 4, k = 11 -> S4 = "011100110110001", 11th char = "1".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Literally build the string Sn by iterating from S1 up to Sn, each step concatenating
the previous string, a "1", and the reverse-inverted previous string. Then index k-1.
Sn has length 2^n - 1, so for n=20 that's ~1 million chars: O(2^n) time and space.
Doable for these constraints but wasteful — we only need one character.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the recursive self-similar structure. Length of Sn is L = 2^n - 1, with the middle
position mid = 2^(n-1). If k == mid the bit is always '1'. If k < mid, the prefix equals
Sn-1, so recurse on (n-1, k). If k > mid, that position mirrors an inverted-reversed copy
of the first half: the mirrored index is L - k + 1, and the answer is the inverse of the
bit there. This shrinks n by 1 each step: O(n) time, O(n) stack. No string is ever built.
*/

class FindKthBitInNthBinaryString {

    public char findKthBit(int n, int k) {
        // Base case: S1 = "0".
        if (n == 1) return '0';

        // Length of Sn = 2^n - 1; middle position (1-indexed) = 2^(n-1).
        int len = (1 << n) - 1;
        int mid = (len + 1) / 2; // == 2^(n-1)

        if (k == mid) {
            // The inserted middle bit is always '1'.
            return '1';
        } else if (k < mid) {
            // First half is exactly Sn-1, so recurse unchanged.
            return findKthBit(n - 1, k);
        } else {
            // Second half = reverse(invert(Sn-1)). Find the mirrored index in the
            // first half, then invert that bit.
            int mirrored = len - k + 1;       // position in Sn-1 region
            char c = findKthBit(n - 1, mirrored);
            return c == '0' ? '1' : '0';      // invert
        }
    }

    public static void main(String[] args) {
        FindKthBitInNthBinaryString s = new FindKthBitInNthBinaryString();
        System.out.println(s.findKthBit(3, 1));  // expected 0  (S3 = 0111001)
        System.out.println(s.findKthBit(4, 11)); // expected 1  (S4 = 011100110110001)
    }
}

/* COMPLEXITY: Time O(n), Space O(n) recursion depth.
   TIPS/GOTCHAS: k is 1-indexed; middle bit is always '1'; only the right half needs inversion. */
