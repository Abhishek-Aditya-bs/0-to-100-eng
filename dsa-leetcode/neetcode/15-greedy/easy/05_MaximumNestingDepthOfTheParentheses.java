/*
Problem 05: Maximum Nesting Depth of the Parentheses  [Greedy | Easy]
LeetCode: 1614 - https://leetcode.com/problems/maximum-nesting-depth-of-the-parentheses/

--- PROBLEM STATEMENT ---
Given a VALID parentheses string `s` (a "VPS": digits, '+', '-', '*', '/', and balanced
parentheses), return its maximum nesting depth. The nesting depth is the maximum number of
parentheses that are open simultaneously at any point in the string.
Constraints: 1 <= s.length <= 100, s is a valid parentheses string of the described chars.
Example: Input s = "(1+(2*3)+((8)/4))+1" -> Output 3
(the segment "((8)/4)" reaches three open parentheses at the '8').

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One naive idea is to parse the expression into a tree (matching every '(' to its ')') and
then compute the height of that tree, which is the nesting depth. Building an explicit tree
or recursively matching brackets is more bookkeeping (and extra memory) than the problem
needs, though still O(n). The maximum depth can be read off in a single pass with a counter.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the string is guaranteed valid, I just walk left to right keeping a running counter
of currently-open parentheses: increment on '(', decrement on ')'. The answer is the maximum
value this counter ever reaches. No matching or stack is needed since validity guarantees
the counter never goes negative and ends at zero. This is a one-pass O(n) time, O(1) space
greedy/running-maximum solution.
*/

class MaximumNestingDepthOfTheParentheses {
    static int maxDepth(String s) {
        int depth = 0, max = 0;
        for (char c : s.toCharArray()) {
            if (c == '(') {
                depth++;                  // one more open paren
                max = Math.max(max, depth); // track the peak
            } else if (c == ')') {
                depth--;                  // one closes
            }
            // digits and operators don't affect depth
        }
        return max;
    }

    public static void main(String[] args) {
        System.out.println(maxDepth("(1+(2*3)+((8)/4))+1")); // 3
        System.out.println(maxDepth("(1)+((2))+(((3)))"));   // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Input is guaranteed VALID, so a simple counter (no stack) suffices and it
   never goes negative. Record the max right after incrementing on '('. */
