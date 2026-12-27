/*
Problem 01: Basic Calculator III  [Stack | Hard]
LeetCode: 772 - https://leetcode.com/problems/basic-calculator-iii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Implement a basic calculator to evaluate a simple expression string.
The expression contains non-negative integers, the operators '+', '-', '*', '/',
and parentheses '(' and ')'. Integer division truncates toward zero.
Standard operator precedence applies: '*' and '/' before '+' and '-'.
There may be spaces. The expression is always valid; values fit in 32-bit int range.
Constraints: 1 <= s.length <= 10^4. No unary minus immediately before '('.

Example:
  Input:  s = "2*(5+5*2)/3+(6/2+8)"
  Output: 21
  (5+5*2 = 15; 2*15 = 30; 30/3 = 10; 6/2+8 = 11; 10+11 = 21)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is recursive descent: parse the whole string into an AST honoring
precedence and parentheses, then evaluate the tree. Or repeatedly find the innermost
parentheses with a regex/scan, evaluate that sub-expression, splice the result back in,
and loop until no parentheses remain. Each splice rescans the string, so this is roughly
O(n^2) time and O(n) space for the rewritten strings. It's correct but clumsy and easy to
get wrong with the rescanning.

--- OPTIMAL (how I'd explain it in an interview) ---
Single left-to-right pass using an operand stack. Track the current number and the last
operator seen. When I hit an operator or the end of a chunk: if the last op was '+'/'-'
I push +num/-num; if it was '*'/'/' I pop the top and combine immediately (this enforces
precedence). For parentheses I recurse: when I see '(' I find its matching ')' and evaluate
the inside recursively to get one number, treating it as an operand. At the end I sum the
stack. This is O(n) time and O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class BasicCalculatorIII {

    private int idx; // shared cursor across the recursive parse

    public int calculate(String s) {
        idx = 0;
        return eval(s);
    }

    // Evaluates from the current idx until the matching ')' or end of string.
    private int eval(String s) {
        Deque<Integer> stack = new ArrayDeque<>();
        int num = 0;          // number currently being built
        char op = '+';        // operator that precedes `num`

        while (idx < s.length()) {
            char c = s.charAt(idx);
            idx++;

            if (Character.isDigit(c)) {
                num = num * 10 + (c - '0'); // accumulate multi-digit number
            } else if (c == '(') {
                num = eval(s);              // recurse; inner call leaves idx past matching ')'
            }

            // When we reach an operator, ')', or the end, flush `num` with `op`.
            boolean isOperator = (c == '+' || c == '-' || c == '*' || c == '/');
            if (isOperator || c == ')' || idx == s.length()) {
                switch (op) {
                    case '+': stack.push(num); break;
                    case '-': stack.push(-num); break;
                    case '*': stack.push(stack.pop() * num); break;   // precedence: combine now
                    case '/': stack.push(stack.pop() / num); break;   // truncates toward zero
                }
                num = 0;
                op = c;            // remember operator for next number
                if (c == ')') break; // finished this parenthesized group
            }
            // spaces fall through and are ignored
        }

        int result = 0;
        while (!stack.isEmpty()) result += stack.pop(); // sum remaining terms
        return result;
    }

    public static void main(String[] args) {
        BasicCalculatorIII calc = new BasicCalculatorIII();
        System.out.println(calc.calculate("2*(5+5*2)/3+(6/2+8)")); // 21
        System.out.println(new BasicCalculatorIII().calculate("6-4/2")); // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack + recursion depth.
   TIPS/GOTCHAS: The shared `idx` field is what makes recursion for '(' clean - the inner
   call advances it past the matching ')'. Flush the pending number whenever you hit an
   operator OR the end of the string, not only on operators. */
