/*
Problem 58: Circular Sentence  [Arrays & Hashing | Easy]
LeetCode: 2490 - https://leetcode.com/problems/circular-sentence/

--- PROBLEM STATEMENT ---
A sentence is a list of words separated by a single space with no leading/trailing spaces.
A sentence is "circular" if:
  - The last character of each word equals the first character of the next word, AND
  - The last character of the last word equals the first character of the first word.
Given a string `sentence`, return true if it is circular, otherwise false.

Constraints:
- 1 <= sentence.length <= 500
- sentence consists of upper/lowercase English letters and spaces.
- Words are separated by a single space; no leading or trailing spaces.

Example:
  Input:  sentence = "leetcode exercises sound delightful"
  Output: true
  Explanation: leetcodE->Exercises, exerciseS->Sound, sounD->Delightful, delightfuL->Leetcode.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Split the sentence into an array of words by spaces, then loop over each word and compare
its last character with the first character of the next word (wrapping the last word back
to the first). If any pair mismatches, return false. This is correct and O(n), but it
allocates a separate words array which costs extra space.

--- OPTIMAL (how I'd explain it in an interview) ---
A neat trick avoids splitting: the only characters that matter are those adjacent to a
space. So I scan the string and whenever I see a space at index i, I check that the char
just before it (end of current word) equals the char just after it (start of next word).
Then separately check the very last char of the string equals the very first char (the
wrap-around). Single pass, O(1) extra space.
*/

class CircularSentence {

    static boolean isCircularSentence(String s) {
        int n = s.length();
        // Wrap-around: last word's last char must equal first word's first char.
        if (s.charAt(0) != s.charAt(n - 1)) return false;
        // At every space, the char before (word end) must match the char after (next word start).
        for (int i = 1; i < n - 1; i++) {
            if (s.charAt(i) == ' ' && s.charAt(i - 1) != s.charAt(i + 1)) return false;
        }
        return true;
    }

    public static void main(String[] args) {
        System.out.println(isCircularSentence("leetcode exercises sound delightful")); // true
        System.out.println(isCircularSentence("eetcode")); // true (single word: e...e)
        System.out.println(isCircularSentence("Leetcode is cool")); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Comparison is case-sensitive ('E' != 'e');
   the no-split scan only needs to look at characters surrounding each single space. */
