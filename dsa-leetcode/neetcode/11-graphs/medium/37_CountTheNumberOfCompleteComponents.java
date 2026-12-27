/*
Problem 37: Count the Number of Complete Components  [Graphs | Medium]
LeetCode: 2685 - https://leetcode.com/problems/count-the-number-of-complete-components/

--- PROBLEM STATEMENT ---
Given n vertices (0..n-1) of an undirected graph and a list of edges, return the
number of complete connected components. A connected component is complete if
there is an edge between EVERY pair of its vertices (i.e., a component with k
vertices is complete iff it has exactly k*(k-1)/2 edges).

Constraints:
- 1 <= n <= 50
- 0 <= edges.length <= n*(n-1)/2
- No repeated edges, no self-loops.

Example:
Input: n = 6, edges = [[0,1],[0,2],[1,2],[3,4]]
Output: 3
(Component {0,1,2} is complete (3 edges = 3*2/2). Component {3,4} is complete
(1 edge). Component {5} alone is trivially complete. Total = 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Find each connected component via DFS/BFS, then for every component explicitly
check all pairs of its vertices to confirm an edge exists between each pair,
using an adjacency set for O(1) edge lookups. The pairwise check is O(k^2) per
component, giving O(V^2) overall in the worst case (still fine for n<=50). Space
is O(V+E). The pairwise scan is the wasteful part.

--- OPTIMAL (how I'd explain it in an interview) ---
For each connected component I only need two numbers: its vertex count k and its
edge count e. I gather components with Union-Find (or DFS), tracking per-root the
number of vertices and summing degrees. A component is complete iff
e == k*(k-1)/2. Since the graph is undirected, summed degrees count each internal
edge twice, so e = (sum of degrees)/2 per component. Count the components meeting
the formula. This is O(V+E) time, O(V) space.
*/

import java.util.*;

class CountTheNumberOfCompleteComponents {

    private int[] parent;

    private int find(int x) {
        if (parent[x] != x) parent[x] = find(parent[x]);
        return parent[x];
    }

    private void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra != rb) parent[ra] = rb;
    }

    public int countCompleteComponents(int n, int[][] edges) {
        parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int[] e : edges) union(e[0], e[1]);

        // Per root: count vertices and count edges (degree sum / 2).
        Map<Integer, Integer> vertexCount = new HashMap<>();
        Map<Integer, Integer> edgeCount = new HashMap<>();
        for (int i = 0; i < n; i++) {
            int root = find(i);
            vertexCount.merge(root, 1, Integer::sum);
        }
        for (int[] e : edges) {
            int root = find(e[0]);             // both endpoints share a root
            edgeCount.merge(root, 1, Integer::sum); // each edge counted once here
        }

        int complete = 0;
        for (int root : vertexCount.keySet()) {
            int k = vertexCount.get(root);
            int e = edgeCount.getOrDefault(root, 0);
            // Complete iff edges == k choose 2.
            if (e == k * (k - 1) / 2) complete++;
        }
        return complete;
    }

    public static void main(String[] args) {
        CountTheNumberOfCompleteComponents s = new CountTheNumberOfCompleteComponents();
        int[][] e1 = {{0,1},{0,2},{1,2},{3,4}};
        System.out.println("Complete components: " + s.countCompleteComponents(6, e1)); // 3

        CountTheNumberOfCompleteComponents s2 = new CountTheNumberOfCompleteComponents();
        int[][] e2 = {{0,1},{0,2},{1,2},{3,4},{3,5}};
        System.out.println("Complete components: " + s2.countCompleteComponents(6, e2)); // 1
    }
}

/* COMPLEXITY: Time O(V + E * alpha(V)) ~ O(V + E), Space O(V).
   TIPS/GOTCHAS: Counting each edge once into edgeCount (via the shared root) is
   cleaner than summing degrees and halving. A single isolated vertex (k=1, e=0)
   satisfies 0 == 0 and counts as complete. */
