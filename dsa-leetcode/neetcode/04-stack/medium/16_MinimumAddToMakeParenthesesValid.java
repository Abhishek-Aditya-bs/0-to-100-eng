/*
Problem 16: Minimum Add to Make Parentheses Valid  [Stack | Medium]
LeetCode: 921 - https://leetcode.com/problems/minimum-add-to-make-parentheses-valid/

--- PROBLEM STATEMENT ---
A parentheses string is valid if and only if:
  - It is the empty string, or
  - It can be written as AB (A concatenated with B), where A and B are valid, or
  - It can be written as (A), where A is valid.
Given a parentheses string s, in one move you may insert a single '(' or ')' at any
position. Return the minimum number of insertions needed to make s valid.
Constraints: 1 <= s.length <= 1000; s consists only of '(' and ')'.

Example:
  Input:  s = "())"
  Output: 1
  (Insert one '(' to get "(())", or remove view: the lone extra ')' needs one '(' partner.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would repeatedly scan the string looking for any adjacent valid pair
"()", remove it, and count what is left over after no more pairs can be removed; the
remaining unmatched characters each need one insertion. Doing this with repeated string
rebuilds is O(n^2) time. Alternatively one could try all insertion combinations, which is
exponential. Both are wasteful because matching is inherently a single linear pass.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a balance-counting / stack-of-opens problem. Walk left to right tracking how many
'(' are currently open and waiting for a match. On '(' increment the open count. On ')'
either match an open '(' (decrement) or, if none is open, record that this ')' is
unmatched and needs an inserted '(' before it. At the end, any opens still unmatched each
need an inserted ')'. The answer is unmatched-')' plus leftover-'('. A single counter
replaces an explicit stack since we only ever need its size. Time O(n), space O(1).
*/

class MinimumAddToMakeParenthesesValid {

    public int minAddToMakeValid(String s) {
        int open = 0;        // count of '(' currently waiting to be matched (acts as stack size)
        int insertions = 0;  // ')' chars that found no open '(' -> need an inserted '('

        for (char c : s.toCharArray()) {
            if (c == '(') {
                open++;                  // a new unmatched '(' is on the (implicit) stack
            } else {                     // c == ')'
                if (open > 0) {
                    open--;              // match it with an existing open '('
                } else {
                    insertions++;        // no open '(' -> this ')' is unbalanced, needs a '('
                }
            }
        }
        // Any '(' still open at the end each require one ')' to close them.
        return insertions + open;
    }

    public static void main(String[] args) {
        MinimumAddToMakeParenthesesValid sol = new MinimumAddToMakeParenthesesValid();
        System.out.println(sol.minAddToMakeValid("())"));   // 1
        System.out.println(sol.minAddToMakeValid("((("));   // 3
        System.out.println(sol.minAddToMakeValid("()"));    // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Don't let 'open' go negative on a stray ')'; instead count it as an
   insertion. Final answer = unmatched-close insertions + leftover open count. */
