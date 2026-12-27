/*
Problem 28: Check if a Parentheses String Can Be Valid  [Greedy | Medium]
LeetCode: 2116 - https://leetcode.com/problems/check-if-a-parentheses-string-can-be-valid/

--- PROBLEM STATEMENT ---
A parentheses string is valid if: (1) it is empty, or (2) it can be written as AB where A and B
are valid, or (3) it can be written as (A) where A is valid. You are given a string s of '(' and
')' and a binary string locked of the same length. If locked[i] == '1', s[i] cannot be changed;
if locked[i] == '0', s[i] can be changed to either '(' or ')'. Return true if s can be made valid.

Constraints: 1 <= s.length == locked.length <= 10^5; s[i] is '(' or ')'; locked[i] is '0' or '1'.

Example:
  Input:  s = "))()))", locked = "010100"
  Output: true

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every assignment of '(' or ')' to each unlocked position and check
whether any resulting string is a valid balanced parentheses string. With up to 10^5 unlocked
positions, that's 2^k combinations - exponential and hopeless. A DP over (index, balance) would be
O(n^2), still too heavy and unnecessary given a slicker greedy exists.

--- OPTIMAL (how I'd explain it in an interview) ---
Odd length can never be balanced, so return false immediately. Otherwise do two greedy passes
treating unlocked characters as flexible. Left-to-right: ensure we can always have enough open
parens - count locked '(' as forced open, treat unlocked as a potential open; if the count of
forced-close exceeds available opens at any point, fail. Symmetrically right-to-left ensure enough
close parens. Concretely, in the forward pass track 'open' = locked '(' plus unlocked (treated as
'('); each locked ')' consumes one; if it ever goes negative, return false. The mirror pass checks
the reverse. If both passes survive, the string is fixable. Two O(n) passes, O(1) space.
*/

class CheckIfAParenthesesStringCanBeValid {
    public boolean canBeValid(String s, String locked) {
        int n = s.length();
        if (n % 2 != 0) return false;                // odd length can never balance

        // Forward pass: ensure there are never more forced ')' than openable '(' so far.
        int open = 0;                                // locked '(' + flexible (unlocked) chars
        for (int i = 0; i < n; i++) {
            if (locked.charAt(i) == '0' || s.charAt(i) == '(') open++; // can act as '('
            else open--;                             // locked ')' consumes an open
            if (open < 0) return false;              // surplus forced ')' early
        }

        // Backward pass: ensure there are never more forced '(' than closeable ')' from the right.
        int close = 0;                               // locked ')' + flexible chars
        for (int i = n - 1; i >= 0; i--) {
            if (locked.charAt(i) == '0' || s.charAt(i) == ')') close++; // can act as ')'
            else close--;                            // locked '(' consumes a close
            if (close < 0) return false;             // surplus forced '(' late
        }
        return true;                                 // both directions satisfiable
    }

    public static void main(String[] args) {
        CheckIfAParenthesesStringCanBeValid s = new CheckIfAParenthesesStringCanBeValid();
        System.out.println(s.canBeValid("))()))", "010100")); // true
        System.out.println(s.canBeValid("()()", "0000"));     // true
        System.out.println(s.canBeValid(")", "0"));           // false (odd length)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Odd length is an instant false. Two mirrored greedy passes: forward checks no
   excess forced ')', backward checks no excess forced '('. Unlocked chars are always flexible. */
