/*
Problem 29: Take K of Each Character From Left and Right  [Sliding Window | Medium]
LeetCode: 2516 - https://leetcode.com/problems/take-k-of-each-character-from-left-and-right/

--- PROBLEM STATEMENT ---
You are given a string s consisting of the characters 'a', 'b', and 'c', and a non-negative integer
k. Each minute you may take either the leftmost or the rightmost character of s. Return the minimum
number of minutes needed to take at least k of each character ('a', 'b', and 'c'), or -1 if it is
not possible.

Constraints: 1 <= s.length <= 10^5, s consists only of 'a','b','c', 0 <= k <= s.length.

Example:
  Input: s = "aabaaaacaabc", k = 2
  Output: 8
  Explanation: Take 3 from the left ("aab") and 5 from the right ("aabc" plus one) so that you end
  with at least two of each character; 3 + 5 = 8 minutes.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every split: take i characters from the left, then keep taking from the right until you have
at least k of each. Recomputing counts for every left-count i is O(n) per i, giving O(n^2) time
and O(1) space. With n = 10^5 this is too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Reverse the framing: instead of choosing what to TAKE from the two ends, decide what contiguous
middle block to LEAVE. If I keep a contiguous middle window, the characters taken are everything
outside it, so I take (n - windowLength) chars. The taken portion must still contain at least k of
each letter, meaning the LEFT-OUT window may contain at most (total[c] - k) of each character c.
So I find the LONGEST window where each character's count is <= total[c] - k (sliding window), and
the answer is n minus that max length. If any total[c] < k, it's impossible -> -1. O(n) time, O(1)
space (3 counts).
*/

class TakeKOfEachCharacterFromLeftAndRight {

    public static int takeCharacters(String s, int k) {
        int n = s.length();
        int[] total = new int[3];
        for (int i = 0; i < n; i++) total[s.charAt(i) - 'a']++; // total counts of a,b,c
        // need at least k of each overall, else impossible
        for (int c = 0; c < 3; c++) if (total[c] < k) return -1;

        // The window we LEAVE may hold at most (total[c]-k) of each char c.
        int[] cap = {total[0] - k, total[1] - k, total[2] - k};
        int[] win = new int[3];
        int left = 0, longestKeep = 0;
        for (int right = 0; right < n; right++) {
            int c = s.charAt(right) - 'a';
            win[c]++;                              // extend the kept-window
            // shrink while any char exceeds its allowed cap inside the window
            while (win[c] > cap[c]) {
                win[s.charAt(left) - 'a']--;
                left++;
            }
            longestKeep = Math.max(longestKeep, right - left + 1);
        }
        // take everything outside the longest valid kept-window
        return n - longestKeep;
    }

    public static void main(String[] args) {
        System.out.println(takeCharacters("aabaaaacaabc", 2)); // expect 8
        System.out.println(takeCharacters("a", 1));            // expect -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The "leave the middle" reframing turns a two-ended take into a single contiguous
   max-window problem. Only the char just added can violate its cap, so shrink on win[c] > cap[c]. */
