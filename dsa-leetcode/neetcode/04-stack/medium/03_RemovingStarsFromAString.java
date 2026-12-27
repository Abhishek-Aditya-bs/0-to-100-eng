/*
Problem 03: Removing Stars From a String  [Stack | Medium]
LeetCode: 2390 - https://leetcode.com/problems/removing-stars-from-a-string/

--- PROBLEM STATEMENT ---
You are given a string s containing lowercase letters and '*' characters. In one
operation you choose a '*' and remove the closest non-'*' character to its LEFT,
then remove the '*' itself. Apply this until there are no '*' left, and return the
resulting string. The input guarantees the operation is always possible (every '*'
has a character to its left to remove). The answer is unique.
Constraints: 1 <= s.length <= 10^5; s consists of lowercase letters and '*';
the operation can always be performed.

Example:
  Input:  s = "leet**cod*e"
  Output: "lecoe"
  (Two stars after "leet" remove 't' then 'e' -> "lecod*e"; star removes 'd' -> "lecoe")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan the string for the first '*', delete it and the character just
before it, then restart. Each deletion is O(n) for the shift and we may do O(n)
deletions, giving O(n^2) time. Equivalent string-rebuild approaches that copy the
remaining characters each time are similarly quadratic.

--- OPTIMAL (how I'd explain it in an interview) ---
A '*' always cancels the most recently surviving letter, which is classic
last-in-first-out behavior. Use a stack (or a StringBuilder as a stack): push each
letter; on a '*' pop the top letter. Whatever remains on the stack, in order, is the
answer. One pass, O(n) time and O(n) space. A StringBuilder with deleteCharAt(length-1)
acts as an efficient O(1)-amortized stack and avoids char-to-Character boxing.
*/

class RemovingStarsFromAString {

    public String removeStars(String s) {
        // use a StringBuilder as a stack of surviving characters
        StringBuilder stack = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '*') {
                // cancel the most recent surviving letter (top of stack)
                stack.deleteCharAt(stack.length() - 1);
            } else {
                // a normal letter survives for now -> push it
                stack.append(c);
            }
        }
        return stack.toString();
    }

    public static void main(String[] args) {
        RemovingStarsFromAString s = new RemovingStarsFromAString();
        System.out.println(s.removeStars("leet**cod*e")); // lecoe
        System.out.println(s.removeStars("erase*****"));   // (empty string)
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the result buffer.
   TIPS/GOTCHAS: StringBuilder.deleteCharAt(len-1) is amortized O(1) and acts as a stack;
   the problem guarantees a '*' always has a left char, so no empty-stack check is needed. */
