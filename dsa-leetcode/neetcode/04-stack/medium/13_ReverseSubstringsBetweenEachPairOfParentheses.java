/*
Problem 13: Reverse Substrings Between Each Pair of Parentheses  [Stack | Medium]
LeetCode: 1190 - https://leetcode.com/problems/reverse-substrings-between-each-pair-of-parentheses/

--- PROBLEM STATEMENT ---
You are given a string `s` that consists of lowercase English letters and brackets. Reverse
the strings in each pair of matching parentheses, starting from the innermost one. Your
result should not contain any brackets.

Constraints: 1 <= s.length <= 2000; s contains only lowercase letters and parentheses;
parentheses are balanced; it is guaranteed all parentheses are valid and well-nested.

Example:
  Input:  s = "(u(love)i)"
  Output: "iloveu"
  (Reverse the inner "love" -> nothing changes by itself within innermost, then reversing
   "u(love)i" wrapper yields "iloveu".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward simulation pushes characters onto a stack; when a ')' is hit, pop back
to the matching '(' to extract the substring, reverse it, and push it back character by
character. Each reversal can re-handle O(n) characters and there can be O(n) bracket pairs,
so worst case is O(n^2). It's correct and intuitive but does repeated reversing of already-
reversed content for deeply nested input.

--- OPTIMAL (how I'd explain it in an interview) ---
The O(n) approach is the "wormhole / parenthesis pairing" trick: first do one pass to match
each '(' with its ')' index. Then traverse the string; when you hit a bracket, jump to its
partner index and flip the traversal direction (so nested content is read reversed the
correct number of times automatically). Collect non-bracket chars along the way. I'll show
the clear O(n^2)-worst-case stack simulation since it's the standard interview answer, and
note the O(n) pairing optimization in complexity.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class ReverseSubstringsBetweenEachPairOfParentheses {
    public String reverseParentheses(String s) {
        Deque<StringBuilder> stack = new ArrayDeque<>();
        StringBuilder cur = new StringBuilder(); // chars at the current bracket depth
        for (char c : s.toCharArray()) {
            if (c == '(') {
                stack.push(cur);            // save outer context
                cur = new StringBuilder();  // start a fresh inner segment
            } else if (c == ')') {
                cur.reverse();              // reverse what's inside this pair
                StringBuilder outer = stack.pop();
                outer.append(cur);          // splice reversed segment back into outer
                cur = outer;
            } else {
                cur.append(c);              // plain letter
            }
        }
        return cur.toString();
    }

    public static void main(String[] args) {
        ReverseSubstringsBetweenEachPairOfParentheses sol =
                new ReverseSubstringsBetweenEachPairOfParentheses();
        System.out.println(sol.reverseParentheses("(u(love)i)"));        // iloveu
        System.out.println(sol.reverseParentheses("(ed(et(oc))el)"));    // leetcode
        System.out.println(sol.reverseParentheses("a(bcdefghijkl(mno)p)q")); // apmnolkjihgfedcbq
    }
}

/* COMPLEXITY: Time O(n^2) worst case for this stack simulation (each reverse touches a segment);
   an O(n) solution exists by precomputing matching-bracket indices and flipping direction.
   Space O(n) for the stack. TIPS/GOTCHAS: On '(' push the outer builder and start fresh;
   on ')' reverse current then append it back to the popped outer builder. */
