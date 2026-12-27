/*
Problem 26: Flip String to Monotone Increasing  [2-D Dynamic Programming | Medium]
LeetCode: 926 - https://leetcode.com/problems/flip-string-to-monotone-increasing/

--- PROBLEM STATEMENT ---
A binary string is monotone increasing if it consists of some number of 0s (possibly none)
followed by some number of 1s (possibly none) — i.e. once a 1 appears, no 0 may follow.
Given a binary string s, in one flip you may change a single '0' to '1' or a '1' to '0'.
Return the minimum number of flips to make s monotone increasing.

Constraints: 1 <= s.length <= 1e5; s consists only of '0' and '1'.

Example:
  Input: s = "00110"
  Output: 1
  (Flip the last '0' to '1' -> "00111", which is monotone increasing.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A monotone string is determined by a split point p: everything before p becomes 0 and
everything from p on becomes 1. For each of the n+1 split points, count flips = (# of 1s
before p) + (# of 0s at/after p). Naively recounting per split is O(n^2) time, O(1) space.
That is too slow for n up to 1e5 without prefix sums.

--- OPTIMAL (how I'd explain it in an interview) ---
Track two DP states while scanning left to right: dp0 = min flips to make the prefix all
zeros (monotone ending in 0), dp1 = min flips to make the prefix monotone ending in 1.
For each char: dp0 += (c == '1') because a 1 must be flipped to stay all-zeros; and the new
dp1 = min(old dp0, old dp1) + (c == '0') because a monotone-ending-in-1 prefix can extend
either previous state but a 0 must be flipped. The answer is min(dp0, dp1) after the scan.
This is O(n) time and O(1) space. (Equivalently: prefix count of ones + suffix scan.)
*/

class FlipStringToMonotoneIncreasing {
    public int minFlipsMonoIncr(String s) {
        int dp0 = 0; // min flips to make prefix processed so far all '0's
        int dp1 = 0; // min flips to make prefix monotone increasing ending in '1'

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // dp1 may follow either a previous all-0 prefix or a previous ...1 prefix
            int newDp1 = Math.min(dp0, dp1) + (c == '0' ? 1 : 0); // flip 0 -> 1 if needed
            dp0 = dp0 + (c == '1' ? 1 : 0);                       // flip 1 -> 0 to stay all zeros
            dp1 = newDp1;
        }
        return Math.min(dp0, dp1);
    }

    public static void main(String[] args) {
        FlipStringToMonotoneIncreasing sol = new FlipStringToMonotoneIncreasing();
        System.out.println(sol.minFlipsMonoIncr("00110"));   // 1
        System.out.println(sol.minFlipsMonoIncr("010110"));  // 2
        System.out.println(sol.minFlipsMonoIncr("00011000")); // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Compute newDp1 from the OLD dp0/dp1 before updating dp0; order of the two updates matters. */
