/*
Problem 07: Length of Last Word  [Arrays & Hashing | Easy]
LeetCode: 58 - https://leetcode.com/problems/length-of-last-word/

--- PROBLEM STATEMENT ---
Given a string s consisting of words and spaces, return the length of the last word in
the string. A word is a maximal substring consisting of non-space characters only.

Constraints:
  - 1 <= s.length <= 10^4
  - s consists of only English letters and spaces ' '.
  - There is at least one word in s.

Example:
  Input:  s = "   fly me   to   the moon  "
  Output: 4   (the last word is "moon")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The simplest idea is to split the string on spaces into an array of tokens, drop empty
tokens produced by consecutive/trailing spaces, take the last remaining token, and
return its length. It is very readable. The downside is it scans the whole string and
allocates an array of all words just to use one, costing O(n) time and O(n) extra space.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that the last word lives at the end of the string, so we can scan
from the right instead of processing everything. First skip any trailing spaces, then
count consecutive non-space characters until we hit a space or the start of the string.
That count is the answer. We only touch the tail, giving O(n) worst-case time but O(1)
space with no allocation.
*/

class LengthOfLastWord {

    public int lengthOfLastWord(String s) {
        int i = s.length() - 1;                      // start at the very end of the string
        while (i >= 0 && s.charAt(i) == ' ') {       // skip trailing spaces (e.g. "moon  ")
            i--;
        }
        int length = 0;                              // counter for the last word's characters
        while (i >= 0 && s.charAt(i) != ' ') {       // walk left over the contiguous last word
            length++;
            i--;
        }
        return length;                               // number of non-space chars in the last word
    }

    public static void main(String[] args) {
        LengthOfLastWord sol = new LengthOfLastWord();
        System.out.println(sol.lengthOfLastWord("   fly me   to   the moon  ")); // 4
        System.out.println(sol.lengthOfLastWord("Hello World"));                  // 5
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Skip trailing spaces FIRST, then count; scanning from the right avoids allocating a split array. */
