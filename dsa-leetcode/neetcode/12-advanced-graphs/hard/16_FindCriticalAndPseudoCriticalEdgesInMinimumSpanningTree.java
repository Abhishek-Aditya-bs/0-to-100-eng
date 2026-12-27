/*
Problem 16: Find Critical and Pseudo-Critical Edges in Minimum Spanning Tree  [Advanced Graphs | Hard]
LeetCode: 1489 - https://leetcode.com/problems/find-critical-and-pseudo-critical-edges-in-minimum-spanning-tree/

--- PROBLEM STATEMENT ---
Given a connected, weighted, undirected graph of n nodes and edges where
edges[i] = [u, v, weight] (i is the edge index). Find all CRITICAL and
PSEUDO-CRITICAL edges of the Minimum Spanning Tree (MST). A critical edge is one
whose removal increases the MST weight (it must be in every MST). A
pseudo-critical edge can appear in SOME MST but not all. Return [critical,
pseudoCritical] as lists of edge INDICES.
Constraints: 2 <= n <= 100; 1 <= edges.length <= min(200, n(n-1)/2).

Worked Example:
  Input:  n = 5, edges = [[0,1,1],[1,2,1],[2,3,2],[0,3,2],[0,4,3],[3,4,3],[1,4,6]]
  Output: [[0,1],[2,3,4,5]]
  (Edges 0 and 1 are in every MST; edges 2,3,4,5 are in some MST.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually, for each edge we ask: is it critical or pseudo-critical? A pure
brute force would enumerate every spanning tree and check membership across all
MSTs - the number of spanning trees can be enormous (Cayley/Matrix-Tree), so
that's infeasible. The practical approach below is itself a "test each edge"
method but bounded by small n (<= 100, edges <= 200), making it polynomial.

--- OPTIMAL (how I'd explain it in an interview) ---
First compute the baseline MST weight using Kruskal + Union-Find. Then for each
edge e: (a) Build an MST while FORBIDDING e (skip it). If the resulting tree is
disconnected OR its weight > baseline, then e is CRITICAL (the MST genuinely
needs it). (b) Otherwise, build an MST while FORCING e in first (union its
endpoints, add its weight, then run Kruskal). If the forced-MST weight equals
the baseline, e is PSEUDO-CRITICAL (it can participate in an MST without raising
cost). Every MST edge is exactly one of critical or pseudo-critical. Sort edges
by weight once; reuse for both checks.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class FindCriticalAndPseudoCriticalEdgesInMinimumSpanningTree {

    // Union-Find for Kruskal.
    static class DSU {
        int[] parent;
        int components;
        DSU(int n) {
            parent = new int[n];
            for (int i = 0; i < n; i++) parent[i] = i;
            components = n;
        }
        int find(int x) {
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
            return x;
        }
        boolean union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return false;
            parent[ra] = rb;
            components--;
            return true;
        }
    }

    public List<List<Integer>> findCriticalAndPseudoCriticalEdges(int n, int[][] edges) {
        int m = edges.length;
        // Keep original index alongside each edge: {u, v, w, originalIndex}.
        int[][] e = new int[m][4];
        for (int i = 0; i < m; i++) {
            e[i][0] = edges[i][0]; e[i][1] = edges[i][1]; e[i][2] = edges[i][2]; e[i][3] = i;
        }
        // Sort by weight (Kruskal order).
        Arrays.sort(e, (a, b) -> a[2] - b[2]);

        int baseline = kruskal(n, e, -1, -1); // standard MST weight

        List<Integer> critical = new ArrayList<>();
        List<Integer> pseudo = new ArrayList<>();

        for (int i = 0; i < m; i++) {
            // (a) Forbid edge i -> if MST worse/disconnected, it's critical.
            int without = kruskal(n, e, i, -1);
            if (without > baseline) {
                critical.add(e[i][3]);
                continue;
            }
            // (b) Force edge i -> if MST equals baseline, it's pseudo-critical.
            int with = kruskal(n, e, -1, i);
            if (with == baseline) {
                pseudo.add(e[i][3]);
            }
        }

        List<List<Integer>> ans = new ArrayList<>();
        ans.add(critical);
        ans.add(pseudo);
        return ans;
    }

    // Kruskal over pre-sorted edges. skip = index to forbid; force = index to include first.
    // Returns total weight, or Integer.MAX_VALUE if the graph becomes disconnected.
    private int kruskal(int n, int[][] e, int skip, int force) {
        DSU dsu = new DSU(n);
        int weight = 0;
        if (force != -1) {                    // include forced edge first
            dsu.union(e[force][0], e[force][1]);
            weight += e[force][2];
        }
        for (int i = 0; i < e.length; i++) {
            if (i == skip) continue;          // forbidden edge
            if (dsu.union(e[i][0], e[i][1])) weight += e[i][2];
        }
        return dsu.components == 1 ? weight : Integer.MAX_VALUE; // disconnected -> infinite
    }

    public static void main(String[] args) {
        FindCriticalAndPseudoCriticalEdgesInMinimumSpanningTree s =
                new FindCriticalAndPseudoCriticalEdgesInMinimumSpanningTree();
        int[][] edges = {{0,1,1},{1,2,1},{2,3,2},{0,3,2},{0,4,3},{3,4,3},{1,4,6}};
        System.out.println(s.findCriticalAndPseudoCriticalEdges(5, edges)); // [[0,1],[2,3,4,5]]
        int[][] edges2 = {{0,1,1},{1,2,1},{2,3,1},{0,3,1}};
        System.out.println(s.findCriticalAndPseudoCriticalEdges(4, edges2)); // [[],[0,1,2,3]]
    }
}

/* COMPLEXITY: Time O(E^2 * alpha(V)) - rerun Kruskal per edge twice. Space O(V+E).
   TIPS/GOTCHAS: Sort edges once but preserve original indices. Forbidden-edge MST
   that disconnects -> treat weight as infinity (critical). */
