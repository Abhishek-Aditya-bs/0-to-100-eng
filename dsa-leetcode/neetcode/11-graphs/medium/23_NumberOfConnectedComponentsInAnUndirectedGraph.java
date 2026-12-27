/*
Problem 23: Number of Connected Components In An Undirected Graph  [Graphs | Medium]
LeetCode: 323 - https://leetcode.com/problems/number-of-connected-components-in-an-undirected-graph/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have a graph of n nodes labeled 0..n-1. You are given an integer n and a list of edges,
where edges[i] = [a, b] indicates an undirected edge between nodes a and b. Return the number
of connected components in the graph.
Constraints: 1 <= n <= 2000, 0 <= edges.length <= 5000, edges[i].length == 2,
0 <= a, b < n, a != b, no duplicate edges.

Example:
  Input: n = 5, edges = [[0,1],[1,2],[3,4]]
  Output: 2
  (Component {0,1,2} and component {3,4}.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build an adjacency list and run a DFS/BFS from every unvisited node, incrementing a counter
each time a fresh traversal starts; each traversal marks every reachable node visited. This
is actually O(n + E) and perfectly fine, but the "naive" framing is repeatedly scanning all
edges to test reachability between pairs, which would be O(n^2 + n*E). Space is O(n + E) for
the adjacency list and visited set.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Union-Find (Disjoint Set Union). Start with n components, then for each edge union its
two endpoints; every successful union (merging two previously separate sets) reduces the
component count by one. With path compression and union by rank each operation is nearly
O(1) (inverse Ackermann), so the whole thing is ~O(n + E). The final count is the number of
distinct roots. This avoids building an adjacency list and answers incrementally.
*/

class NumberOfConnectedComponentsInAnUndirectedGraph {
    private int[] parent;
    private int[] rank;

    public int countComponents(int n, int[][] edges) {
        parent = new int[n];
        rank = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i; // each node its own component
        int components = n;

        for (int[] e : edges) {
            // each successful merge of two different sets removes one component
            if (union(e[0], e[1])) components--;
        }
        return components;
    }

    // find with path compression
    private int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]]; // halve the path
            x = parent[x];
        }
        return x;
    }

    // union by rank; returns true if two distinct sets were merged
    private boolean union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra == rb) return false; // already connected, no merge
        if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; }
        parent[rb] = ra;
        if (rank[ra] == rank[rb]) rank[ra]++;
        return true;
    }

    public static void main(String[] args) {
        NumberOfConnectedComponentsInAnUndirectedGraph sol = new NumberOfConnectedComponentsInAnUndirectedGraph();
        System.out.println(sol.countComponents(5, new int[][]{{0,1},{1,2},{3,4}}));       // expected 2
        System.out.println(sol.countComponents(5, new int[][]{{0,1},{1,2},{2,3},{3,4}})); // expected 1
    }
}

/* COMPLEXITY: Time ~O(n + E * alpha(n)), Space O(n).
   TIPS/GOTCHAS: Start the count at n and decrement only on a SUCCESSFUL union. Path
   compression + union by rank keep operations near O(1); DFS over an adjacency list also works. */
