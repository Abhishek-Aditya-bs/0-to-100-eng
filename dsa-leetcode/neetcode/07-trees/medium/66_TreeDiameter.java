/*
Problem 66: Tree Diameter  [Trees | Medium]
LeetCode: 1245 - https://leetcode.com/problems/tree-diameter/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
The diameter of an undirected tree is the number of edges in the longest path between
any two nodes in the tree. Given an undirected tree with n nodes labeled 0..n-1, given
as a list of edges (edges[i] = [u, v] means there is an undirected edge between u and v),
return the diameter of the tree.

Constraints:
 - n = edges.length + 1; 0 <= n <= 10^4.
 - The given edges form a valid tree (connected, acyclic).

Example:
  Input:  edges = [[0,1],[0,2]]
  Output: 2
  Explanation: The longest path is 1 - 0 - 2, which has 2 edges.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Run a BFS/DFS from every node to compute the farthest reachable node from each, taking
the maximum distance found over all sources. Each search is O(n), repeated for n sources,
giving O(n^2) time. Correct but quadratic, which is too slow for n up to 10^4 and wastes
the tree structure.

--- OPTIMAL (how I'd explain it in an interview) ---
Two clean linear approaches. (A) Two-pass BFS: from any node find the farthest node x;
from x find the farthest node y; the distance x->y is the diameter (classic tree result).
(B) Single DFS: for each node compute the two longest downward branch lengths to leaves;
the best path THROUGH that node is the sum of its top-two child depths, and the global
max over all nodes is the diameter. I'll use the single-DFS approach: O(n) time, O(n) space.
*/

import java.util.*;

class TreeDiameter {

    private List<List<Integer>> adj; // adjacency list of the undirected tree
    private int diameter;            // max edges on any path found

    public int treeDiameter(int[][] edges) {
        int n = edges.length + 1;
        adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) {       // undirected -> add both directions
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }
        diameter = 0;
        if (n > 0) dfs(0, -1);        // start from node 0; -1 = no parent
        return diameter;
    }

    // Returns the longest downward path length (in edges) from `node` to any leaf,
    // while updating the global diameter via the top-two child depths through `node`.
    private int dfs(int node, int parent) {
        int max1 = 0, max2 = 0; // two largest child-branch depths
        for (int next : adj.get(node)) {
            if (next == parent) continue;       // don't walk back up
            int depth = dfs(next, node) + 1;     // +1 for the edge to this child
            if (depth > max1) { max2 = max1; max1 = depth; }
            else if (depth > max2) { max2 = depth; }
        }
        // Best path passing through this node = its two deepest branches combined.
        diameter = Math.max(diameter, max1 + max2);
        return max1; // longest single downward branch for the caller
    }

    public static void main(String[] args) {
        TreeDiameter sol = new TreeDiameter();

        // Example 1: 1 - 0 - 2  => diameter 2
        System.out.println("Example 1 -> " + sol.treeDiameter(new int[][]{{0,1},{0,2}})); // 2

        // Example 2: path/star giving diameter 4
        //   0-1, 1-2, 2-3, 1-4, 4-5  => longest 3-2-1-4-5 = 4 edges
        int[][] e2 = {{0,1},{1,2},{2,3},{1,4},{4,5}};
        System.out.println("Example 2 -> " + new TreeDiameter().treeDiameter(e2)); // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for adjacency list + recursion stack.
   TIPS/GOTCHAS: Diameter is counted in EDGES, not nodes. In the DFS, return only the
   single longest branch (max1) to the parent, but update the answer with max1+max2.
   Skip the parent neighbor to avoid revisiting in the undirected graph. Handle n==0. */
