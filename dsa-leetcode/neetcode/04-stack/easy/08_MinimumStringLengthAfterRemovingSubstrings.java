/*
Problem 08: Minimum String Length After Removing Substrings  [Stack | Easy]
LeetCode: 2696 - https://leetcode.com/problems/minimum-string-length-after-removing-substrings/

--- PROBLEM STATEMENT ---
You are given a string s consisting only of UPPERCASE English letters. In one operation you
may remove any occurrence of the substring "AB" or "CD" from s. After removal, the string
concatenates and may form NEW "AB" or "CD" substrings, which can also be removed. Return the
MINIMUM possible length of the resulting string after applying any number of operations.

Constraints:
  1 <= s.length <= 100
  s consists of uppercase English letters only.

Example:
  Input:  s = "ABFCACDB"
  Output: 2
  Explanation: "ABFCACDB" -> remove "AB" -> "FCACDB" -> remove "CD" -> "FCAB"
               -> remove "AB" -> "FC". Length = 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly call replace to delete every "AB" and "CD", looping until the string stops
changing, then return its length. Because each replace pass is O(n) and you may need O(n)
passes (removals expose new pairs), this is O(n^2) time and O(n) space — correct but slow,
and it re-scans the whole string each round.

--- OPTIMAL (how I'd explain it in an interview) ---
A removable pair is always the current character together with the one immediately before
it, which is exactly the stack top. Walk the string once with a stack. Before pushing the
current char c, check the top: if c is 'B' and top is 'A', or c is 'D' and top is 'C', pop
the top (they cancel); otherwise push c. This naturally handles cascading removals because
the new top after a pop is the previous character. The final answer is the stack size. O(n).
*/

import java.util.Deque;
import java.util.ArrayDeque;

class MinimumStringLengthAfterRemovingSubstrings {

    public int minLength(String s) {
        Deque<Character> stack = new ArrayDeque<>();
        for (char c : s.toCharArray()) {
            // current char cancels the top if they form "AB" or "CD"
            if (!stack.isEmpty()
                    && ((c == 'B' && stack.peek() == 'A') || (c == 'D' && stack.peek() == 'C'))) {
                stack.pop();                 // remove the matched pair
            } else {
                stack.push(c);               // no match: keep the character
            }
        }
        return stack.size();                 // leftover characters = minimum length
    }

    public static void main(String[] args) {
        MinimumStringLengthAfterRemovingSubstrings s = new MinimumStringLengthAfterRemovingSubstrings();
        System.out.println(s.minLength("ABFCACDB")); // 2
        System.out.println(s.minLength("ACBBD"));     // 5 (no "AB"/"CD")
        System.out.println(s.minLength("ABABAB"));    // 0 (three "AB" pairs all removed)
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Check the closing char against the top ('B' over 'A', 'D' over 'C'); the stack handles cascading removals for free. */
