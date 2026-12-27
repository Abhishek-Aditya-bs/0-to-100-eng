/*
Problem 06: Score of a String  [Arrays & Hashing | Easy]
LeetCode: 3110 - https://leetcode.com/problems/score-of-a-string/

--- PROBLEM STATEMENT ---
You are given a string s. The score of a string is defined as the sum of the absolute
difference between the ASCII values of adjacent characters. Return the score of s.

Constraints:
  - 2 <= s.length <= 100
  - s consists only of lowercase English letters.

Example:
  Input:  s = "hello"
  Output: 13
  Explanation: |104-101| + |101-108| + |108-108| + |108-111| = 3 + 7 + 0 + 3 = 13.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There is essentially no expensive brute force here: the definition itself is a direct
sum over adjacent pairs. A "naive" version might convert each character to an int into a
separate array first and then loop again to sum differences, using O(n) extra space and
two passes. That is correct but does an unnecessary second traversal and allocation.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that we only ever compare each character with its immediate neighbor,
so a single pass suffices. I iterate from index 1 to the end and accumulate the absolute
difference between the current character and the previous one, casting chars to int. No
extra storage is needed beyond the running total. This is O(n) time and O(1) space.
*/

class ScoreOfAString {

    public int scoreOfString(String s) {
        int score = 0;                               // running sum of adjacent ASCII differences
        for (int i = 1; i < s.length(); i++) {       // start at 1 so we always have a previous char
            // char promotes to int; subtract neighbors and take the magnitude
            score += Math.abs(s.charAt(i) - s.charAt(i - 1));
        }
        return score;                                // total score across all adjacent pairs
    }

    public static void main(String[] args) {
        ScoreOfAString sol = new ScoreOfAString();
        System.out.println(sol.scoreOfString("hello"));  // 13
        System.out.println(sol.scoreOfString("zaz"));    // 50  (|122-97| + |97-122|)
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Loop from index 1; Java char auto-promotes to int in arithmetic so no explicit cast is required for the subtraction. */
