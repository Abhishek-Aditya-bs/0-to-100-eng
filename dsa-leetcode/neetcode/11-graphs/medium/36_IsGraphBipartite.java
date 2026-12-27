/*
Problem 36: Is Graph Bipartite?  [Graphs | Medium]
LeetCode: 785 - https://leetcode.com/problems/is-graph-bipartite/

--- PROBLEM STATEMENT ---
Given an undirected graph with n nodes (0..n-1) as an adjacency list graph[],
where graph[u] lists u's neighbors, determine if the graph is bipartite. A graph
is bipartite if its nodes can be split into two sets A and B such that every edge
connects a node in A to a node in B (no edge within the same set). The graph may
be disconnected and has no self-edges or parallel edges.

Constraints:
- 1 <= graph.length <= 100
- 0 <= graph[u].length < n; edges are symmetric (u in graph[v] iff v in graph[u]).

Example:
Input: graph = {{1,3},{0,2},{1,3},{0,2}}
Output: true
(Color set A = {0,2}, set B = {1,3}; every edge crosses sets.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try all 2^n ways of assigning each node to set A or B and check that no
edge has both endpoints in the same set. That's exponential and infeasible beyond
tiny graphs. There's no need to search the assignment space because coloring is
forced once you fix any starting node's color.

--- OPTIMAL (how I'd explain it in an interview) ---
A graph is bipartite iff it is 2-colorable iff it contains no odd-length cycle.
I run a BFS/DFS coloring: start each uncolored component by coloring its root
color 0, then color every neighbor with the opposite color. If I ever find a
neighbor already colored the SAME as the current node, an odd cycle exists and
the graph is not bipartite. I must loop over all nodes to handle disconnected
components. This is O(V+E) time and O(V) space.
*/

import java.util.*;

class IsGraphBipartite {

    public static boolean isBipartite(int[][] graph) {
        int n = graph.length;
        int[] color = new int[n];      // 0 = uncolored, 1 and -1 = the two sets
        // Arrays default to 0, meaning uncolored.

        for (int start = 0; start < n; start++) {
            if (color[start] != 0) continue;   // already handled in a prior component

            // BFS color this component starting at 'start'.
            Queue<Integer> q = new ArrayDeque<>();
            q.offer(start);
            color[start] = 1;

            while (!q.isEmpty()) {
                int u = q.poll();
                for (int v : graph[u]) {
                    if (color[v] == 0) {
                        color[v] = -color[u];  // opposite color of u
                        q.offer(v);
                    } else if (color[v] == color[u]) {
                        return false;          // same color on both ends -> odd cycle
                    }
                }
            }
        }
        return true;
    }

    public static void main(String[] args) {
        int[][] g1 = {{1,3},{0,2},{1,3},{0,2}};
        System.out.println("Bipartite: " + isBipartite(g1)); // true

        int[][] g2 = {{1,2,3},{0,2},{0,1,3},{0,2}};
        System.out.println("Bipartite: " + isBipartite(g2)); // false (triangle 0-1-2)
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V).
   TIPS/GOTCHAS: Don't forget disconnected components - loop over every node.
   Using {1,-1,0} colors lets you flip with negation and test "uncolored" as 0. */
