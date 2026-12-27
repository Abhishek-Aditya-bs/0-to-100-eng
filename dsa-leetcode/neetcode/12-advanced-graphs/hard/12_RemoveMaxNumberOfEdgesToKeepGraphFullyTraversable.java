/*
Problem 12: Remove Max Number of Edges to Keep Graph Fully Traversable  [Advanced Graphs | Hard]
LeetCode: 1579 - https://leetcode.com/problems/remove-max-number-of-edges-to-keep-graph-fully-traversable/

--- PROBLEM STATEMENT ---
An undirected graph of n nodes. Edges are given as edges[i] = [type, u, v]:
  type 1 = usable by Alice only, type 2 = Bob only, type 3 = both Alice and Bob.
Find the maximum number of edges you can remove so that the graph is still
fully traversable by BOTH Alice and Bob (each can reach every node using their
allowed edges). Return -1 if it is impossible for both to traverse fully.
Constraints: 1 <= n <= 1e5; 1 <= edges.length <= min(1e5, 3*n*(n-1)/2).

Worked Example:
  Input:  n = 4, edges = [[3,1,2],[3,2,3],[1,1,3],[1,2,4],[1,1,2],[2,3,4]]
  Output: 2
  (Keep the two type-3 edges + one type-1 + one type-2; remove 2 redundant.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach tries all subsets of edges to keep and checks, for each subset,
whether both Alice and Bob have a connected spanning structure - exponential in
the number of edges and totally infeasible. Even removing edges one at a time
and re-running connectivity checks is O(E^2 * alpha) with redundant work.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a Union-Find / minimum-spanning-forest problem. To keep the graph fully
traversable we need exactly n-1 useful edges per person. Process type-3 (shared)
edges FIRST in a combined DSU - they help both, so they're maximally valuable;
count an edge as "used" only if it connects two previously separate components.
Then clone that DSU state into an Alice-DSU and a Bob-DSU and add their
respective type-1 and type-2 edges, counting used edges. The total edges removed
= totalEdges - usedEdges. If after everything either Alice's or Bob's DSU is not
a single component, return -1.
*/

class RemoveMaxNumberOfEdgesToKeepGraphFullyTraversable {

    // Simple Union-Find with a component counter.
    static class DSU {
        int[] parent;
        int components;
        DSU(int n) {
            parent = new int[n + 1];
            for (int i = 0; i <= n; i++) parent[i] = i;
            components = n + 1;        // slots 0..n; slot 0 is unused but counted
        }
        DSU(DSU other) {              // copy constructor to fork shared state
            parent = other.parent.clone();
            components = other.components;
        }
        int find(int x) {
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
            return x;
        }
        // returns true if this edge actually merged two components (i.e. it's needed)
        boolean union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return false;
            parent[ra] = rb;
            components--;
            return true;
        }
    }

    public int maxNumEdgesToRemove(int n, int[][] edges) {
        DSU shared = new DSU(n);
        int used = 0;

        // Step 1: add all type-3 edges first (benefit both Alice and Bob).
        for (int[] e : edges) {
            if (e[0] == 3) {
                if (shared.union(e[1], e[2])) used++;
            }
        }

        // Step 2: fork the shared DSU for Alice and Bob.
        DSU alice = new DSU(shared);
        DSU bob = new DSU(shared);

        // Step 3: add type-1 (Alice) and type-2 (Bob) edges on top.
        for (int[] e : edges) {
            if (e[0] == 1) { if (alice.union(e[1], e[2])) used++; }
            else if (e[0] == 2) { if (bob.union(e[1], e[2])) used++; }
        }

        // Both must form a single connected component (components == 1 over nodes 1..n;
        // index 0 is an unused slot so it stays its own component -> total 2).
        if (alice.components != 2 || bob.components != 2) return -1;

        // Removable = everything we didn't actually need.
        return edges.length - used;
    }

    public static void main(String[] args) {
        RemoveMaxNumberOfEdgesToKeepGraphFullyTraversable s =
                new RemoveMaxNumberOfEdgesToKeepGraphFullyTraversable();
        int[][] e1 = {{3,1,2},{3,2,3},{1,1,3},{1,2,4},{1,1,2},{2,3,4}};
        System.out.println(s.maxNumEdgesToRemove(4, e1)); // 2
        int[][] e2 = {{3,1,2},{3,2,3},{1,1,4},{2,1,4}};
        System.out.println(s.maxNumEdgesToRemove(4, e2)); // 0
        int[][] e3 = {{3,2,3},{1,1,2},{2,3,4}};
        System.out.println(s.maxNumEdgesToRemove(4, e3)); // -1
    }
}

/* COMPLEXITY: Time O((V+E) * alpha(V)), Space O(V).
   TIPS/GOTCHAS: Process type-3 edges before forking; node index 0 is unused so a
   fully connected graph reports components == 2, not 1. */
