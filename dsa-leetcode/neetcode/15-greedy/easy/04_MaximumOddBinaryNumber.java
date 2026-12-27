/*
Problem 04: Maximum Odd Binary Number  [Greedy | Easy]
LeetCode: 2864 - https://leetcode.com/problems/maximum-odd-binary-number/

--- PROBLEM STATEMENT ---
You are given a binary string `s` that contains at least one '1'. Rearrange its bits to
form the MAXIMUM odd binary number possible (using all the bits). Return that string.
A binary number is odd iff its least-significant (rightmost) bit is '1'.
Constraints: 1 <= s.length <= 100, s consists of '0' and '1', s has at least one '1'.
Example: Input s = "0101" -> Output "1001"
(two 1s, two 0s: put one '1' at the end for oddness, the rest of the 1s lead -> "1001").

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every permutation of the characters of s, filter to those ending in '1' (odd),
convert each to its numeric value, and keep the lexicographically/numerically largest. This
is O(n! ) permutations which blows up even for moderate lengths and is completely
unnecessary. The structure of "largest odd binary" has an obvious closed form.

--- OPTIMAL (how I'd explain it in an interview) ---
To maximize a binary number you want as many 1s as far left as possible; to make it odd you
must reserve exactly one '1' for the last position. So count the ones (k) and zeros. Place
(k-1) ones at the front, then all the zeros, then the final single '1'. That greedily packs
the high-order bits with ones while satisfying the odd constraint with the cheapest possible
sacrifice (one trailing 1). Build the string in O(n). Time O(n), space O(n) for the output.
*/

class MaximumOddBinaryNumber {
    static String maximumOddBinaryNumber(String s) {
        int ones = 0;
        for (char c : s.toCharArray()) if (c == '1') ones++; // count the 1s
        int zeros = s.length() - ones;                       // rest are 0s
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ones - 1; i++) sb.append('1');   // (ones-1) leading 1s
        for (int i = 0; i < zeros; i++) sb.append('0');      // all zeros in the middle
        sb.append('1');                                      // one trailing 1 -> odd & uses last 1
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.println(maximumOddBinaryNumber("010"));  // "001"
        System.out.println(maximumOddBinaryNumber("0101")); // "1001"
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the result.
   TIPS/GOTCHAS: Reserve exactly ONE '1' for the last slot (oddness), pack the remaining
   (ones-1) at the front. The problem guarantees at least one '1', so ones-1 >= 0. */
