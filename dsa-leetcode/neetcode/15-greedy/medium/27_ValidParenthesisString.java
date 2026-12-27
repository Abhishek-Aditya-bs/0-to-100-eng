/*
Problem 27: Valid Parenthesis String  [Greedy | Medium]
LeetCode: 678 - https://leetcode.com/problems/valid-parenthesis-string/

--- PROBLEM STATEMENT ---
Given a string s containing only '(', ')' and '*', return true if s is valid. The '*' can be
treated as a single '(', a single ')', or an empty string "". A string is valid if every left
parenthesis has a matching right parenthesis, every right parenthesis has a matching left
parenthesis, and matching pairs are properly nested.

Constraints: 1 <= s.length <= 100; s[i] is '(', ')' or '*'.

Example:
  Input:  s = "(*))"
  Output: true   (treat '*' as '(' to balance, or as empty -> "()" + ")" ... here '*'='(' gives "(())")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is recursion/backtracking: at each '*' branch into three choices ('(' , ')', empty)
and recurse, returning true if any branch yields a balanced string. With up to 100 characters and
three branches per '*', this is exponential O(3^n) in the worst case. Memoizing on (index, openCount)
brings it to O(n^2) DP, which is acceptable but heavier than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Track the range of possible open-paren counts with two counters: lo (minimum possible open count,
treating '*' as ')') and hi (maximum possible open count, treating '*' as '('). For '(' increment
both; for ')' decrement both; for '*' decrement lo and increment hi. Clamp lo at 0 (we can never
have negative open). If hi ever goes negative, there are too many ')' that can't be matched -
return false immediately. At the end the string is valid iff lo == 0 (some interpretation closes
all parens exactly). This greedy interval-tracking is a single O(n) pass, O(1) space.
*/

class ValidParenthesisString {
    public boolean checkValidString(String s) {
        int lo = 0;                                  // min possible unmatched '(' so far
        int hi = 0;                                  // max possible unmatched '(' so far
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') {
                lo++;
                hi++;
            } else if (c == ')') {
                lo--;
                hi--;
            } else {                                 // '*' could be '(', ')', or empty
                lo--;                                // treat as ')'
                hi++;                                // treat as '('
            }
            if (hi < 0) return false;                // too many ')' even using all '*' as '('
            if (lo < 0) lo = 0;                      // can't have negative open; clamp
        }
        return lo == 0;                              // some interpretation balances exactly
    }

    public static void main(String[] args) {
        ValidParenthesisString s = new ValidParenthesisString();
        System.out.println(s.checkValidString("()"));    // true
        System.out.println(s.checkValidString("(*)"));   // true
        System.out.println(s.checkValidString("(*))"));  // true
        System.out.println(s.checkValidString(")("));    // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Clamp lo at 0 (negative open is impossible), but let hi go negative to detect
   unfixable surplus ')'. Valid iff lo == 0 at the end. */
