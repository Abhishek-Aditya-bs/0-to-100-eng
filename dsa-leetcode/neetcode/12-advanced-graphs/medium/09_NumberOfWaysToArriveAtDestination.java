/*
Problem 09: Number of Ways to Arrive at Destination  [Advanced Graphs | Medium]
LeetCode: 1976 - https://leetcode.com/problems/number-of-ways-to-arrive-at-destination/

--- PROBLEM STATEMENT ---
You are in a city of n intersections (0..n-1) connected by bidirectional roads
roads[i] = [u, v, time] (time to travel that road). You start at intersection 0 and
want to reach n-1 in the SHORTEST possible time. Return the number of ways you can
arrive at n-1 in that shortest time, modulo 1e9+7. It is guaranteed there is at
least one path from 0 to n-1.
Constraints: 1 <= n <= 200; n-1 <= roads.length <= n*(n-1)/2; roads distinct,
no self loops; 1 <= time <= 10^9.
Example:
  Input: n=7, roads=[[0,6,7],[0,1,2],[1,2,3],[1,3,3],[6,3,3],[3,5,1],[6,5,1],[2,5,1],[0,4,5],[4,6,2]]
  Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all paths from 0 to n-1 (e.g. DFS), record each path's total time, find
the minimum time, then count how many paths hit it. The number of paths is
exponential, so this is infeasible even for n=200. We need to fold the counting
into a single shortest-path pass.

--- OPTIMAL (how I'd explain it in an interview) ---
Run Dijkstra from node 0 while carrying a ways[] counter. When we relax an edge and
find a STRICTLY shorter distance to v, we set ways[v] = ways[u] (this path subsumes
the previous count). When we find an EQUAL shortest distance, we ADD: ways[v] =
(ways[v] + ways[u]) % MOD, since another distinct shortest route reaches v. ways[0]
starts at 1. ways[n-1] is the answer. Use long for distances (time up to 1e9 sums)
and take counts mod 1e9+7. Complexity O(E log V).
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

class NumberOfWaysToArriveAtDestination {

    public int countPaths(int n, int[][] roads) {
        final int MOD = 1_000_000_007;
        List<long[]>[] adj = new List[n]; // adj[u] = {v, time}
        for (int i = 0; i < n; i++) adj[i] = new ArrayList<>();
        for (int[] r : roads) {
            adj[r[0]].add(new long[]{r[1], r[2]});
            adj[r[1]].add(new long[]{r[0], r[2]}); // bidirectional
        }

        long[] dist = new long[n];
        Arrays.fill(dist, Long.MAX_VALUE);
        long[] ways = new long[n];
        dist[0] = 0;
        ways[0] = 1; // one way to be at the start

        // Min-heap of {distSoFar, node}.
        PriorityQueue<long[]> pq = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        pq.offer(new long[]{0, 0});

        while (!pq.isEmpty()) {
            long[] cur = pq.poll();
            long d = cur[0];
            int u = (int) cur[1];
            if (d > dist[u]) continue; // stale entry
            for (long[] e : adj[u]) {
                int v = (int) e[0];
                long nd = d + e[1];
                if (nd < dist[v]) {
                    // Found a strictly shorter route -> inherit u's way count.
                    dist[v] = nd;
                    ways[v] = ways[u];
                    pq.offer(new long[]{nd, v});
                } else if (nd == dist[v]) {
                    // Another shortest route of equal length -> accumulate counts.
                    ways[v] = (ways[v] + ways[u]) % MOD;
                }
            }
        }
        return (int) ways[n - 1];
    }

    public static void main(String[] args) {
        NumberOfWaysToArriveAtDestination sol = new NumberOfWaysToArriveAtDestination();
        System.out.println(sol.countPaths(7, new int[][]{
                {0, 6, 7}, {0, 1, 2}, {1, 2, 3}, {1, 3, 3}, {6, 3, 3},
                {3, 5, 1}, {6, 5, 1}, {2, 5, 1}, {0, 4, 5}, {4, 6, 2}})); // 4
        System.out.println(sol.countPaths(2, new int[][]{{1, 0, 10}})); // 1
    }
}

/* COMPLEXITY: Time O(E log V), Space O(V + E).
   TIPS/GOTCHAS: Carry ways[] in Dijkstra: '<' resets the count, '==' adds. Distances
   need long (times up to 1e9 sum up); counts are mod 1e9+7. */
