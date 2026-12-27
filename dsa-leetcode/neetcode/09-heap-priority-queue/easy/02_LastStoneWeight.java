/*
Problem 02: Last Stone Weight  [Heap / Priority Queue | Easy]
LeetCode: 1046 - https://leetcode.com/problems/last-stone-weight/

--- PROBLEM STATEMENT ---
You are given an array of integers stones where stones[i] is the weight of the
ith stone. We play a game: on each turn we choose the two heaviest stones and
smash them together. Suppose the heaviest two have weights x and y with x <= y:
  - If x == y, both stones are destroyed.
  - If x != y, the stone of weight x is destroyed and the stone of weight y has
    new weight y - x.
At the end of the game there is at most one stone left. Return the weight of the
last remaining stone, or 0 if there are no stones left.

Constraints:
  - 1 <= stones.length <= 30
  - 1 <= stones[i] <= 1000

Example:
  Input:  stones = [2,7,4,1,8,1]
  Output: 1
  Explanation: smash 7,8 -> 1; [2,4,1,1,1]. smash 2,4 -> 2; [2,1,1,1].
               smash 2,1 -> 1; [1,1,1]. smash 1,1 -> 0; [1]. Last stone = 1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach scans the array each round to find the two largest values,
removes them, computes the difference, and reinserts the leftover (if nonzero).
Finding the top two by linear scan is O(n) per round, and we can run up to n
rounds, giving O(n^2) time. For the tiny constraints here this passes, but it
repeatedly re-scans the whole collection, which is the inefficiency we want to
remove. Space is O(1) beyond the input.

--- OPTIMAL (how I'd explain it in an interview) ---
We always need the two heaviest stones, which is exactly what a max-heap gives in
O(log n). I push all stones into a max-heap, then repeatedly poll the top two
(y >= x). If they differ I push back y - x; if equal both vanish. I loop until at
most one stone remains, then return its weight or 0 if empty. Each smash is two
polls plus maybe one push, all O(log n), for O(n log n) total.
*/

import java.util.Collections;
import java.util.PriorityQueue;

class LastStoneWeight {

    public int lastStoneWeight(int[] stones) {
        // Max-heap so the largest stone is always at the root.
        PriorityQueue<Integer> maxHeap = new PriorityQueue<>(Collections.reverseOrder());
        for (int s : stones) maxHeap.offer(s);

        while (maxHeap.size() > 1) {
            int y = maxHeap.poll();     // heaviest
            int x = maxHeap.poll();     // second heaviest (x <= y)
            if (y != x) {
                maxHeap.offer(y - x);   // leftover goes back in
            }
            // if equal, both destroyed -> push nothing
        }

        return maxHeap.isEmpty() ? 0 : maxHeap.peek();
    }

    public static void main(String[] args) {
        LastStoneWeight sol = new LastStoneWeight();
        System.out.println(sol.lastStoneWeight(new int[]{2, 7, 4, 1, 8, 1})); // 1
        System.out.println(sol.lastStoneWeight(new int[]{1}));                // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n) for the heap.
   TIPS/GOTCHAS: use Collections.reverseOrder() for a max-heap; remember to push back
   only when y != x, and handle the empty-heap case returning 0. */
