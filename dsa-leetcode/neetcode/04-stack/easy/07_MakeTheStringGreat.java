/*
Problem 07: Make The String Great  [Stack | Easy]
LeetCode: 1544 - https://leetcode.com/problems/make-the-string-great/

--- PROBLEM STATEMENT ---
Given a string s of lower and upper case English letters, a "good" string has no two
adjacent characters s[i], s[i+1] where:
  - s[i] is a lower-case letter and s[i+1] is the SAME letter in upper-case, OR
  - s[i] is an upper-case letter and s[i+1] is the SAME letter in lower-case.
To make the string good, repeatedly remove any such adjacent pair (the removal may bring
new adjacent characters together that must also be removed). Return the good string after
all possible removals. The answer is guaranteed to be unique (possibly empty).

Constraints:
  1 <= s.length <= 100
  s contains only lower and upper case English letters.

Example:
  Input:  s = "leEeetcode"
  Output: "leetcode"
  Explanation: "leEeetcode" -> remove "eE" -> "leetcode" (good).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan the string for any adjacent "bad" pair (same letter, opposite case) and
delete it, restarting the scan after each deletion because removals can create new pairs.
Each full pass is O(n) and you might need O(n) passes, so worst case O(n^2) time and O(n)
space for the working string.

--- OPTIMAL (how I'd explain it in an interview) ---
A bad pair always involves the character right before the current one — exactly the stack
top. Walk the string once using a stack (or a StringBuilder used as a stack). For each char,
if the stack top is the same letter in opposite case, pop it (they cancel); otherwise push.
Two letters are an opposite-case pair iff they differ by 32 in ASCII (same letter), i.e.
Math.abs(c - top) == 32. The remaining stack, read bottom-to-top, is the answer. O(n).
*/

class MakeTheStringGreat {

    public String makeGood(String s) {
        StringBuilder stack = new StringBuilder();   // used as a character stack
        for (char c : s.toCharArray()) {
            int len = stack.length();
            // bad pair: same letter, opposite case  ->  ASCII difference of exactly 32
            if (len > 0 && Math.abs(stack.charAt(len - 1) - c) == 32) {
                stack.deleteCharAt(len - 1);         // cancel the top with current char
            } else {
                stack.append(c);                     // no cancellation: keep it
            }
        }
        return stack.toString();
    }

    public static void main(String[] args) {
        MakeTheStringGreat s = new MakeTheStringGreat();
        System.out.println(s.makeGood("leEeetcode")); // "leetcode"
        System.out.println(s.makeGood("abBAcC"));      // "" (empty)
        System.out.println(s.makeGood("s"));           // "s"
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: 'a' vs 'A' differ by exactly 32 in ASCII, so abs(diff)==32 detects same-letter opposite-case pairs cleanly. */
