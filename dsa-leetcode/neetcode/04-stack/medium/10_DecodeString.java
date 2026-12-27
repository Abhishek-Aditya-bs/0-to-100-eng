/*
Problem 10: Decode String  [Stack | Medium]
LeetCode: 394 - https://leetcode.com/problems/decode-string/

--- PROBLEM STATEMENT ---
Given an encoded string, return its decoded string. The encoding rule is k[encoded_string],
where the encoded_string inside the square brackets is repeated exactly k times. k is a
positive integer. The input is always valid (no extra spaces, brackets are well-formed),
and original data does not contain digits except as repetition counts. Nesting is allowed.

Constraints: 1 <= s.length <= 30; s consists of lowercase English letters, digits, and
'[' ']'; all integers k are in [1, 300]; output length is guaranteed to fit.

Example:
  Input:  s = "3[a2[c]]"
  Output: "accaccacc"

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach is repeated string scanning: find the innermost k[...] block (one with no
nested brackets), expand it in place, and repeat the scan from the start until no brackets
remain. Each expansion is a fresh O(n) scan plus O(output) rebuild, and there can be many
nested levels, giving roughly O(n * output) work. It is correct but does redundant rescans.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two stacks (or one stack of pairs): a count stack and a string stack. Scan char by
char. On a digit, accumulate the multiplier. On '[', push the current built string and the
current count onto their stacks and reset both. On ']', pop the previous string and count,
then append count copies of the current string to it. On a letter, append to the current
string. This processes nesting in a single O(n_output) pass without rescanning.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class DecodeString {
    public String decodeString(String s) {
        Deque<Integer> countStack = new ArrayDeque<>();   // pending repeat counts
        Deque<StringBuilder> strStack = new ArrayDeque<>(); // string built before each '['
        StringBuilder cur = new StringBuilder();           // string at the current depth
        int k = 0;                                         // current multiplier being parsed

        for (char c : s.toCharArray()) {
            if (Character.isDigit(c)) {
                k = k * 10 + (c - '0');        // multi-digit number, e.g. "12["
            } else if (c == '[') {
                countStack.push(k);            // save how many times to repeat what's inside
                strStack.push(cur);            // save the string accumulated so far
                cur = new StringBuilder();     // start fresh for the bracket contents
                k = 0;
            } else if (c == ']') {
                int repeat = countStack.pop();        // count for this bracket level
                StringBuilder prev = strStack.pop();  // string from the enclosing level
                while (repeat-- > 0) prev.append(cur); // append cur repeat times
                cur = prev;                            // result becomes the new current
            } else {
                cur.append(c);                 // a plain letter
            }
        }
        return cur.toString();
    }

    public static void main(String[] args) {
        DecodeString sol = new DecodeString();
        System.out.println(sol.decodeString("3[a2[c]]"));   // accaccacc
        System.out.println(sol.decodeString("3[a]2[bc]"));  // aaabcbc
        System.out.println(sol.decodeString("2[abc]3[cd]ef")); // abcabccdcdcdef
    }
}

/* COMPLEXITY: Time O(maxK * n) ~ O(output length), Space O(output length) for the stacks.
   TIPS/GOTCHAS: Build the multiplier with k = k*10 + digit for multi-digit counts; on '[' push
   BOTH the count and the current string, then reset both. The final answer is in `cur`. */
