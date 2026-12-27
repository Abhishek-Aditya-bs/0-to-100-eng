/*
Problem 12: Reorder Routes to Make All Paths Lead to The City Zero  [Graphs | Medium]
LeetCode: 1466 - https://leetcode.com/problems/reorder-routes-to-make-all-paths-lead-to-the-city-zero/

--- PROBLEM STATEMENT ---
There are n cities numbered 0..n-1 and n-1 roads. `connections[i] = [a, b]` is a one-way
road from a to b. The roads form a tree if directions are ignored (every city can reach
0 if roads were two-way). Reorient the minimum number of roads so that every city can
reach city 0. Return that minimum number of edge reversals.
Constraints: 2 <= n <= 5*10^4; connections.length == n-1; the underlying graph is a tree.

Example:
Input:  n = 6, connections = [[0,1],[1,3],[2,3],[4,0],[4,5]]
Output: 3
(Reverse edges 0->1, 1->3, 4->5 so all roads eventually point toward city 0.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each city I could try to find its path to 0 and count how many edges along the way
point the wrong direction, summing it up. But paths overlap heavily and recomputing them
per node is wasteful, giving roughly O(n^2). It also needs care to avoid double counting
shared edges. Not ideal for 5*10^4 nodes.

--- OPTIMAL (how I'd explain it in an interview) ---
Treat the tree as undirected but remember each original edge's direction. Do one
BFS/DFS from city 0 outward. As I walk from a parent to a child, if the original road
went parent->child, that road points AWAY from 0 and must be reversed (+1). If it went
child->parent, it already points toward 0 (cost 0). Summing this over the single
traversal gives the answer in O(n). I store each neighbor with a flag "is this a real
forward edge" to know the cost.
*/

import java.util.*;

class ReorderRoutesToMakeAllPathsLeadToTheCityZero {

    public int minReorder(int n, int[][] connections) {
        // adj.get(u) holds {v, sign}: sign=1 means original edge was u->v (forward / costs to reverse).
        List<List<int[]>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] c : connections) {
            adj.get(c[0]).add(new int[]{c[1], 1}); // real direction a->b
            adj.get(c[1]).add(new int[]{c[0], 0}); // virtual reverse b->a, no cost
        }

        int reversals = 0;
        boolean[] visited = new boolean[n];
        Deque<Integer> queue = new ArrayDeque<>();
        queue.add(0);
        visited[0] = true;

        // BFS outward from city 0.
        while (!queue.isEmpty()) {
            int node = queue.poll();
            for (int[] edge : adj.get(node)) {
                int next = edge[0], sign = edge[1];
                if (!visited[next]) {
                    // Walking away from 0: a forward edge (sign=1) points the wrong way.
                    reversals += sign;
                    visited[next] = true;
                    queue.add(next);
                }
            }
        }
        return reversals;
    }

    public static void main(String[] args) {
        ReorderRoutesToMakeAllPathsLeadToTheCityZero s =
                new ReorderRoutesToMakeAllPathsLeadToTheCityZero();
        System.out.println(s.minReorder(6,
                new int[][]{{0,1},{1,3},{2,3},{4,0},{4,5}})); // 3
        System.out.println(s.minReorder(5,
                new int[][]{{1,0},{1,2},{3,2},{3,4}}));        // 2
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Build the graph undirected but tag each edge's true direction; an edge
   counts only when traversed in the away-from-0 direction. Use visited to avoid cycling. */
