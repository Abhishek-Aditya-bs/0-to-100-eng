/*
Problem 37: Maximum Score From Removing Substrings  [Greedy | Medium]
LeetCode: 1717 - https://leetcode.com/problems/maximum-score-from-removing-substrings/

--- PROBLEM STATEMENT ---
You are given a string s and two integers x and y. You can perform two types of operations any
number of times:
- Remove the substring "ab" and gain x points.
- Remove the substring "ba" and gain y points.
Return the maximum points you can gain after applying these operations on s.

Constraints:
- 1 <= s.length <= 10^5
- 1 <= x, y <= 10^4
- s consists of lowercase English letters.

Example:
Input: s = "cdbcbbaaabab", x = 4, y = 5
Output: 19
Explanation: Remove "ba" (y=5) and "ab" (x=4) pairs greedily; total 19.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
At each step search the string for any "ab" or "ba" and try removing each, recursing on the
resulting string, then take the max total score. Because order and choice matter, this branches
exponentially and rescans an O(n) string repeatedly, so it is far too slow for n = 10^5. We need
a greedy that fixes the order.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy with a stack: always remove the higher-valued pair FIRST. Suppose x >= y; otherwise swap
the roles of 'a'/'b' and x/y so the first pass always targets the more valuable pattern. Pass 1:
walk the string with a stack and whenever the top is the first char and current is the second,
pop and add the high score. Pass 2: on the leftover characters, do the same for the other pattern
and add the low score. Removing the more valuable pair first never blocks a better total, because
any "ab"/"ba" still removable after is independent. O(n) time, O(n) space.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class MaximumScoreFromRemovingSubstrings {

    public int maximumGain(String s, int x, int y) {
        // Ensure we always remove the higher-value pattern "first second" in pass 1.
        char first = 'a', second = 'b';
        int high = x, low = y;
        if (y > x) {
            // The more valuable pair is "ba"; treat 'b' as the first char.
            first = 'b';
            second = 'a';
            high = y;
            low = x;
        }

        // Pass 1: remove the high-value pair (first+second).
        StringBuilder remaining = removePair(s, first, second, high);
        int total = lastGain; // capture score from pass 1

        // Pass 2: remove the low-value pair (second+first) from what's left.
        removePair(remaining.toString(), second, first, low);
        total += lastGain;

        return total;
    }

    // helper carries score back via this field to keep return type simple
    private int lastGain;

    private StringBuilder removePair(String s, char first, char second, int points) {
        Deque<Character> stack = new ArrayDeque<>();
        int gain = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // If top is `first` and current is `second`, they form the pair -> remove.
            if (c == second && !stack.isEmpty() && stack.peek() == first) {
                stack.pop();
                gain += points;
            } else {
                stack.push(c);
            }
        }
        lastGain = gain;
        // Reconstruct leftover string in original left-to-right order.
        StringBuilder sb = new StringBuilder();
        while (!stack.isEmpty()) sb.append(stack.pop());
        return sb.reverse();
    }

    public static void main(String[] args) {
        MaximumScoreFromRemovingSubstrings sol = new MaximumScoreFromRemovingSubstrings();
        System.out.println(sol.maximumGain("cdbcbbaaabab", 4, 5)); // 19
        System.out.println(sol.maximumGain("aabbaaxybbaabb", 5, 4)); // 20
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for the stack.
   TIPS/GOTCHAS: Greedily remove the MORE valuable pair first (swap chars/scores if y > x). Use a
   stack so adjacent pairs created after removals are also caught in one pass. */
