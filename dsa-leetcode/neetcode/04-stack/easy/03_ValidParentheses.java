/*
Problem 03: Valid Parentheses  [Stack | Easy]
LeetCode: 20 - https://leetcode.com/problems/valid-parentheses/

--- PROBLEM STATEMENT ---
Given a string s containing only the characters '(', ')', '{', '}', '[' and ']',
determine if the input string is valid. A string is valid if:
  1. Open brackets are closed by the SAME type of bracket.
  2. Open brackets are closed in the CORRECT order.
  3. Every closing bracket has a matching open bracket of the same type.

Constraints:
  1 <= s.length <= 10^4
  s consists only of the six bracket characters above.

Example:
  Input:  s = "()[]{}"   Output: true
  Input:  s = "(]"        Output: false
  Input:  s = "([)]"      Output: false

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan the string and delete any adjacent matched pair ("()", "[]", "{}"); keep
looping until no more pairs can be removed. If the string becomes empty, it was valid;
otherwise it was not. Each pass can remove pairs but you may need many passes, giving
O(n^2) time and O(n) space for the working string.

--- OPTIMAL (how I'd explain it in an interview) ---
Brackets must nest LIFO: the most recently opened bracket must be the first to close, which
is exactly a stack. Walk the string once. Push every opening bracket. On a closing bracket,
the stack top must be the matching opener — if the stack is empty or the top doesn't match,
return false. At the end the stack must be empty (no unclosed openers). O(n) time, O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;
import java.util.Map;

class ValidParentheses {

    public boolean isValid(String s) {
        // map each closing bracket to its expected opening bracket
        Map<Character, Character> match = Map.of(')', '(', ']', '[', '}', '{');
        Deque<Character> stack = new ArrayDeque<>();
        for (char c : s.toCharArray()) {
            if (match.containsKey(c)) {                 // c is a closing bracket
                // stack must be non-empty AND top must be the matching opener
                if (stack.isEmpty() || stack.pop() != match.get(c)) return false;
            } else {
                stack.push(c);                          // opening bracket: remember it
            }
        }
        return stack.isEmpty();                         // valid only if nothing left open
    }

    public static void main(String[] args) {
        ValidParentheses s = new ValidParentheses();
        System.out.println(s.isValid("()[]{}")); // true
        System.out.println(s.isValid("(]"));      // false
        System.out.println(s.isValid("([)]"));    // false
        System.out.println(s.isValid("{[]}"));    // true
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Don't forget the two failure modes — empty stack on a closer, and a non-empty stack at the end. */
