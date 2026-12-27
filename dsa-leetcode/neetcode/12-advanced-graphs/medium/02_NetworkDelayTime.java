/*
Problem 02: Network Delay Time  [Advanced Graphs | Medium]
LeetCode: 743 - https://leetcode.com/problems/network-delay-time/

--- PROBLEM STATEMENT ---
You are given a network of n nodes labeled 1..n and a list of travel times as
directed edges times[i] = (u, v, w): a signal from u to v takes w time. We send a
signal from node k. Return the minimum time for ALL n nodes to receive the signal,
or -1 if some node can never receive it.
Constraints: 1 <= k <= n <= 100; 1 <= times.length <= 6000; edges directed,
1 <= w <= 100; all (u,v) pairs unique; no self loops.
Example:
  Input: times = [[2,1,1],[2,3,1],[3,4,1]], n = 4, k = 2
  Output: 2  (signal reaches node 4 last, at time 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Run Bellman-Ford: relax all E edges V-1 times so every shortest distance from k
settles. The answer is the max finite distance; if any node is still infinite,
return -1. This is O(V*E) ~ 100*6000 which is acceptable here, but it's the
heavier option and doesn't exploit the non-negative weights.

--- OPTIMAL (how I'd explain it in an interview) ---
Single-source shortest path with non-negative weights => Dijkstra from k. Build an
adjacency list, push (0, k) into a min-heap, and pop the closest unsettled node
each time, relaxing its outgoing edges. After the heap empties, the answer is the
maximum shortest distance across all nodes; if any node was never reached the
network can't be fully covered, return -1. Complexity O(E log V).
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

class NetworkDelayTime {

    public int networkDelayTime(int[][] times, int n, int k) {
        // adj[u] = list of {v, w} directed edges.
        List<int[]>[] adj = new List[n + 1];
        for (int i = 1; i <= n; i++) adj[i] = new ArrayList<>();
        for (int[] t : times) adj[t[0]].add(new int[]{t[1], t[2]});

        int[] dist = new int[n + 1];
        Arrays.fill(dist, Integer.MAX_VALUE);
        dist[k] = 0;

        // Min-heap of {distSoFar, node}.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[0] - b[0]);
        pq.offer(new int[]{0, k});

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int d = cur[0], u = cur[1];
            if (d > dist[u]) continue; // stale entry
            for (int[] e : adj[u]) {
                int v = e[0], w = e[1];
                if (d + w < dist[v]) {       // relax edge u -> v
                    dist[v] = d + w;
                    pq.offer(new int[]{dist[v], v});
                }
            }
        }

        // Answer = time for the LAST node to receive = max shortest distance.
        int ans = 0;
        for (int i = 1; i <= n; i++) {
            if (dist[i] == Integer.MAX_VALUE) return -1; // unreachable node
            ans = Math.max(ans, dist[i]);
        }
        return ans;
    }

    public static void main(String[] args) {
        NetworkDelayTime sol = new NetworkDelayTime();
        System.out.println(sol.networkDelayTime(new int[][]{{2, 1, 1}, {2, 3, 1}, {3, 4, 1}}, 4, 2)); // 2
        System.out.println(sol.networkDelayTime(new int[][]{{1, 2, 1}}, 2, 2)); // -1 (node 1 unreachable)
    }
}

/* COMPLEXITY: Time O(E log V), Space O(V + E).
   TIPS/GOTCHAS: Nodes are 1-indexed. Answer is the MAX of shortest distances, not
   a single target. Any unreachable node => -1. */
