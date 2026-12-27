/*
Problem 16: Check If Two String Arrays are Equivalent  [Two Pointers | Easy]
LeetCode: 1662 - https://leetcode.com/problems/check-if-two-string-arrays-are-equivalent/

--- PROBLEM STATEMENT ---
Given two string arrays word1 and word2, return true if the two arrays represent the
same string, and false otherwise. A string is represented by an array if the array
elements concatenated in order form the string.

Constraints:
  1 <= word1.length, word2.length <= 10^3
  1 <= word1[i].length, word2[i].length <= 10^3
  1 <= sum(word1[i].length), sum(word2[i].length) <= 10^3
  word1[i] and word2[i] consist of lowercase letters.

Example:
  Input:  word1 = ["ab","c"], word2 = ["a","bc"]
  Output: true
  (Both concatenate to "abc".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Concatenate each array into a single string (String.join or StringBuilder over each
array) and compare the two resulting strings with equals. This is clean and correct,
O(N) time where N is total characters, but it allocates two full strings of total
length N, costing O(N) extra space. For very long inputs that's avoidable.

--- OPTIMAL (how I'd explain it in an interview) ---
Use four indices acting as two coordinated pointers without building any string: an
outer index for which word we're in and an inner index for the character within that
word, for each array. Advance both "logical streams" one character at a time, comparing
the current character of word1 against the current character of word2; when a word's
inner index reaches its end, move to the next word and reset the inner index. If any
characters differ, return false; if both streams end together, return true (otherwise
lengths differ). This compares on the fly with O(1) extra space.
*/

class CheckIfTwoStringArraysAreEquivalent {

    public boolean arrayStringsAreEqual(String[] word1, String[] word2) {
        int w1 = 0, c1 = 0; // word-index and char-index into word1
        int w2 = 0, c2 = 0; // word-index and char-index into word2

        while (w1 < word1.length && w2 < word2.length) {
            // compare current characters of the two logical streams
            if (word1[w1].charAt(c1) != word2[w2].charAt(c2)) {
                return false;
            }
            // advance pointer in word1, rolling over to the next word as needed
            c1++;
            if (c1 == word1[w1].length()) {
                w1++;
                c1 = 0;
            }
            // advance pointer in word2 similarly
            c2++;
            if (c2 == word2[w2].length()) {
                w2++;
                c2 = 0;
            }
        }
        // equal only if BOTH streams are fully consumed (same total length)
        return w1 == word1.length && w2 == word2.length;
    }

    public static void main(String[] args) {
        CheckIfTwoStringArraysAreEquivalent sol = new CheckIfTwoStringArraysAreEquivalent();
        System.out.println(sol.arrayStringsAreEqual(new String[]{"ab", "c"}, new String[]{"a", "bc"})); // true
        System.out.println(sol.arrayStringsAreEqual(new String[]{"a", "cb"}, new String[]{"ab", "c"})); // false
    }
}

/* COMPLEXITY: Time O(N) where N = total characters, Space O(1) (no concatenation).
   TIPS/GOTCHAS: Roll the inner index over to the next word when it hits a word's
   length; equal requires BOTH pointer streams to finish together (handles length diff). */
