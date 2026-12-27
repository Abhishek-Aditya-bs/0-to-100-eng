/*
Problem 15: Design A Leaderboard  [Arrays & Hashing | Medium]
LeetCode: 1244 - https://leetcode.com/problems/design-a-leaderboard/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a Leaderboard which can:
  - Leaderboard(): initialize an empty leaderboard.
  - void addScore(int playerId, int score): add score points to the player. If the player is not on
    the leaderboard, add them with the given score.
  - int top(int K): return the sum of the scores of the top K players.
  - void reset(int playerId): reset the player's score to 0 (player remains/known). It is guaranteed
    the player was on the leaderboard before this call.
Initially the leaderboard is empty.

Constraints:
  1 <= playerId, K <= 10^4,  0 <= score <= 100,  At most 1000 calls per method.

Example:
  Leaderboard L = new Leaderboard();
  L.addScore(1,73); L.addScore(2,56); L.addScore(3,39); L.addScore(4,51); L.addScore(5,4);
  L.top(1)       -> 73   // highest single score
  L.reset(1);
  L.reset(2);
  L.addScore(2,51);
  L.top(3)       -> 141  // 51 + 51 + 39

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach keeps a HashMap of playerId -> score. addScore and reset are easy O(1) map updates.
For top(K), copy all current scores into a list, sort it descending, and sum the first K. Sorting all
n players on every top call costs O(n log n) per query, which is the obvious but slower part when top
is called frequently.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep the same HashMap of playerId -> score for O(1) addScore and reset. For top(K) we only need the K
largest scores, so push every score into a min-heap of capacity K (evict the smallest whenever size
exceeds K); the heap then holds exactly the top K and we sum it. That is O(n log K) per top call,
better than full sorting when K is small. (For very frequent top calls you could maintain a TreeMap of
score->count, but the heap approach is clean and within constraints here.)
*/

import java.util.*;

class DesignALeaderboard {

    static class Leaderboard {
        private final Map<Integer, Integer> scores = new HashMap<>(); // playerId -> total score

        Leaderboard() { }

        void addScore(int playerId, int score) {
            // Add to existing total, or create the player with this score.
            scores.merge(playerId, score, Integer::sum);
        }

        int top(int K) {
            // Min-heap holding the K highest scores seen so far.
            PriorityQueue<Integer> minHeap = new PriorityQueue<>();
            for (int s : scores.values()) {
                minHeap.offer(s);
                if (minHeap.size() > K) minHeap.poll(); // drop the smallest, keep top K
            }
            int sum = 0;
            for (int s : minHeap) sum += s; // sum the surviving top-K scores
            return sum;
        }

        void reset(int playerId) {
            scores.put(playerId, 0); // reset to zero (player stays known)
        }
    }

    public static void main(String[] args) {
        Leaderboard L = new Leaderboard();
        L.addScore(1, 73); L.addScore(2, 56); L.addScore(3, 39);
        L.addScore(4, 51); L.addScore(5, 4);
        System.out.println(L.top(1)); // 73
        L.reset(1);
        L.reset(2);
        L.addScore(2, 51);
        System.out.println(L.top(3)); // 141
    }
}

/* COMPLEXITY: addScore/reset O(1); top(K) O(n log K), space O(K) for the heap. TIPS/GOTCHAS: use a
   MIN-heap capped at K so you keep the LARGEST K; reset sets score to 0 rather than removing the
   player, matching the problem's guarantee that they remain on the board. */
