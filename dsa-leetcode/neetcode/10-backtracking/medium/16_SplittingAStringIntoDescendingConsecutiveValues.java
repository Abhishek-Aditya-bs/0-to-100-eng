/*
Problem 16: Splitting a String Into Descending Consecutive Values  [Backtracking | Medium]
LeetCode: 1849 - https://leetcode.com/problems/splitting-a-string-into-descending-consecutive-values/

--- PROBLEM STATEMENT ---
You are given a string s that consists of only digits. Check if we can split s
into two or more non-empty substrings such that the numerical values of the
substrings are in DESCENDING order and every two ADJACENT substrings have a
numerical difference of exactly 1. Leading zeros are allowed in a substring (the
value is still its numeric value, e.g. "0090" is 90). Return true if it is
possible, otherwise false.

Constraints:
- 1 <= s.length <= 20
- s consists of only digits.

Example:
  Input:  s = "1234"
  Output: false
  Explanation: No valid split exists (e.g. "1","2","3","4" is ascending, not desc by 1).
  Another: s = "050043" -> true via [5, 4, 3] = "05","004","3".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute-force concept is to try every possible position for the first cut to
form the first value, then for the remainder try every possible second value,
and so on, checking the descending-by-one constraint at each step. Without
structure this explores 2^(n-1) cut combinations and validates each, which is
exponential. The values can be up to 20 digits, so they exceed long and must be
compared as numbers (long is enough for a single segment up to 18-19 digits, but
adjacency lets us avoid huge values).

--- OPTIMAL (how I'd explain it in an interview) ---
Fix the first value by trying every prefix length; for each choice, recurse
through the rest of the string requiring each next segment to equal (previous - 1).
This is backtracking with a strong constraint: once the first value is chosen,
each subsequent value is essentially determined to be prev-1, so we just check
whether the next characters can form exactly that number (handling leading zeros
by comparing parsed long values). We succeed if we consume the entire string with
at least two segments. Use long for segment values to stay within 64 bits; since
adjacent values differ by 1 the chain length is bounded.
*/

class SplittingAStringIntoDescendingConsecutiveValues {

    public boolean splitString(String s) {
        // Try every prefix as the FIRST value; require at least one more segment after it
        for (int i = 0; i < s.length() - 1; i++) {
            long first = Long.parseLong(s.substring(0, i + 1));
            if (dfs(s, i + 1, first)) return true;
        }
        return false;
    }

    // start = next index to parse, prev = value of the previous segment
    private boolean dfs(String s, int start, long prev) {
        // Base case: consumed the whole string after at least two segments
        if (start == s.length()) return true;

        long need = prev - 1; // the next segment MUST equal prev - 1
        long cur = 0;
        for (int end = start; end < s.length(); end++) {
            cur = cur * 10 + (s.charAt(end) - '0'); // build candidate value digit by digit
            if (cur == need) {
                // matched the required next value -> continue with it as new prev
                if (dfs(s, end + 1, need)) return true;
            }
            if (cur > need) break; // overshoot (also guards against huge values) -> no use extending
        }
        return false;
    }

    public static void main(String[] args) {
        SplittingAStringIntoDescendingConsecutiveValues sol =
            new SplittingAStringIntoDescendingConsecutiveValues();
        System.out.println("1234   -> " + sol.splitString("1234"));   // false
        System.out.println("050043 -> " + sol.splitString("050043")); // true (5,4,3)
        System.out.println("10009998 -> " + sol.splitString("10009998")); // true (1000,999,998)
    }
}

/* COMPLEXITY: Time O(n^2) effectively (n first-value choices, each chain validated in O(n)), Space O(n) recursion.
   TIPS/GOTCHAS: Leading zeros are allowed (parse to numeric value); once first value fixed, each next value is forced to prev-1. */
