/*
Problem 15: Longest Happy String  [Heap / Priority Queue | Medium]
LeetCode: 1405 - https://leetcode.com/problems/longest-happy-string/

--- PROBLEM STATEMENT ---
A string is "happy" if it contains only the letters 'a', 'b', 'c' and has no substring equal to
"aaa", "bbb", or "ccc" (i.e. no letter appears 3 times in a row). Given three integers a, b, c, return
the longest possible happy string using at most a 'a's, b 'b's, and c 'c's. You do NOT have to use up
all the letters. If multiple longest strings exist, return any; if none exists return "".
Constraints: 0 <= a, b, c <= 100; a + b + c > 0.

Example:
  Input:  a = 1, b = 1, c = 7
  Output: "ccaccbcc"  (length 8; 'c' never appears 3 times consecutively)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try all ways to interleave the available letters and keep the longest string that never has three
identical consecutive characters. The number of arrangements is exponential in a+b+c, so brute force
or naive backtracking over every placement is far too slow once counts grow toward 100 each.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedily append the letter with the highest remaining count, because using up the most-abundant
letter first keeps the counts balanced and maximizes total length. Keep a max-heap of [letter, count].
Pop the most frequent letter; if appending it would create a run of three (last two chars equal it),
instead take the second-most-frequent letter (if none exists, stop). Decrement the chosen letter's
count, push leftovers back, and repeat. This produces a longest valid string in O((a+b+c) log 3) time.
*/

import java.util.PriorityQueue;

class LongestHappyString {

    public String longestDiffString(int a, int b, int c) {
        // Max-heap of [count, charIndex(0=a,1=b,2=c)] ordered by count descending.
        PriorityQueue<int[]> heap = new PriorityQueue<>((x, y) -> y[0] - x[0]);
        if (a > 0) heap.offer(new int[]{a, 0});
        if (b > 0) heap.offer(new int[]{b, 1});
        if (c > 0) heap.offer(new int[]{c, 2});

        StringBuilder sb = new StringBuilder();
        while (!heap.isEmpty()) {
            int[] first = heap.poll();
            char ch = (char) ('a' + first[1]);
            int len = sb.length();

            // If the last two chars already equal this letter, using it would form a run of 3.
            if (len >= 2 && sb.charAt(len - 1) == ch && sb.charAt(len - 2) == ch) {
                if (heap.isEmpty()) break; // no alternative letter -> we're done
                int[] second = heap.poll();
                sb.append((char) ('a' + second[1]));
                if (--second[0] > 0) heap.offer(second);
                heap.offer(first); // put the most-frequent letter back for next round
            } else {
                // Safe to append the most-frequent letter.
                sb.append(ch);
                if (--first[0] > 0) heap.offer(first);
            }
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        LongestHappyString s = new LongestHappyString();
        System.out.println(s.longestDiffString(1, 1, 7)); // e.g. "ccaccbcc"
        System.out.println(s.longestDiffString(2, 2, 1)); // e.g. "aabbc"
        System.out.println(s.longestDiffString(7, 1, 0)); // e.g. "aabaa"
    }
}

/* COMPLEXITY: Time O((a+b+c) log 3) = O(n), Space O(1) (heap holds <= 3 entries).
   TIPS/GOTCHAS: Always greedily prefer the most-abundant letter; only switch to the second choice
   when adding the first would make a triple. If the only available letter would form a triple, stop. */
