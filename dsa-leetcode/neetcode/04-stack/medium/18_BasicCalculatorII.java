/*
Problem 18: Basic Calculator II  [Stack | Medium]
LeetCode: 227 - https://leetcode.com/problems/basic-calculator-ii/

--- PROBLEM STATEMENT ---
Given a string s representing a valid mathematical expression, evaluate it and return its
value. The expression contains non-negative integers and the operators '+', '-', '*', '/'
separated by optional spaces. There are NO parentheses. Integer division truncates toward
zero. It is guaranteed the answer fits in a 32-bit signed integer.
Constraints: 1 <= s.length <= 3*10^5; s consists of digits, '+', '-', '*', '/', spaces;
s is a valid expression; all intermediate results fit in a 32-bit integer.

Example:
  Input:  s = "3+2*2"
  Output: 7
  ( 2*2 = 4 is applied before the +, giving 3 + 4 = 7. )

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach makes two passes: first scan and resolve all '*' and '/' by rewriting the
expression (e.g. into a list of terms), then sum the resulting additive terms in a second
pass. Repeatedly splicing/rebuilding strings or lists to collapse multiplicative pairs can
cost O(n^2) in the worst case. It also gets fiddly to parse multi-digit numbers and spaces
across rewrites. We want a single linear pass that respects precedence without rebuilds.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a stack of additive terms. Track the operator that PRECEDED the current number
(initialized to '+'). Parse each number fully, then look at that previous operator: if
'+', push +num; if '-', push -num; if '*' or '/', pop the top, combine it with num, and
push the result back — this enforces multiplicative precedence immediately. At the end the
answer is simply the sum of everything on the stack. Process the last number by also
acting when we reach the end of the string. Time O(n), space O(n) (the stack). A variant
keeps only a running 'prevTerm' instead of a full stack for O(1) extra space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class BasicCalculatorII {

    public int calculate(String s) {
        Deque<Integer> stack = new ArrayDeque<>(); // holds signed additive terms
        int num = 0;            // current number being parsed
        char op = '+';          // operator that came BEFORE 'num' (start as '+')
        int n = s.length();

        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (Character.isDigit(c)) {
                num = num * 10 + (c - '0'); // accumulate multi-digit number
            }
            // Act when we hit an operator (non-space) OR reach the end of the string.
            if ((!Character.isDigit(c) && c != ' ') || i == n - 1) {
                switch (op) {
                    case '+': stack.push(num); break;
                    case '-': stack.push(-num); break;
                    case '*': stack.push(stack.pop() * num); break;  // precedence: combine now
                    case '/': stack.push(stack.pop() / num); break;  // truncates toward zero
                }
                op = c;   // remember this operator for the next number
                num = 0;  // reset accumulator
            }
        }

        int result = 0;
        while (!stack.isEmpty()) result += stack.pop(); // sum all additive terms
        return result;
    }

    public static void main(String[] args) {
        BasicCalculatorII sol = new BasicCalculatorII();
        System.out.println(sol.calculate("3+2*2"));        // 7
        System.out.println(sol.calculate(" 3/2 "));        // 1 (integer division)
        System.out.println(sol.calculate(" 3+5 / 2 "));    // 5
        System.out.println(sol.calculate("14-3/2"));       // 13
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack.
   TIPS/GOTCHAS: The stored operator is the one BEFORE the current number. Remember to flush
   the final number at i == n-1. Java's int '/' already truncates toward zero as required. */
