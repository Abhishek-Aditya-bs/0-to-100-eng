/*
Problem 08: Generate Parentheses  [Backtracking | Medium]
LeetCode: 22 - https://leetcode.com/problems/generate-parentheses/

--- PROBLEM STATEMENT ---
Given `n` pairs of parentheses, generate all combinations of WELL-FORMED
(balanced) parentheses.

Constraints:
- 1 <= n <= 8

Example:
  Input:  n = 3
  Output: ["((()))","(()())","(())()","()(())","()()()"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate every possible string of length 2n over the alphabet { '(' , ')' } —
that's 2^(2n) candidates — then check each for validity using a running balance
counter (never negative, ends at zero). This is simple but exponentially wasteful
because most candidates are invalid; time is O(2^(2n) * n) including the validity
scan.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack while maintaining the count of open and close brackets used so far. We
may add '(' only while open < n, and add ')' only while close < open (so we never
close more than we've opened, guaranteeing validity by construction). When the
string length reaches 2n it is a complete valid sequence and we record it. This
prunes every invalid prefix immediately, so we generate exactly the Catalan(n)
valid strings rather than all 2^(2n) candidates.
*/

import java.util.ArrayList;
import java.util.List;

class GenerateParentheses {
    public List<String> generateParenthesis(int n) {
        List<String> result = new ArrayList<>();
        backtrack(new StringBuilder(), 0, 0, n, result);
        return result;
    }

    private void backtrack(StringBuilder sb, int open, int close, int n, List<String> result) {
        if (sb.length() == 2 * n) {                 // used all n pairs -> complete
            result.add(sb.toString());
            return;
        }
        if (open < n) {                             // can still open a new bracket
            sb.append('(');
            backtrack(sb, open + 1, close, n, result);
            sb.deleteCharAt(sb.length() - 1);       // un-choose
        }
        if (close < open) {                         // only close if it stays valid
            sb.append(')');
            backtrack(sb, open, close + 1, n, result);
            sb.deleteCharAt(sb.length() - 1);       // un-choose
        }
    }

    public static void main(String[] args) {
        GenerateParentheses s = new GenerateParentheses();
        System.out.println(s.generateParenthesis(3));
        // [((())), (()()), (())(), ()(()), ()()()]
        System.out.println(s.generateParenthesis(1)); // [()]
    }
}

/* COMPLEXITY: Time O(4^n / sqrt(n)) (the nth Catalan number times string build),
   Space O(n) recursion depth plus output.
   TIPS/GOTCHAS: The invariant `close < open` is what guarantees well-formedness;
   never let close exceed open. Reuse one StringBuilder and undo each append. */
