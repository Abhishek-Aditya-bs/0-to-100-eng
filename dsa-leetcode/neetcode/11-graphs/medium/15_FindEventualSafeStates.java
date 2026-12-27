/*
Problem 15: Find Eventual Safe States  [Graphs | Medium]
LeetCode: 802 - https://leetcode.com/problems/find-eventual-safe-states/

--- PROBLEM STATEMENT ---
A directed graph of n nodes is given as `graph`, where graph[i] is the list of nodes i
points to. A node is a TERMINAL node if it has no outgoing edges. A node is SAFE if every
possible path starting from it eventually reaches a terminal node (i.e., it cannot get
stuck in a cycle). Return all safe nodes in ascending order.
Constraints: n == graph.length; 1 <= n <= 10^4; 0 <= graph[i].length < n; no duplicate edges.

Example:
Input:  graph = [[1,2],[2,3],[5],[0],[5],[],[]]
Output: [2,4,5,6]
(Nodes 5 and 6 are terminal; 2 and 4 only lead to 5; nodes 0,1,3 sit on a cycle.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each node, run a DFS to test whether all reachable paths end at a terminal node,
detecting cycles along the way. Done independently per node this repeats work across
shared subgraphs, costing roughly O(n*(n+e)). It's correct but slow for 10^4 nodes, and
restarting cycle detection from scratch each time is wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
A node is safe iff it does not lie on, and cannot reach, any cycle. I use DFS with
three-color marking: white=unvisited, gray=in current recursion stack, black=fully done
and proven safe. If during DFS I hit a gray node, that's a back edge -> cycle -> the node
is unsafe. A node is safe only if every neighbor returns safe. Coloring memoizes results
so each node/edge is touched once: O(n+e). (Equivalently, reverse-graph topological sort
by Kahn's algorithm peeling off terminal nodes works too.)
*/

import java.util.*;

class FindEventualSafeStates {

    // 0 = unvisited, 1 = visiting (on stack), 2 = safe
    public List<Integer> eventualSafeNodes(int[][] graph) {
        int n = graph.length;
        int[] color = new int[n];
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (dfsSafe(graph, i, color)) result.add(i);
        }
        return result; // i ascends naturally, so already sorted
    }

    // Returns true if node is safe (all paths terminate, no cycle reachable).
    private boolean dfsSafe(int[][] graph, int node, int[] color) {
        if (color[node] != 0) return color[node] == 2; // memoized: safe only if black
        color[node] = 1; // mark on current path
        for (int next : graph[node]) {
            // hitting a gray node => cycle; or a neighbor already proven unsafe
            if (color[next] == 1 || !dfsSafe(graph, next, color)) {
                return false; // node[node] stays gray-but-unsafe; treat as unsafe
            }
        }
        color[node] = 2; // all paths terminate -> safe
        return true;
    }

    public static void main(String[] args) {
        FindEventualSafeStates s = new FindEventualSafeStates();
        System.out.println(s.eventualSafeNodes(
                new int[][]{{1,2},{2,3},{5},{0},{5},{},{}}));      // [2, 4, 5, 6]
        System.out.println(s.eventualSafeNodes(
                new int[][]{{1,2,3,4},{1,2},{3,4},{0,4},{}}));     // [4]
    }
}

/* COMPLEXITY: Time O(n + e), Space O(n) for colors + recursion.
   TIPS/GOTCHAS: 3-color DFS memoizes safety; a node touching a gray (on-stack) node is unsafe.
   Iterating i from 0 upward means the result is already in ascending order. */
