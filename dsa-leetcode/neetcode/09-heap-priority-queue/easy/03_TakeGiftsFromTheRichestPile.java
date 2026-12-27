/*
Problem 03: Take Gifts From the Richest Pile  [Heap / Priority Queue | Easy]
LeetCode: 2558 - https://leetcode.com/problems/take-gifts-from-the-richest-pile/

--- PROBLEM STATEMENT ---
You are given an integer array gifts denoting the number of gifts in various piles.
Every second you do the following:
  1. Choose the pile with the maximum number of gifts.
  2. If there is more than one such pile, choose any.
  3. Reduce that pile to the floor of the square root of its current value.
Return the total number of gifts remaining after k seconds.

Constraints:
  - 1 <= gifts.length <= 10^3
  - 1 <= gifts[i] <= 10^9
  - 1 <= k <= 10^3

Example:
  Input:  gifts = [25,64,9,4,100], k = 4
  Output: 29
  Explanation: pick 100 -> 10, then 64 -> 8, then 25 -> 5, then 10 -> 3.
               Final piles [5,8,9,4,3] sum to 29.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach repeats k times: scan the whole array to locate the maximum
pile, replace it with floor(sqrt(value)), and continue. Each scan to find the max
is O(n), so k seconds cost O(k * n). After the loop I sum the array. With n and k
up to 1000 this is only ~10^6 operations and works, but the repeated linear max
search is the bottleneck. Space is O(1) beyond the input.

--- OPTIMAL (how I'd explain it in an interview) ---
Since we repeatedly need the single largest pile, a max-heap fits perfectly,
giving the max in O(log n). I load every pile into a max-heap, then k times poll
the top, push back floor(sqrt(top)), and repeat. Finally I drain the heap and add
everything up. Each of the k operations is O(log n), so total time is O(n + k log n),
which beats the linear-scan version. Note even 10^9 only takes ~16 sqrt steps to
reach 1, but k bounds the work regardless.
*/

import java.util.Collections;
import java.util.PriorityQueue;

class TakeGiftsFromTheRichestPile {

    public long pickGifts(int[] gifts, int k) {
        // Max-heap so we always grab the richest pile quickly.
        PriorityQueue<Integer> maxHeap = new PriorityQueue<>(Collections.reverseOrder());
        for (int g : gifts) maxHeap.offer(g);

        // k seconds: shrink the current richest pile to floor(sqrt(value)).
        for (int i = 0; i < k; i++) {
            int top = maxHeap.poll();
            maxHeap.offer((int) Math.sqrt(top)); // Math.sqrt then cast == floor for positives
        }

        // Sum what remains; use long since values can be near 10^9 each.
        long total = 0;
        for (int g : maxHeap) total += g;
        return total;
    }

    public static void main(String[] args) {
        TakeGiftsFromTheRichestPile sol = new TakeGiftsFromTheRichestPile();
        System.out.println(sol.pickGifts(new int[]{25, 64, 9, 4, 100}, 4)); // 29
        System.out.println(sol.pickGifts(new int[]{1, 1, 1, 1}, 4));        // 4
    }
}

/* COMPLEXITY: Time O(n + k log n), Space O(n) for the heap.
   TIPS/GOTCHAS: (int) Math.sqrt(x) gives the floor for non-negative x; use long for the
   sum (up to 1000 piles near 10^9 overflows int). A value of 1 stays 1 forever. */
