/*
Problem 02: Evaluate Reverse Polish Notation  [Stack | Medium]
LeetCode: 150 - https://leetcode.com/problems/evaluate-reverse-polish-notation/

--- PROBLEM STATEMENT ---
You are given an array of strings tokens representing an arithmetic expression in
Reverse Polish Notation (postfix). Evaluate it and return the integer result.
Valid operators are "+", "-", "*", "/". Each operand may be an integer or another
expression. Division truncates toward zero. The input is always a valid RPN
expression; no division by zero occurs; the result and intermediates fit in a 32-bit int.
Constraints: 1 <= tokens.length <= 10^4; each token is "+","-","*","/" or an integer
in range [-200, 200].

Example:
  Input:  tokens = ["2","1","+","3","*"]
  Output: 9        (computed as ((2 + 1) * 3) = 9)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to convert the postfix expression back into infix and then parse it
with operator precedence, or recursively find the last operator and split operands.
That involves repeated scanning/splitting of the token array, costing O(n^2) time in
the worst case and extra parsing complexity, while postfix is designed to avoid
precedence handling entirely.

--- OPTIMAL (how I'd explain it in an interview) ---
RPN is tailor-made for a stack. Scan tokens left to right: push every number; when
you hit an operator, pop the top two operands (the second pop is the left operand),
apply the operator, and push the result back. After processing all tokens exactly one
value remains on the stack - that is the answer. Single pass, O(n) time and O(n) space.
Watch operand order for "-" and "/" since they are not commutative.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class EvaluateReversePolishNotation {

    public int evalRPN(String[] tokens) {
        Deque<Integer> stack = new ArrayDeque<>();
        for (String t : tokens) {
            switch (t) {
                case "+": case "-": case "*": case "/":
                    int b = stack.pop();          // right operand (popped first)
                    int a = stack.pop();          // left operand
                    stack.push(apply(a, b, t));   // push the computed result back
                    break;
                default:
                    // it is a number token (may be negative)
                    stack.push(Integer.parseInt(t));
            }
        }
        return stack.pop(); // exactly one value remains: the result
    }

    private int apply(int a, int b, String op) {
        switch (op) {
            case "+": return a + b;
            case "-": return a - b;
            case "*": return a * b;
            default:  return a / b; // Java int division already truncates toward zero
        }
    }

    public static void main(String[] args) {
        EvaluateReversePolishNotation s = new EvaluateReversePolishNotation();
        System.out.println(s.evalRPN(new String[]{"2","1","+","3","*"}));          // 9
        System.out.println(s.evalRPN(new String[]{"10","6","9","3","+","-11","*","/","*","17","+","5","+"})); // 22
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack.
   TIPS/GOTCHAS: Pop order matters - first pop is the RIGHT operand. Java int division
   truncates toward zero, matching the spec, so no extra rounding needed. */
