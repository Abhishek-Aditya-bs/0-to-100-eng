/*
Problem 14: Second Minimum Time to Reach Destination  [Advanced Graphs | Hard]
LeetCode: 2045 - https://leetcode.com/problems/second-minimum-time-to-reach-destination/

--- PROBLEM STATEMENT ---
A city has n nodes (1..n) connected by bidirectional edges. Each edge takes
'time' minutes to traverse. All nodes have traffic signals that toggle between
green and red every 'change' minutes (all synced, green at t=0). You may only
LEAVE a node when its signal is green; if you arrive during red, you wait until
green. Find the SECOND minimum time to travel from node 1 to node n. The second
minimum is the smallest time STRICTLY GREATER than the minimum time.
Constraints: 2 <= n <= 1e4; n-1 <= edges <= min(2e4, n(n-1)/2); 1 <= time,change <= 1e3.

Worked Example:
  Input:  n = 5, edges = [[1,2],[1,3],[1,4],[3,4],[4,5]], time = 3, change = 5
  Output: 13
  (Min time is 6 via 1->4->5; second min is 13 because of a red-light wait.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea enumerates all paths from 1 to n, computes each path's actual
travel time (including waiting for green at every node), sorts the distinct
times, and picks the second smallest. The number of paths is exponential, so
this blows up. Even a modified Dijkstra that tracks many distances per node is
overkill since edge weights are uniform (each edge = same 'time').

--- OPTIMAL (how I'd explain it in an interview) ---
Because every edge has the SAME weight, the time of a path depends only on its
number of edges (plus signal waits). So we want the smallest and second-smallest
EDGE COUNT to reach n - a plain BFS, but tracking the two smallest distinct
distances per node (dist1[v], dist2[v]). The second-minimum number of edges is
always either min+1 or min+2 (you can bounce off a neighbor to add 2, or there's
an alternate path of length min+1). Once we know the number of edges k for the
second-min path, we simulate the signal: at each step, if the current time falls
in a red interval, wait for green, then add 'time'.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

class SecondMinimumTimeToReachDestination {

    public int secondMinimum(int n, int[][] edges, int time, int change) {
        // Build adjacency list (1-indexed).
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i <= n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) {
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }

        // dist1 = fewest edges to reach node, dist2 = second-fewest (strictly larger).
        int[] dist1 = new int[n + 1];
        int[] dist2 = new int[n + 1];
        Arrays.fill(dist1, Integer.MAX_VALUE);
        Arrays.fill(dist2, Integer.MAX_VALUE);
        dist1[1] = 0;

        // BFS layering by edge count.
        Queue<int[]> q = new ArrayDeque<>(); // {node, edgeCount}
        q.add(new int[]{1, 0});
        while (!q.isEmpty()) {
            int[] cur = q.poll();
            int u = cur[0], d = cur[1];
            for (int v : adj.get(u)) {
                int nd = d + 1;
                if (nd < dist1[v]) {              // found a new best
                    dist1[v] = nd;
                    q.add(new int[]{v, nd});
                } else if (nd > dist1[v] && nd < dist2[v]) { // strictly second-best
                    dist2[v] = nd;
                    q.add(new int[]{v, nd});
                }
            }
        }

        // We now know the second-min number of edges to reach n. Simulate signals.
        int edgesToTake = dist2[n];
        int t = 0;
        for (int i = 0; i < edgesToTake; i++) {
            // If we are in a red phase, wait until the next green.
            if ((t / change) % 2 == 1) {
                t = (t / change + 1) * change;   // jump to next green start
            }
            t += time;                           // traverse one edge
        }
        return t;
    }

    public static void main(String[] args) {
        SecondMinimumTimeToReachDestination s = new SecondMinimumTimeToReachDestination();
        int[][] e1 = {{1,2},{1,3},{1,4},{3,4},{4,5}};
        System.out.println(s.secondMinimum(5, e1, 3, 5)); // 13
        int[][] e2 = {{1,2}};
        System.out.println(s.secondMinimum(2, e2, 3, 2)); // 11
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V + E).
   TIPS/GOTCHAS: Uniform edge weights -> BFS, not Dijkstra. Track two distinct
   distances per node. "Second minimum" must be STRICTLY greater than minimum. */
