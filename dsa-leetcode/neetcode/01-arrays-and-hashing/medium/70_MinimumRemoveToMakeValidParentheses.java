/*
Problem 70: Minimum Remove to Make Valid Parentheses  [Arrays & Hashing | Medium]
LeetCode: 1249 - https://leetcode.com/problems/minimum-remove-to-make-valid-parentheses/

--- PROBLEM STATEMENT ---
Given a string s of '(' , ')' and lowercase English letters, remove the MINIMUM number of
parentheses ( '(' or ')' , in any positions ) so that the resulting string is valid and return
ANY such result. A string is valid if it is empty, contains only lowercase letters, or can be
written as AB or (A) where A and B are valid strings.
Constraints: 1 <= s.length <= 10^5; s consists of '(' , ')' and lowercase English letters.

Worked example:
    Input:  s = "lee(t(c)o)de)"
    Output: "lee(t(c)o)de"   (removed the unmatched ')' near the end; "lee(t(co)de)" also valid)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try removing every subset of parenthesis positions, and for each candidate check validity with a
counter, keeping the result that removes the fewest while being valid. The subset space is
exponential (2^p where p is the number of parentheses), so it is infeasible for long strings. We
should instead identify exactly which parentheses are unmatched in a single scan.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single left-to-right pass with a stack of indices of '('. On '(' push its index; on ')' pop a
matching '(' if the stack is non-empty, otherwise this ')' is unmatched so mark it for removal. Any
indices left on the stack at the end are unmatched '(' to remove. Build the answer skipping every
marked index. This removes the minimum number of invalid parentheses in O(n).
*/

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

class MinimumRemoveToMakeValidParentheses {

    public String minRemoveToMakeValid(String s) {
        Set<Integer> toRemove = new HashSet<>(); // indices we will drop
        Deque<Integer> openIdx = new ArrayDeque<>(); // indices of unmatched '('

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') {
                openIdx.push(i);                 // tentatively open
            } else if (c == ')') {
                if (!openIdx.isEmpty()) {
                    openIdx.pop();               // matched with a pending '('
                } else {
                    toRemove.add(i);             // unmatched ')' -> remove
                }
            }
        }
        // any '(' still pending never got closed -> remove them
        while (!openIdx.isEmpty()) toRemove.add(openIdx.pop());

        // rebuild the string skipping removed indices
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            if (!toRemove.contains(i)) sb.append(s.charAt(i));
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        MinimumRemoveToMakeValidParentheses s = new MinimumRemoveToMakeValidParentheses();
        System.out.println(s.minRemoveToMakeValid("lee(t(c)o)de)")); // lee(t(c)o)de
        System.out.println(s.minRemoveToMakeValid("a)b(c)d"));       // ab(c)d
        System.out.println(s.minRemoveToMakeValid("))(("));          // (empty)
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack and the removal set.
   TIPS/GOTCHAS: Two sources of invalid parens: ')' with no open before it, and '(' never closed
   (left on the stack). Letters are never removed. The stack holds INDICES, not characters. */
