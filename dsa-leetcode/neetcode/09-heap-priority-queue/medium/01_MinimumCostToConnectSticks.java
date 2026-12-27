/*
Problem 01: Minimum Cost to Connect Sticks  [Heap / Priority Queue | Medium]
LeetCode: 1167 - https://leetcode.com/problems/minimum-cost-to-connect-sticks/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have some sticks with positive integer lengths given in array `sticks`. You can connect
any two sticks of lengths x and y into one stick of length (x + y); the cost of this connection
is exactly (x + y). You must connect all the sticks into a single stick. Return the MINIMUM
total cost to do so.
Constraints: 1 <= sticks.length <= 10^4; 1 <= sticks[i] <= 10^4.
Example:
  Input:  sticks = [2,4,3]
  Output: 14
  Explanation: connect 2 & 3 -> cost 5 (have [5,4]); connect 5 & 4 -> cost 9. Total 5 + 9 = 14.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every possible order of pairing sticks and take the cheapest. Each connection reduces the
count by one, and the choice of which two to merge at every step branches combinatorially, so
exploring all orders is factorial — roughly O(n!) time, which is hopeless for n up to 10^4.
Even a simpler "always scan for two smallest with a linear scan each round" is O(n^2). We need
something that always merges the two smallest cheaply.

--- OPTIMAL (how I'd explain it in an interview) ---
This is exactly Huffman-coding / optimal-merge-pattern logic: a stick's length gets added into
the running cost once per merge it participates in, so smaller sticks should be merged earliest
(they survive more merges) — i.e., greedily always combine the two SHORTEST sticks. A min-heap
gives the two smallest in O(log n); push their sum back and add it to the total. Repeat until one
stick remains. The greedy "merge two smallest" choice is provably optimal for total connection cost.
*/

import java.util.PriorityQueue;

class MinimumCostToConnectSticks {
    public int connectSticks(int[] sticks) {
        // Min-heap so poll() always returns the current shortest stick.
        PriorityQueue<Integer> minHeap = new PriorityQueue<>();
        for (int s : sticks) minHeap.offer(s);      // load all sticks O(n log n)

        int totalCost = 0;
        // Keep merging until a single stick remains.
        while (minHeap.size() > 1) {
            int a = minHeap.poll();                  // two shortest available
            int b = minHeap.poll();
            int cost = a + b;                        // cost of this connection
            totalCost += cost;                       // accumulate into answer
            minHeap.offer(cost);                     // merged stick re-enters the pool
        }
        return totalCost;                            // 0 if only one stick (no connection needed)
    }

    public static void main(String[] args) {
        MinimumCostToConnectSticks sol = new MinimumCostToConnectSticks();
        System.out.println(sol.connectSticks(new int[]{2, 4, 3}));        // 14
        System.out.println(sol.connectSticks(new int[]{1, 8, 3, 5}));     // 30
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n) for the heap.
   TIPS/GOTCHAS: Greedy on two-smallest is optimal (Huffman). A single stick costs 0. Watch
   that the running merged value can grow large, but int suffices within these constraints. */
