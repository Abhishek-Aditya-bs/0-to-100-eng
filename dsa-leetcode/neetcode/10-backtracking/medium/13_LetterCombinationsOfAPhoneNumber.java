/*
Problem 13: Letter Combinations of a Phone Number  [Backtracking | Medium]
LeetCode: 17 - https://leetcode.com/problems/letter-combinations-of-a-phone-number/

--- PROBLEM STATEMENT ---
Given a string containing digits from 2-9 inclusive, return all possible letter
combinations that the number could represent (in any order). The mapping of
digits to letters follows a standard telephone keypad (2 -> "abc", 3 -> "def",
..., 7 -> "pqrs", 8 -> "tuv", 9 -> "wxyz"). Note that 1 maps to nothing.

Constraints:
- 0 <= digits.length <= 4
- digits[i] is a digit in the range ['2', '9'].

Example:
  Input:  digits = "23"
  Output: ["ad","ae","af","bd","be","bf","cd","ce","cf"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute-force idea is an iterative Cartesian product: start with a list
containing the empty string, then for each digit replace the list with every
existing partial combination extended by each letter that digit maps to. This
produces the same result but materializes all intermediate partial lists, using
extra memory proportional to the running product of combinations. Time is
O(4^n * n) since each combination has length n and there are up to 4^n of them.

--- OPTIMAL (how I'd explain it in an interview) ---
Use backtracking (DFS). Maintain an index into the digits string and a
StringBuilder accumulator. At each level, look up the letters for the current
digit and try each one: append it, recurse to the next digit, then remove it.
When the accumulator length equals the digits length, we have a full
combination, so record it. This is the same asymptotic cost as the iterative
product but uses only O(n) extra space for the recursion path rather than
storing all intermediate lists.
*/

import java.util.ArrayList;
import java.util.List;

class LetterCombinationsOfAPhoneNumber {

    // Index 0 and 1 are intentionally empty; digit d maps to MAP[d]
    private static final String[] MAP = {
        "", "", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"
    };

    public List<String> letterCombinations(String digits) {
        List<String> result = new ArrayList<>();
        if (digits == null || digits.isEmpty()) return result; // empty input -> empty output
        backtrack(digits, 0, new StringBuilder(), result);
        return result;
    }

    private void backtrack(String digits, int idx, StringBuilder sb, List<String> result) {
        // Base case: built a letter for every digit
        if (idx == digits.length()) {
            result.add(sb.toString());
            return;
        }
        String letters = MAP[digits.charAt(idx) - '0']; // letters for the current digit
        for (int i = 0; i < letters.length(); i++) {
            sb.append(letters.charAt(i));               // choose
            backtrack(digits, idx + 1, sb, result);     // explore next digit
            sb.deleteCharAt(sb.length() - 1);           // un-choose (backtrack)
        }
    }

    public static void main(String[] args) {
        LetterCombinationsOfAPhoneNumber sol = new LetterCombinationsOfAPhoneNumber();
        System.out.println("23 -> " + sol.letterCombinations("23"));
        System.out.println("'' -> " + sol.letterCombinations(""));  // []
        System.out.println("2  -> " + sol.letterCombinations("2")); // [a, b, c]
    }
}

/* COMPLEXITY: Time O(4^n * n) (up to 4 letters per digit, n digits, length-n strings), Space O(n) recursion depth.
   TIPS/GOTCHAS: Return an EMPTY list for empty input, not a list containing "". Digits 0/1 have no letters. */
