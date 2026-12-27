/*
Problem 14: Ternary Expression Parser  [Stack | Medium]
LeetCode: 439 - https://leetcode.com/problems/ternary-expression-parser/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string `expression` representing arbitrarily nested ternary expressions, evaluate
it and return the result. You may assume the expression is always valid and conforms to the
grammar: the conditional groups right-to-left (right-associative). Each digit is single
('0'-'9'); the condition is always either 'T' (true) or 'F' (false); the result of the
expression is always a single digit '0'-'9', or 'T'/'F'. The form is `condition?then:else`.

Constraints: 5 <= expression.length <= 1e4; expression consists of digits, 'T', 'F', '?',
and ':'; it is a valid right-associative ternary expression.

Example:
  Input:  expression = "T?2:3"
  Output: "2"
  Another: "F?1:T?4:5" -> "4"   (right-associative: F?1:(T?4:5) -> T?4:5 -> 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive recursive-descent parser splits the string at the top-level '?' and ':' by scanning
and tracking nesting depth to find the matching ':', then recurses on the chosen branch.
Finding the matching ':' requires a depth scan that can be O(n) per level, and recursion
depth can be O(n), giving up to O(n^2) and extra parsing bookkeeping for the delimiter
matching. Correct but heavier than needed.

--- OPTIMAL (how I'd explain it in an interview) ---
Because ternary is right-associative, scan the string RIGHT to LEFT using a stack of
characters. For each char: if the previous (already-pushed) char is a '?', then the current
char is a condition 'T'/'F' -> pop the '?', pop the 'then' value, pop the ':', pop the
'else' value, and push back the chosen branch based on the condition. Otherwise just push
the char. At the end the stack holds exactly the single-character answer. One O(n) pass.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class TernaryExpressionParser {
    public String parseTernary(String expression) {
        Deque<Character> stack = new ArrayDeque<>();
        // Scan right to left to honor right-associativity.
        for (int i = expression.length() - 1; i >= 0; i--) {
            char c = expression.charAt(i);
            // If the top of the stack is '?', then c is a condition (T/F) and we can resolve.
            if (!stack.isEmpty() && stack.peek() == '?') {
                stack.pop();              // remove '?'
                char thenVal = stack.pop(); // value if condition is true
                stack.pop();              // remove ':'
                char elseVal = stack.pop(); // value if condition is false
                // Push the chosen branch back so it can serve as a value to an outer ternary.
                stack.push(c == 'T' ? thenVal : elseVal);
            } else {
                stack.push(c);            // digit, ':', '?', or value; just stash it
            }
        }
        return String.valueOf(stack.peek()); // single remaining char is the answer
    }

    public static void main(String[] args) {
        TernaryExpressionParser sol = new TernaryExpressionParser();
        System.out.println(sol.parseTernary("T?2:3"));       // 2
        System.out.println(sol.parseTernary("F?1:T?4:5"));   // 4
        System.out.println(sol.parseTernary("T?T?F:5:3"));   // F
    }
}

/* COMPLEXITY: Time O(n) (single right-to-left pass), Space O(n) for the stack.
   TIPS/GOTCHAS: Scan RIGHT to LEFT because ternary is right-associative. Resolve eagerly when the
   stack top is '?': the current char is the condition, then pop then/':'/else and push the winner. */
