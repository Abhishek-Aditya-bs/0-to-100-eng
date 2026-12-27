/*
Problem 14: Reorganize String  [Heap / Priority Queue | Medium]
LeetCode: 767 - https://leetcode.com/problems/reorganize-string/

--- PROBLEM STATEMENT ---
Given a string s, rearrange its characters so that no two adjacent characters are the same.
Return any valid rearrangement; if it is impossible, return the empty string "".
Constraints: 1 <= s.length <= 500; s consists of lowercase English letters.

Example:
  Input:  s = "aab"
  Output: "aba"   (one valid answer)
  Input:  s = "aaab"
  Output: ""      (impossible: 'a' occurs 3 times, more than ceil(4/2)=2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try to generate permutations of the string and check each one for adjacency violations, returning
the first valid arrangement. There are up to n! permutations, so this is factorial time and totally
infeasible even for moderate n. A slightly better naive idea is to repeatedly pick any char
different from the previous one, but without prioritizing the most frequent char it can get stuck.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedily always place the most frequent remaining character that isn't the one we just placed. Count
frequencies; if any char's count exceeds ceil(n/2) it's impossible (return ""). Use a max-heap keyed
by frequency. Pop the top char, append it, and hold it aside (decrementing its count) so it can't be
picked immediately again; push the previously held char back once it's safe. Each step appends one
char and does O(log 26) heap work, giving O(n log 26) = O(n) overall.
*/

import java.util.PriorityQueue;

class ReorganizeString {

    public String reorganizeString(String s) {
        int n = s.length();
        int[] freq = new int[26];
        for (char c : s.toCharArray()) freq[c - 'a']++;

        // Max-heap of [charIndex, count] ordered by count descending.
        PriorityQueue<int[]> heap = new PriorityQueue<>((a, b) -> b[1] - a[1]);
        for (int i = 0; i < 26; i++) {
            if (freq[i] > 0) {
                // Early impossibility check: a char appearing more than ceil(n/2) times can't be spread out.
                if (freq[i] > (n + 1) / 2) return "";
                heap.offer(new int[]{i, freq[i]});
            }
        }

        StringBuilder sb = new StringBuilder();
        int[] prev = null; // the char we just placed (held back for one round)
        while (!heap.isEmpty()) {
            int[] cur = heap.poll();      // most frequent available char
            sb.append((char) ('a' + cur[0]));
            cur[1]--;                     // used one occurrence

            // Re-add the previously placed char now that one different char sits between them.
            if (prev != null && prev[1] > 0) heap.offer(prev);

            // Hold the current char back so it isn't placed adjacent to itself.
            prev = cur;
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        ReorganizeString s = new ReorganizeString();
        System.out.println(s.reorganizeString("aab"));   // e.g. "aba"
        System.out.println(s.reorganizeString("aaab"));   // "" (impossible)
        System.out.println(s.reorganizeString("vvvlo"));  // e.g. "vlvov"
    }
}

/* COMPLEXITY: Time O(n log 26) = O(n), Space O(26) = O(1).
   TIPS/GOTCHAS: Impossible exactly when max frequency > ceil(n/2). The "hold the just-used char
   aside and re-add it next round" pattern is what guarantees no two equal chars end up adjacent. */
