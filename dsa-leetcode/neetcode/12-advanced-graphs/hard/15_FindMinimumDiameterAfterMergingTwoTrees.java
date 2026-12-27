/*
Problem 15: Find Minimum Diameter After Merging Two Trees  [Advanced Graphs | Hard]
LeetCode: 3203 - https://leetcode.com/problems/find-minimum-diameter-after-merging-two-trees/

--- PROBLEM STATEMENT ---
You are given two undirected trees with n and m nodes respectively, described by
edge lists edges1 and edges2. You must connect ONE node from the first tree to
ONE node from the second tree with a single new edge, merging them into one
tree. Return the MINIMUM possible diameter of the resulting merged tree. (The
diameter of a tree is the number of edges on the longest path between any two
nodes.)
Constraints: 1 <= n, m <= 1e5; edges1.length = n-1; edges2.length = m-1; valid trees.

Worked Example:
  Input:  edges1 = [[0,1],[0,2],[0,3]], edges2 = [[0,1]]
  Output: 3
  (d1 = 2, d2 = 1; merging optimally at centers gives max(2, 1, ceil(2/2)+ceil(1/2)+1) = 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive solution tries every pair (u in tree1, v in tree2), adds the edge, and
recomputes the diameter of the merged tree from scratch. Computing a tree's
diameter is O(V); doing it for n*m pairs gives O(n*m*(n+m)) which is far too slow
for 1e5-node trees.

--- OPTIMAL (how I'd explain it in an interview) ---
First compute each tree's diameter d1 and d2 independently (two BFS / DFS passes,
or the classic farthest-then-farthest trick). To minimize the merged diameter we
should connect each tree at its CENTER, because connecting at the center makes
the deepest reach from the join point equal to the tree's radius = ceil(d/2). The
new longest path that crosses the bridge is ceil(d1/2) + ceil(d2/2) + 1 (the +1
is the bridge edge). The merged diameter is also bounded below by each original
diameter, so the answer is max(d1, d2, ceil(d1/2) + ceil(d2/2) + 1).
*/

import java.util.ArrayList;
import java.util.List;

class FindMinimumDiameterAfterMergingTwoTrees {

    public int minimumDiameterAfterMerge(int[][] edges1, int[][] edges2) {
        int d1 = treeDiameter(edges1);
        int d2 = treeDiameter(edges2);
        // Connect at centers: each contributes its radius = ceil(d/2); +1 for the bridge.
        int crossing = (d1 + 1) / 2 + (d2 + 1) / 2 + 1;
        return Math.max(Math.max(d1, d2), crossing);
    }

    // Diameter (edge count of longest path) via two-pass farthest-node BFS/DFS.
    private int treeDiameter(int[][] edges) {
        int n = edges.length + 1;          // tree with E edges has E+1 nodes
        if (n == 1) return 0;              // single node, no edges
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) {
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }
        // Pass 1: from node 0, find farthest node 'a'.
        int[] r1 = farthest(adj, 0, n);
        // Pass 2: from 'a', the farthest distance is the diameter.
        int[] r2 = farthest(adj, r1[0], n);
        return r2[1];                      // distance = diameter
    }

    // Returns {farthestNode, distanceToIt} using iterative DFS to avoid stack overflow.
    private int[] farthest(List<List<Integer>> adj, int src, int n) {
        int[] dist = new int[n];
        java.util.Arrays.fill(dist, -1);
        java.util.ArrayDeque<Integer> stack = new java.util.ArrayDeque<>();
        dist[src] = 0;
        stack.push(src);
        int best = src, bestDist = 0;
        while (!stack.isEmpty()) {
            int u = stack.pop();
            if (dist[u] > bestDist) { bestDist = dist[u]; best = u; }
            for (int v : adj.get(u)) {
                if (dist[v] == -1) {
                    dist[v] = dist[u] + 1;
                    stack.push(v);
                }
            }
        }
        return new int[]{best, bestDist};
    }

    public static void main(String[] args) {
        FindMinimumDiameterAfterMergingTwoTrees s = new FindMinimumDiameterAfterMergingTwoTrees();
        int[][] e1 = {{0,1},{0,2},{0,3}};
        int[][] e2 = {{0,1}};
        System.out.println(s.minimumDiameterAfterMerge(e1, e2)); // 3
        int[][] e3 = {{0,1},{0,2},{0,3},{2,4},{2,5},{3,6},{2,7}};
        int[][] e4 = {{0,1},{0,2},{0,3},{2,4},{2,5},{3,6},{2,7}};
        System.out.println(s.minimumDiameterAfterMerge(e3, e4)); // 5
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n + m).
   TIPS/GOTCHAS: Connect at tree centers -> radius = ceil(d/2). Answer floors at
   max(d1, d2). Use iterative DFS/BFS; recursion can overflow at 1e5 nodes. */
