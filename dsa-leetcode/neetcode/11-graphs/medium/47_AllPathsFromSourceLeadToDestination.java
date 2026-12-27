/*
Problem 47: All Paths from Source Lead to Destination  [Graphs | Medium]
LeetCode: 1059 - https://leetcode.com/problems/all-paths-from-source-lead-to-destination/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a directed graph with n nodes (0..n-1) described by edges[i] = [ai, bi], plus a source and
a destination node, return true if and only if ALL paths starting from source eventually end at
destination. Concretely, all three must hold:
  1. At least one path from source to destination exists.
  2. If a path reaches a node with NO outgoing edges, that node must be destination.
  3. The number of paths from source to destination is FINITE (i.e., no reachable cycle).
Constraints: 1 <= n <= 10^4; 0 <= edges.length <= 10^4; the graph may have self-loops and
parallel edges. (Note: a self-loop at destination makes infinite paths -> false.)

Example:
Input: n = 3, edges = [[0,1],[0,2]], source = 0, destination = 2
Output: false
Explanation: From 0 you can go to node 1, which is a leaf but is NOT the destination, so not all
  paths lead to destination.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate every path from source via DFS and check each terminal node equals destination. The
problem is that with cycles the number of distinct paths can be infinite, so naive full path
enumeration may never terminate; even when finite, the path count can be exponential. So plain
brute-force path listing is not viable here.

--- OPTIMAL (how I'd explain it in an interview) ---
DFS with three-color cycle detection. Color states: UNVISITED, VISITING (on current recursion
stack), DONE-and-valid. At a node: if it has NO outgoing edges, it's valid only if it IS the
destination. If we encounter a node currently VISITING, that's a cycle -> false (infinite paths).
A node already DONE returns its cached validity. Otherwise mark VISITING, recurse into all
neighbors requiring every one to be valid, then mark DONE. Important: the destination itself must
have no outgoing edges (a leaf), otherwise paths could continue past it. O(V+E) time and space.
*/

import java.util.ArrayList;
import java.util.List;

class AllPathsFromSourceLeadToDestination {

    private static final int UNVISITED = 0, VISITING = 1, DONE = 2;
    private List<List<Integer>> adj;
    private int[] state;
    private int destination;

    public boolean leadsToDestination(int n, int[][] edges, int source, int destination) {
        this.destination = destination;
        adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) adj.get(e[0]).add(e[1]);
        state = new int[n]; // all UNVISITED
        return dfs(source);
    }

    private boolean dfs(int node) {
        // leaf node: valid only if it equals destination
        if (adj.get(node).isEmpty()) {
            return node == destination;
        }
        // back-edge into a node on the current path => cycle => infinite paths => invalid
        if (state[node] == VISITING) return false;
        // already fully validated earlier
        if (state[node] == DONE) return true;

        state[node] = VISITING;            // enter recursion stack
        for (int next : adj.get(node)) {
            if (!dfs(next)) return false;  // EVERY outgoing path must succeed
        }
        state[node] = DONE;                // safe to cache as valid
        return true;
    }

    public static void main(String[] args) {
        AllPathsFromSourceLeadToDestination s = new AllPathsFromSourceLeadToDestination();
        System.out.println(s.leadsToDestination(3,
                new int[][]{{0, 1}, {0, 2}}, 0, 2)); // false
        System.out.println(s.leadsToDestination(4,
                new int[][]{{0, 1}, {0, 3}, {1, 2}, {2, 1}}, 0, 3)); // false (cycle 1<->2)
        System.out.println(s.leadsToDestination(2,
                new int[][]{{0, 1}}, 0, 1)); // true
    }
}

/* COMPLEXITY: Time O(V+E), Space O(V+E).
   TIPS/GOTCHAS: A cycle reachable from source => infinite paths => false (three-color VISITING
   detection). Destination must be a SINK (no outgoing edges). Any dead-end that isn't destination
   => false. Don't fully reset VISITING to UNVISITED while still on the stack. */
