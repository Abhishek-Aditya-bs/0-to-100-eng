/*
Problem 05: IPO  [Heap / Priority Queue | Hard]
LeetCode: 502 - https://leetcode.com/problems/ipo/

--- PROBLEM STATEMENT ---
LeetCode would like to work on some projects to maximize its capital before its IPO.
You are given k (max projects you can do), w (initial capital), and arrays profits
and capital where project i needs capital[i] to start and yields net profit
profits[i] (added to your capital). You can do at most k distinct projects in
sequence; each completed project's profit is added to your capital, making more
projects affordable. Return the maximum capital after finishing at most k projects.

Key constraints:
  - 1 <= k <= 10^5, 0 <= w <= 10^9.
  - 1 <= n <= 10^5, 0 <= profits[i] <= 10^4, 0 <= capital[i] <= 10^9.

Worked example:
  Input:  k=2, w=0, profits=[1,2,3], capital=[0,1,1]
  Output: 4
  Explanation: with w=0 only project 0 (capital 0) is affordable -> profit 1, w=1.
  Now projects 1 and 2 affordable; pick profit 3 -> w=4. Done 2 projects.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
At each of the k rounds, scan all n projects to find the affordable one with the
highest profit, do it, add its profit to capital, and mark it used. That's O(k*n)
scanning, which for k and n up to 10^5 is 10^10 operations - too slow. Trying all
orderings of project selection is even worse (exponential).

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy: at each step do the most profitable project currently affordable, because
profit only increases capital and never hurts future affordability. Sort projects by
required capital ascending. Keep a max-heap of profits. In each of k rounds, unlock
(push into the heap) every project whose capital <= current w, then pop the max
profit and add it to w. If no project is affordable (heap empty), stop early. Each
project is unlocked once, so it's O(n log n + k log n).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class IPO {

    public int findMaximizedCapital(int k, int w, int[] profits, int[] capital) {
        int n = profits.length;

        // Pair (capital, profit) and sort by required capital ascending so we can
        // unlock projects in order as our capital grows.
        int[][] projects = new int[n][2];
        for (int i = 0; i < n; i++) {
            projects[i][0] = capital[i];
            projects[i][1] = profits[i];
        }
        Arrays.sort(projects, (a, b) -> a[0] - b[0]);

        // Max-heap of profits among currently-affordable, not-yet-done projects.
        PriorityQueue<Integer> affordable = new PriorityQueue<>((a, b) -> b - a);
        int idx = 0; // next project (by capital) to consider unlocking

        for (int round = 0; round < k; round++) {
            // Unlock every project we can now afford with current capital w.
            while (idx < n && projects[idx][0] <= w) {
                affordable.offer(projects[idx][1]);
                idx++;
            }
            // If nothing is affordable, no further project can ever be done.
            if (affordable.isEmpty()) break;

            // Greedily take the highest profit available; it boosts capital.
            w += affordable.poll();
        }
        return w;
    }

    public static void main(String[] args) {
        IPO sol = new IPO();
        System.out.println(sol.findMaximizedCapital(2, 0,
                new int[]{1, 2, 3}, new int[]{0, 1, 1})); // 4
        System.out.println(sol.findMaximizedCapital(3, 0,
                new int[]{1, 2, 3}, new int[]{0, 1, 2})); // 6
    }
}

/* COMPLEXITY: Time O(n log n + k log n), Space O(n).
   TIPS/GOTCHAS: The sorted pointer idx is NOT reset each round - projects unlocked
   earlier stay in the heap. Break early when the heap empties to avoid wasted rounds. */
