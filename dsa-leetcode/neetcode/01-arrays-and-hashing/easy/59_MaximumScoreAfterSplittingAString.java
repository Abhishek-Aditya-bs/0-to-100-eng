/*
Problem 59: Maximum Score After Splitting a String  [Arrays & Hashing | Easy]
LeetCode: 1422 - https://leetcode.com/problems/maximum-score-after-splitting-a-string/

--- PROBLEM STATEMENT ---
Given a string `s` of only '0' and '1', you split it into two NON-EMPTY substrings (a left
part and a right part). The score of a split is (number of '0's in the left substring) +
(number of '1's in the right substring). Return the maximum score achievable over all
possible splits.

Constraints:
- 2 <= s.length <= 500
- s consists only of characters '0' and '1'.

Example:
  Input:  s = "011101"
  Output: 5
  Explanation: Split after index 0 -> left "0" (1 zero) + right "11101" (4 ones) = 5, the max.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each split point i (from 1 to n-1), count zeros in s[0..i-1] and ones in s[i..n-1],
then take the maximum sum. Counting from scratch at every split makes this O(n^2). Simple
and correct, but does redundant recounting.

--- OPTIMAL (how I'd explain it in an interview) ---
First count the total number of ones in the whole string. Then sweep a moving split point
left to right, maintaining a running count of zeros on the left and ones on the left.
The right-side ones = totalOnes - onesOnLeft, so the score at each split is
zerosOnLeft + (totalOnes - onesOnLeft). I update these counts incrementally for every
position except the last (both parts must be non-empty) and keep the max. O(n) time, O(1) space.
*/

class MaximumScoreAfterSplittingAString {

    static int maxScore(String s) {
        int n = s.length();
        int totalOnes = 0;
        for (int i = 0; i < n; i++) if (s.charAt(i) == '1') totalOnes++; // ones in whole string

        int zerosLeft = 0, onesLeft = 0, best = 0;
        // Split point is AFTER index i, so i runs 0..n-2 to keep the right part non-empty.
        for (int i = 0; i < n - 1; i++) {
            if (s.charAt(i) == '0') zerosLeft++; else onesLeft++; // grow the left part by s[i]
            int onesRight = totalOnes - onesLeft;                 // ones remaining on the right
            best = Math.max(best, zerosLeft + onesRight);         // score for this split
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println(maxScore("011101")); // 5
        System.out.println(maxScore("00111"));  // 5
        System.out.println(maxScore("1111"));   // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(1).  TIPS/GOTCHAS: Both substrings must be non-empty, so the
   loop stops at n-2; track ones-on-right as total minus ones-on-left to avoid recounting. */
