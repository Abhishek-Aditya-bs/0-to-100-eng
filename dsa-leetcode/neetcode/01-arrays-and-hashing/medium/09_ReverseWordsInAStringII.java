/*
Problem 09: Reverse Words in a String II  [Arrays & Hashing | Medium]
LeetCode: 186 - https://leetcode.com/problems/reverse-words-in-a-string-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a character array s representing a sentence, reverse the ORDER of the words IN PLACE.
A word is a maximal sequence of non-space characters; words are separated by single spaces;
there are no leading or trailing spaces. Modify s in place; do not allocate another array.

Constraints: 1 <= s.length <= 1e5; s contains lowercase/uppercase letters, digits, and
single spaces between words; no leading/trailing spaces.

Example:
  Input:  s = ['t','h','e',' ','s','k','y',' ','i','s',' ','b','l','u','e']  ("the sky is blue")
  Output: s = ['b','l','u','e',' ','i','s',' ','s','k','y',' ','t','h','e']  ("blue is sky the")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach splits the array into a list of word strings, reverses the list, joins them
with spaces, and copies back. That is simple but uses O(n) extra space for the word list and
the joined result, violating the in-place requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is the classic "reverse twice" trick. First reverse the ENTIRE array, which
puts words in the correct order but with each word's letters reversed. Then walk through and
reverse EACH individual word back to normal by detecting word boundaries at spaces. Both
steps are in-place two-pointer reversals, so the whole thing is O(n) time and O(1) extra space.
*/

import java.util.Arrays;

class ReverseWordsInAStringII {

    static void reverseWords(char[] s) {
        int n = s.length;
        reverse(s, 0, n - 1);          // step 1: reverse whole array

        // step 2: reverse each word back to restore letter order.
        int start = 0;
        for (int i = 0; i <= n; i++) {
            if (i == n || s[i] == ' ') {   // word boundary (or end of array)
                reverse(s, start, i - 1);
                start = i + 1;             // next word starts after the space
            }
        }
    }

    // In-place two-pointer reversal of s[lo..hi].
    private static void reverse(char[] s, int lo, int hi) {
        while (lo < hi) {
            char tmp = s[lo];
            s[lo++] = s[hi];
            s[hi--] = tmp;
        }
    }

    public static void main(String[] args) {
        char[] s = "the sky is blue".toCharArray();
        reverseWords(s);
        System.out.println(new String(s));        // "blue is sky the"
        System.out.println(Arrays.toString(s));   // char array view
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (in place).
   TIPS/GOTCHAS: Reverse the whole array first, then reverse each word; the i == n sentinel in
   the loop flushes the final word. */
