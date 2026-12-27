/*
Problem 18: Minimize XOR  [Bit Manipulation | Medium]
LeetCode: 2429 - https://leetcode.com/problems/minimize-xor/

--- PROBLEM STATEMENT ---
Given two positive integers num1 and num2, return the positive integer x such that:
  - x has the SAME number of set bits as num2, and
  - x XOR num1 is minimal.
The answer x is uniquely determined.
Constraints: 1 <= num1, num2 <= 10^9.
Example: num1 = 3 (0011), num2 = 5 (0101). num2 has 2 set bits. x = 3 (0011) has 2 set bits and
  3 XOR 3 = 0 is minimal. Output 3.
Example: num1 = 1 (0001), num2 = 12 (1100). num2 has 2 set bits. Output 3 (0011), 3 XOR 1 = 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Count k = popcount(num2). Then iterate over candidate integers, pick those with exactly k set
bits, compute candidate XOR num1, and keep the minimum. The space of integers with k set bits is
huge, so enumerating all is infeasible — you'd need to bound the search, and even then it's a
lot of work. This motivates a direct greedy construction.

--- OPTIMAL (how I'd explain it in an interview) ---
To minimize x XOR num1, x should match num1's bits at the most significant positions possible
(matching a high bit zeroes it in the XOR). We have a budget of k = popcount(num2) ones to place.
Greedy: scan num1's bits from HIGH to LOW; wherever num1 has a 1 and we still have ones to spend,
set that bit in x (this cancels a high bit -> minimal XOR contribution). If ones remain after
covering all of num1's set bits, place them in the LOWEST available zero positions of num1 (low
bits add the least to the XOR). 32 bit positions -> O(1) time and space.
*/

class MinimizeXOR {

    public int minimizeXor(int num1, int num2) {
        int k = Integer.bitCount(num2); // number of set bits x must have
        int x = 0;

        // Pass 1: match num1's set bits from high to low to cancel the most significant XOR bits.
        for (int b = 31; b >= 0 && k > 0; b--) {
            if ((num1 & (1 << b)) != 0) {
                x |= (1 << b); // set this bit in x (matches num1 -> contributes 0 to XOR)
                k--;
            }
        }

        // Pass 2: if ones remain, place them in the lowest zero-bits of x (least XOR cost).
        for (int b = 0; b <= 31 && k > 0; b++) {
            if ((x & (1 << b)) == 0) {
                x |= (1 << b);
                k--;
            }
        }

        return x;
    }

    public static void main(String[] args) {
        MinimizeXOR s = new MinimizeXOR();
        System.out.println(s.minimizeXor(3, 5));  // expected 3
        System.out.println(s.minimizeXor(1, 12)); // expected 3
    }
}

/* COMPLEXITY: Time O(1) (<=32 bit positions), Space O(1).
   TIPS/GOTCHAS: x's set-bit COUNT must equal num2's, value of num2 itself is irrelevant beyond
   that count. Match high bits of num1 first; spend leftover ones on the lowest free bits. */
