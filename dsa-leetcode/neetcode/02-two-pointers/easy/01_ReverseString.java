/*
Problem 01: Reverse String  [Two Pointers | Easy]
LeetCode: 344 - https://leetcode.com/problems/reverse-string/

--- PROBLEM STATEMENT ---
Write a function that reverses a string. The input string is given as an array of
characters s. You must do this by modifying the input array in-place with O(1) extra memory.

Constraints:
  - 1 <= s.length <= 10^5
  - s[i] is a printable ascii character.

Example:
  Input:  s = ['h','e','l','l','o']
  Output: ['o','l','l','e','h']

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to allocate a new array of the same size, copy characters from the
end of the input to the start of the new array, then copy back. This uses O(n) time but
also O(n) extra space, which violates the in-place requirement. Another naive idea is to
use a stack: push all chars, then pop them back, again O(n) extra space.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two pointers, one at the start (left) and one at the end (right). Swap the characters
they point to, then move left forward and right backward. Stop when they meet or cross.
This reverses the array in a single pass touching each element once, with O(1) extra space
since we only swap in place. The symmetric nature of reversal makes two pointers a perfect fit.
*/

import java.util.Arrays;

class ReverseString {

    public void reverseString(char[] s) {
        int left = 0;                 // pointer at the start
        int right = s.length - 1;     // pointer at the end
        while (left < right) {        // stop when pointers meet/cross
            char tmp = s[left];       // swap the two ends
            s[left] = s[right];
            s[right] = tmp;
            left++;                   // shrink window from both sides
            right--;
        }
    }

    public static void main(String[] args) {
        ReverseString sol = new ReverseString();

        char[] a = {'h', 'e', 'l', 'l', 'o'};
        sol.reverseString(a);
        System.out.println(Arrays.toString(a)); // [o, l, l, e, h]

        char[] b = {'H', 'a', 'n', 'n', 'a', 'h'};
        sol.reverseString(b);
        System.out.println(Arrays.toString(b)); // [h, a, n, n, a, H]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Loop condition is left < right (not <=); modifying in place means no return value. */
