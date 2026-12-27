/*
Problem 14: Minimum Number of Flips to Make The Binary String Alternating  [Sliding Window | Medium]
LeetCode: 1888 - https://leetcode.com/problems/minimum-number-of-flips-to-make-the-binary-string-alternating/

--- PROBLEM STATEMENT ---
You are given a binary string s. You can perform two types of operations any number of
times in any order:
  Type 1: Remove the first character of s and append it to the end (a cyclic rotation).
  Type 2: Pick any character and flip it ('0'->'1' or '1'->'0').
Return the minimum number of Type-2 (flip) operations needed to make s "alternating".
A string is alternating if no two adjacent characters are equal (e.g. "0101", "1010").

Constraints: 1 <= s.length <= 1e5; s[i] is '0' or '1'.

Example:
  Input:  s = "111000"
  Output: 2
  Explanation: One rotation -> "110001"... ultimately we can reach an alternating string
  using 2 flips (e.g. flip to "101010" pattern over the best rotation).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There are exactly two target alternating patterns of length n: starting with '0'
("0101...") and starting with '1' ("1010..."). For each of the n cyclic rotations of s,
compare against both targets and count mismatches, taking the global minimum. Each
rotation/comparison is O(n), so this is O(n^2) time, O(n) space — too slow for 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
Rotations are hard, but they become easy if we double the string: s+s contains every
rotation as a length-n window. Build a "diff" array vs the pattern that starts with '0'
over the doubled string, where diff is 1 where the char mismatches the alternating
pattern at that absolute index (parity-based). Slide a window of size n: the number of
flips to match the start-with-'0' pattern is the count of 1s in the window; flips for the
start-with-'1' pattern is n minus that. Track the minimum of both across all windows.
O(n) time, O(1) extra space.
*/

class MinimumNumberOfFlipsToMakeTheBinaryStringAlternating {

    public int minFlips(String s) {
        int n = s.length();
        String doubled = s + s;          // s+s exposes all rotations as length-n windows
        int diff = 0;                    // mismatches vs "start with 0" pattern in current window
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < doubled.length(); i++) {
            // pattern char at absolute index i: even index expects '0', odd expects '1'
            char expected = (i % 2 == 0) ? '0' : '1';
            if (doubled.charAt(i) != expected) diff++;   // add entering char
            // once window exceeds size n, remove the char leaving on the left
            if (i >= n) {
                int leftIdx = i - n;
                char leftExpected = (leftIdx % 2 == 0) ? '0' : '1';
                if (doubled.charAt(leftIdx) != leftExpected) diff--;
            }
            // when window is exactly size n (indices [i-n+1 .. i]), evaluate
            if (i >= n - 1) {
                // flips to match start-with-'0' = diff; start-with-'1' = n - diff
                best = Math.min(best, Math.min(diff, n - diff));
            }
        }
        return best;
    }

    public static void main(String[] args) {
        MinimumNumberOfFlipsToMakeTheBinaryStringAlternating s =
                new MinimumNumberOfFlipsToMakeTheBinaryStringAlternating();
        System.out.println(s.minFlips("111000")); // 2
        System.out.println(s.minFlips("010"));    // 0
        System.out.println(s.minFlips("1110"));   // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the doubled string (O(1) if iterating with modulo instead).
   TIPS/GOTCHAS: The "expected" char depends on ABSOLUTE index parity in the doubled string, not window-relative position — this keeps the diff comparison consistent as the window slides. Each window's two answers are diff and n-diff. */
