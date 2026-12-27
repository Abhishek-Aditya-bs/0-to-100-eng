/*
Problem 23: Different Ways to Add Parentheses  [Backtracking | Medium]
LeetCode: 241 - https://leetcode.com/problems/different-ways-to-add-parentheses/

--- PROBLEM STATEMENT ---
Given a string expression of numbers and operators, return all possible results
from computing all the different possible ways to group numbers and operators.
You may return the answer in any order. Operators are +, -, and *.

Constraints:
  - 1 <= expression.length <= 20
  - expression consists of digits and the operators '+', '-', '*'.
  - All integer values in the input expression are in the range [0, 99].
  - The number of different results does not exceed 10^4.

Example:
  Input:  expression = "2*3-4*5"
  Output: [-34,-14,-10,-10,10]
  Explanation: e.g. (2*(3-(4*5)))=-34, ((2*3)-(4*5))=-14, etc.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to generate every full parenthesization of the expression as a
binary tree of operations and evaluate each. You'd recursively split at every
operator, combine left and right result lists with that operator. Without memo,
identical sub-expressions (like "4*5") get recomputed across many splits, so the
work follows the Catalan numbers, roughly O(4^n / n^1.5) evaluations — exponential.

--- OPTIMAL (how I'd explain it in an interview) ---
Divide and conquer: for each operator at position i, recursively compute ALL
possible results of the left substring and ALL of the right substring, then
combine every left value with every right value using that operator. The base
case is a pure-number substring (no operator), returning that single number.
Cache results per substring (memoization) so repeated sub-expressions are solved
once — this turns the Catalan blow-up into polynomial-ish reuse. This is the
classic "ways to add parentheses == ways to pick the root operator" insight.
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class DifferentWaysToAddParentheses {

    private final Map<String, List<Integer>> memo = new HashMap<>();

    public List<Integer> diffWaysToCompute(String expression) {
        // Return cached result if we've solved this exact substring before.
        if (memo.containsKey(expression)) return memo.get(expression);

        List<Integer> results = new ArrayList<>();

        for (int i = 0; i < expression.length(); i++) {
            char c = expression.charAt(i);
            // Split at each operator: it becomes the "root" of this grouping.
            if (c == '+' || c == '-' || c == '*') {
                List<Integer> left = diffWaysToCompute(expression.substring(0, i));
                List<Integer> right = diffWaysToCompute(expression.substring(i + 1));

                // Combine every left value with every right value.
                for (int l : left) {
                    for (int r : right) {
                        if (c == '+') results.add(l + r);
                        else if (c == '-') results.add(l - r);
                        else results.add(l * r);
                    }
                }
            }
        }

        // Base case: no operator found -> the whole string is a single number.
        if (results.isEmpty()) results.add(Integer.parseInt(expression));

        memo.put(expression, results);
        return results;
    }

    public static void main(String[] args) {
        DifferentWaysToAddParentheses sol = new DifferentWaysToAddParentheses();
        System.out.println(sol.diffWaysToCompute("2-1-1"));   // [0, 2]
        System.out.println(new DifferentWaysToAddParentheses()
                .diffWaysToCompute("2*3-4*5"));               // [-34, -14, -10, -10, 10]
    }
}

/* COMPLEXITY: Time ~O(Catalan(n)) without memo; memoization caches each distinct
   substring, drastically reducing repeated work. Space O(number of results +
   memo entries).
   TIPS/GOTCHAS: The "no operator" base case is what terminates recursion. Use a
   fresh solver (or per-instance memo) per call so cached state isn't shared. */
