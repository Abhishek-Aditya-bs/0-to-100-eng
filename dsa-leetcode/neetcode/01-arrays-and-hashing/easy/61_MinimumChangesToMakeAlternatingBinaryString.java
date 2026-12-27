/*
Problem 61: Minimum Changes To Make Alternating Binary String  [Arrays & Hashing | Easy]
LeetCode: 1758 - https://leetcode.com/problems/minimum-changes-to-make-alternating-binary-string/

--- PROBLEM STATEMENT ---
You are given a string `s` consisting only of '0' and '1'. In one operation you may change
any single character to either '0' or '1'. The string is "alternating" if no two adjacent
characters are equal (e.g. "0101" or "1010"). Return the MINIMUM number of operations to
make `s` alternating.

Constraints:
- 1 <= s.length <= 10^4
- s[i] is '0' or '1'.

Example:
  Input:  s = "0100"
  Output: 1
  Explanation: Change the last '0' to '1' -> "0101", which is alternating.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There are only two possible alternating target strings of a given length: one starting with
'0' ("0101...") and one starting with '1' ("1010..."). I could explicitly build both target
strings, compare `s` to each character by character to count mismatches, and take the
smaller count. That works in O(n) but builds extra strings.

--- OPTIMAL (how I'd explain it in an interview) ---
The two targets are complements of each other, so the cost to match the '0'-starting target
plus the cost to match the '1'-starting target always sums to n. I make one pass: at each
index i, the expected char for the "starts with 0" pattern is '0' when i is even and '1'
when i is odd. I count how many positions mismatch that pattern (call it cnt). The answer is
min(cnt, n - cnt). O(n) time, O(1) space.
*/

class MinimumChangesToMakeAlternatingBinaryString {

    static int minOperations(String s) {
        int n = s.length();
        int cnt = 0; // mismatches against the pattern that starts with '0' (0,1,0,1,...)
        for (int i = 0; i < n; i++) {
            // Expected char: even index -> '0', odd index -> '1'.
            char expected = (i % 2 == 0) ? '0' : '1';
            if (s.charAt(i) != expected) cnt++;
        }
        // Matching the other ('1'-starting) pattern costs n - cnt; take the cheaper one.
        return Math.min(cnt, n - cnt);
    }

    public static void main(String[] args) {
        System.out.println(minOperations("0100"));    // 1
        System.out.println(minOperations("10"));      // 0
        System.out.println(minOperations("1111"));    // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Only two valid targets exist and they are
   complements, so cost_to_pattern1 + cost_to_pattern2 == n — count one, subtract for the other. */
