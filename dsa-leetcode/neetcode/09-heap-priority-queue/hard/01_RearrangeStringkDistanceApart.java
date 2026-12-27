/*
Problem 01: Rearrange String k Distance Apart  [Heap / Priority Queue | Hard]
LeetCode: 358 - https://leetcode.com/problems/rearrange-string-k-distance-apart/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a string s and an integer k, rearrange s such that the same characters are
at least distance k from each other. If it is not possible, return "".

Key constraints:
  - 1 <= s.length <= 3 * 10^5, s consists of lowercase letters.
  - 0 <= k <= s.length.
  - If k == 0, any arrangement is valid (return s).

Worked example:
  Input:  s = "aabbcc", k = 3
  Output: "abcabc"  (each repeated char is >= 3 apart; other valid answers accepted)
  Input:  s = "aaabc", k = 3  ->  Output: "" (impossible)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try to build the result greedily by, at each position, picking some remaining char
that wasn't used within the last k positions, backtracking when stuck. With naive
search over all candidate orderings this blows up combinatorially - effectively
O(n!) in the worst case, which is intractable. Even a memoized state of (counts,
recent window) is exponential in the alphabet, so brute force isn't practical.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy with a max-heap: always place the most frequent remaining character next,
because the highest-count char is the hardest to space out and must be scheduled
early. After placing a char, it must "cool down" for k positions, so push it into
a FIFO queue holding (char, remainingCount). Once the queue size reaches k, the
oldest entry has cooled and can be popped back into the heap if it still has count.
If the heap empties before we've placed all n characters, it's impossible -> "".
This is O(n log A) where A = 26.
*/

import java.util.ArrayDeque;
import java.util.PriorityQueue;
import java.util.Queue;

class RearrangeStringkDistanceApart {

    public String rearrangeString(String s, int k) {
        if (k <= 1) return s; // distance 0 or 1: any order works

        // Count frequency of each char.
        int[] freq = new int[26];
        for (char c : s.toCharArray()) freq[c - 'a']++;

        // Max-heap by remaining count: int[]{charIndex, count}.
        PriorityQueue<int[]> maxHeap = new PriorityQueue<>((a, b) -> b[1] - a[1]);
        for (int i = 0; i < 26; i++) {
            if (freq[i] > 0) maxHeap.offer(new int[]{i, freq[i]});
        }

        // Cooldown queue: a char placed now can return to heap after k steps.
        Queue<int[]> cooldown = new ArrayDeque<>();
        StringBuilder sb = new StringBuilder();

        while (!maxHeap.isEmpty()) {
            int[] cur = maxHeap.poll();          // most frequent available char
            sb.append((char) (cur[0] + 'a'));     // place it
            cur[1]--;                             // one fewer remaining
            cooldown.offer(cur);                  // it must wait k positions

            // Once we have k chars waiting, the front has cooled down.
            if (cooldown.size() >= k) {
                int[] ready = cooldown.poll();
                if (ready[1] > 0) maxHeap.offer(ready); // re-add if count left
            }
        }

        // If we couldn't place every character, arrangement is impossible.
        return sb.length() == s.length() ? sb.toString() : "";
    }

    public static void main(String[] args) {
        RearrangeStringkDistanceApart sol = new RearrangeStringkDistanceApart();
        System.out.println(sol.rearrangeString("aabbcc", 3)); // e.g. "abcabc"
        System.out.println("\"" + sol.rearrangeString("aaabc", 3) + "\""); // ""
        System.out.println(sol.rearrangeString("aaadbbcc", 2)); // valid spacing
    }
}

/* COMPLEXITY: Time O(n log A), Space O(A) with A=26 (n=|s|).
   TIPS/GOTCHAS: k<=1 means no constraint -> return s as-is. The cooldown queue must
   reach size k (not k-1) before popping; only re-add chars whose count is still > 0. */
