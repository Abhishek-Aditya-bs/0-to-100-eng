/*
Problem 08: Parsing A Boolean Expression  [Stack | Hard]
LeetCode: 1106 - https://leetcode.com/problems/parsing-a-boolean-expression/

--- PROBLEM STATEMENT ---
Evaluate a boolean expression given as a string. Grammar:
  't'            -> evaluates to true
  'f'            -> evaluates to false
  '!(expr)'      -> logical NOT of the inner expression
  '&(e1,e2,...)' -> logical AND of all inner expressions (1 or more)
  '|(e1,e2,...)' -> logical OR  of all inner expressions (1 or more)
Return the boolean result. The expression is guaranteed valid.
Constraints: 1 <= expression.length <= 2*10^4.

Example:
  Input:  expression = "&(|(f))"
  Output: false
  |(f) = false; &(false) = false.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recursive descent: write a parser that reads a token; if it's 't'/'f' return it, otherwise read
the operator, consume '(', recursively parse the comma-separated sub-expressions until ')', then
fold them with the operator. This is clean and O(n), but it requires careful index bookkeeping
and recursion. The "brute" framing is just the unoptimized recursive parse; both run in linear
time, so the contrast here is really iterative-stack vs recursion rather than slow vs fast.

--- OPTIMAL (how I'd explain it in an interview) ---
Iterate the string once using an explicit stack. Push every character except commas. When I hit
')', I pop characters until I reach the matching '(' - those popped chars are 't'/'f' operands of
one group. I then pop the '(' and the operator just below it, evaluate the group (AND/OR fold,
or NOT of the single operand), and push the resulting 't' or 'f' back so it can serve as an
operand for an enclosing group. At the end the stack holds the single result. O(n) time, O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class ParsingABooleanExpression {

    public boolean parseBoolExpression(String expression) {
        Deque<Character> stack = new ArrayDeque<>();

        for (char c : expression.toCharArray()) {
            if (c == ',') continue;          // separators carry no info
            if (c != ')') {
                stack.push(c);               // operands, operators, and '(' all get stacked
                continue;
            }

            // c == ')': collect this group's operands until '('.
            boolean hasTrue = false, hasFalse = false;
            while (stack.peek() != '(') {
                char val = stack.pop();
                if (val == 't') hasTrue = true;
                else if (val == 'f') hasFalse = true;
            }
            stack.pop();                     // discard '('
            char op = stack.pop();           // the operator preceding the group

            boolean result;
            switch (op) {
                case '!': result = !hasTrue;            break; // NOT of the single operand
                case '&': result = !hasFalse;           break; // AND: true unless any false
                case '|': result = hasTrue;             break; // OR: true if any true
                default:  result = false;               // unreachable for valid input
            }
            stack.push(result ? 't' : 'f'); // push group result as an operand
        }
        return stack.peek() == 't';
    }

    public static void main(String[] args) {
        ParsingABooleanExpression s = new ParsingABooleanExpression();
        System.out.println(s.parseBoolExpression("&(|(f))"));       // false
        System.out.println(s.parseBoolExpression("|(f,f,f,t)"));    // true
        System.out.println(s.parseBoolExpression("!(&(f,t))"));     // true
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Tracking just two flags (hasTrue/hasFalse) is enough - AND is "no false present",
   OR is "any true present", NOT applies to a single operand. Push the evaluated 't'/'f' back so
   nested groups compose correctly. */
