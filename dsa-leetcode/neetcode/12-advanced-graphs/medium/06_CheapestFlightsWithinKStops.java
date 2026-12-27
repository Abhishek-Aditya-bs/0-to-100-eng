/*
Problem 06: Cheapest Flights Within K Stops  [Advanced Graphs | Medium]
LeetCode: 787 - https://leetcode.com/problems/cheapest-flights-within-k-stops/

--- PROBLEM STATEMENT ---
There are n cities (0..n-1) and flights[i] = [from, to, price] (directed). Given
src, dst and an integer k, return the cheapest price to fly from src to dst using
AT MOST k stops (i.e. at most k+1 edges). If there is no such route, return -1.
Constraints: 1 <= n <= 100; 0 <= flights.length <= n*(n-1); flights distinct;
0 <= src, dst, k < n; src != dst; 1 <= price <= 10^4.
Example:
  Input: n=4, flights=[[0,1,100],[1,2,100],[2,0,100],[1,3,600],[2,3,200]], src=0, dst=3, k=1
  Output: 700  (0->1->3 = 700; 0->1->2->3 = 400 but uses 2 stops > k)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
DFS/BFS exploring all routes from src, tracking accumulated cost and stop count,
pruning when stops exceed k, and taking the min cost reaching dst. Without strong
memoization the branching is exponential. Plain Dijkstra by cost alone is WRONG
here because the cheapest route may exceed the stop limit, so you can't greedily
finalize nodes purely by price.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a bounded Bellman-Ford: relax all edges exactly k+1 times. Keep a dist array;
on each round, compute new distances from a SNAPSHOT of the previous round so each
relaxation adds at most one more edge — guaranteeing the stop constraint. After
k+1 rounds, dist[dst] is the cheapest price within k stops (or -1). The snapshot is
the key trick: it prevents using two edges in a single round. Complexity
O(k * E). (A BFS layer-by-layer or state Dijkstra on (node, stops) also works.)
*/

import java.util.Arrays;

class CheapestFlightsWithinKStops {

    public int findCheapestPrice(int n, int[][] flights, int src, int dst, int k) {
        int[] dist = new int[n];
        Arrays.fill(dist, Integer.MAX_VALUE);
        dist[src] = 0;

        // Relax all edges k+1 times (k stops => up to k+1 edges).
        for (int i = 0; i <= k; i++) {
            // Snapshot prior round so each round adds at most ONE edge to any path.
            int[] tmp = dist.clone();
            for (int[] f : flights) {
                int u = f[0], v = f[1], price = f[2];
                if (dist[u] == Integer.MAX_VALUE) continue; // u not yet reachable this round
                if (dist[u] + price < tmp[v]) {
                    tmp[v] = dist[u] + price;
                }
            }
            dist = tmp; // commit this round's relaxations
        }
        return dist[dst] == Integer.MAX_VALUE ? -1 : dist[dst];
    }

    public static void main(String[] args) {
        CheapestFlightsWithinKStops sol = new CheapestFlightsWithinKStops();
        System.out.println(sol.findCheapestPrice(4,
                new int[][]{{0, 1, 100}, {1, 2, 100}, {2, 0, 100}, {1, 3, 600}, {2, 3, 200}},
                0, 3, 1)); // 700
        System.out.println(sol.findCheapestPrice(3,
                new int[][]{{0, 1, 100}, {1, 2, 100}, {0, 2, 500}}, 0, 2, 1)); // 200
    }
}

/* COMPLEXITY: Time O(k * E), Space O(n).
   TIPS/GOTCHAS: The SNAPSHOT (clone) per round is mandatory — relaxing in place lets
   one round chain multiple edges and violate the stop limit. k stops = k+1 edges. */
