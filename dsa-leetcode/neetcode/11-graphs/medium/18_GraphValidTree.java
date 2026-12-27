/*
Problem 18: Graph Valid Tree  [Graphs | Medium]
LeetCode: 261 - https://leetcode.com/problems/graph-valid-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given n nodes labeled 0..n-1 and a list of undirected `edges` (each edges[i] = [a, b]),
return true if these edges form a valid tree. A graph is a valid tree iff it is fully
connected (every node reachable) AND contains no cycles.
Constraints: 1 <= n <= 2000; 0 <= edges.length <= 5000; no self-loops; no duplicate edges.

Example:
Input:  n = 5, edges = [[0,1],[0,2],[0,3],[1,4]]
Output: true
Counter: n = 5, edges = [[0,1],[1,2],[2,3],[1,3],[1,4]] -> false (cycle 1-2-3-1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could build an adjacency list, run a DFS/BFS from node 0 tracking parents to spot any
back edge (cycle), and afterward check that the traversal visited all n nodes
(connectivity). That's perfectly fine at O(n+e). The "brute" feel is just doing the two
checks separately and being careful not to flag the edge back to your parent as a cycle.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a tree on n nodes has EXACTLY n-1 edges and is connected. So first reject if
edges.length != n-1 (too few = disconnected, too many = guaranteed cycle). Given exactly
n-1 edges, the graph is a tree iff it is connected. I verify connectivity with Union-Find:
union every edge, and if I ever union two nodes already in the same set, there's a cycle ->
false. After processing, if all unions succeeded with n-1 edges, it's a valid tree. Nearly
O(n + e) with path compression + union by rank.
*/

import java.util.*;

class GraphValidTree {

    public boolean validTree(int n, int[][] edges) {
        // A tree must have exactly n-1 edges.
        if (edges.length != n - 1) return false;

        int[] parent = new int[n];
        int[] rank = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;

        // Union each edge; a union of already-connected nodes means a cycle.
        for (int[] e : edges) {
            if (!union(parent, rank, e[0], e[1])) return false; // cycle detected
        }
        // n-1 successful unions on n nodes => connected and acyclic.
        return true;
    }

    private int find(int[] parent, int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]]; // path compression
            x = parent[x];
        }
        return x;
    }

    // Returns false if a and b were already connected (would form a cycle).
    private boolean union(int[] parent, int[] rank, int a, int b) {
        int ra = find(parent, a), rb = find(parent, b);
        if (ra == rb) return false;
        if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; }
        parent[rb] = ra;
        if (rank[ra] == rank[rb]) rank[ra]++;
        return true;
    }

    public static void main(String[] args) {
        GraphValidTree s = new GraphValidTree();
        System.out.println(s.validTree(5, new int[][]{{0,1},{0,2},{0,3},{1,4}}));         // true
        System.out.println(s.validTree(5, new int[][]{{0,1},{1,2},{2,3},{1,3},{1,4}}));   // false
        System.out.println(s.validTree(4, new int[][]{{0,1},{2,3}}));                     // false (disconnected, wrong edge count)
    }
}

/* COMPLEXITY: Time ~O(n + e * α(n)), Space O(n).
   TIPS/GOTCHAS: The edges.length == n-1 check kills both "too many" (cycle) and "too few"
   (disconnected) early; then Union-Find only needs to catch a cycle. Edges are undirected. */
