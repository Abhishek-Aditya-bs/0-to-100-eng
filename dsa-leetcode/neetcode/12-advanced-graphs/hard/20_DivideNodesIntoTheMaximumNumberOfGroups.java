/*
Problem 20: Divide Nodes Into the Maximum Number of Groups  [Advanced Graphs | Hard]
LeetCode: 2493 - https://leetcode.com/problems/divide-nodes-into-the-maximum-number-of-groups/

--- PROBLEM STATEMENT ---
Given a positive integer n (nodes labeled 1..n) and an undirected graph
described by edges[i] = [a, b]. The graph may be disconnected. Divide all nodes
into m groups (1-indexed) so that every node is in exactly one group and for
every edge [a, b], if a is in group x and b is in group y, then |x - y| = 1
(connected nodes sit in ADJACENT groups). Return the MAXIMUM possible m, or -1
if no valid grouping exists.
Constraints: 1 <= n <= 500; edges form a simple undirected graph.

Worked Example:
  Input:  n = 6, edges = [[1,2],[1,4],[1,5],[2,6],[2,3],[4,6]]
  Output: 4
  (Groups: {5} | {1} | {2,4} | {3,6} - every edge spans adjacent group indices.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive solution tries to assign each node a group number and verifies all edges
- but the search space over group assignments is enormous. A more directed brute
force: every node could be the "level-1" start of a BFS layering; layering is
valid only if no edge connects two nodes in the SAME layer. So we'd try each
start node, BFS-layer the whole component, and reject if any intra-layer edge
exists. That per-start BFS is the basis of the optimal too.

--- OPTIMAL (how I'd explain it in an interview) ---
The "|x - y| = 1" rule means adjacent nodes must be in consecutive groups - this
is exactly a BFS layering with NO edge inside a single layer, which is only
possible if the graph is BIPARTITE (an odd cycle would force two neighbors into
the same layer). So first check each connected component is bipartite; if any
isn't, return -1. For a bipartite component, the number of groups equals the
longest BFS layering achievable, which is maximized by picking the best START
node: from each node run a BFS that assigns levels, verify no same-level edge,
and record the max depth. The component's answer is the max depth over all valid
starts. Sum the best depth across components (each disconnected component is
laid out independently). n <= 500 makes the "BFS from every node" approach fine.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

class DivideNodesIntoTheMaximumNumberOfGroups {

    private List<List<Integer>> adj;
    private int[] color; // for bipartite check

    public int magnificentSets(int n, int[][] edges) {
        adj = new ArrayList<>();
        for (int i = 0; i <= n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) {
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }

        // Step 1: bipartite check via 2-coloring; also gather components.
        color = new int[n + 1];
        Arrays.fill(color, -1);
        for (int i = 1; i <= n; i++) {
            if (color[i] == -1) {
                if (!isBipartite(i)) return -1; // odd cycle -> impossible
            }
        }

        // Step 2: for each node, BFS-layer its component and record max depth reached.
        // depth[node] = the deepest layering when node is chosen as the level-1 start.
        int[] bestDepthFromNode = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            bestDepthFromNode[i] = bfsDepth(i, n);
        }

        // Step 3: group nodes by component (flood-fill labeling).
        // For each component, the answer is the max bestDepthFromNode over its nodes.
        compIdArr = new int[n + 1];
        Arrays.fill(compIdArr, -1);
        int comps = 0;
        for (int i = 1; i <= n; i++) {
            if (compIdArr[i] == -1) {
                labelComponent(i, comps);
                comps++;
            }
        }

        int[] compBest = new int[comps];
        for (int i = 1; i <= n; i++) {
            compBest[compIdArr[i]] = Math.max(compBest[compIdArr[i]], bestDepthFromNode[i]);
        }

        // Step 4: total groups = sum of each component's best depth (independent layouts).
        int total = 0;
        for (int d : compBest) total += d;
        return total;
    }

    // 2-coloring BFS; returns false if an odd cycle is found.
    private boolean isBipartite(int src) {
        Queue<Integer> q = new ArrayDeque<>();
        color[src] = 0;
        q.add(src);
        while (!q.isEmpty()) {
            int u = q.poll();
            for (int v : adj.get(u)) {
                if (color[v] == -1) {
                    color[v] = color[u] ^ 1;
                    q.add(v);
                } else if (color[v] == color[u]) {
                    return false; // same color on both ends -> not bipartite
                }
            }
        }
        return true;
    }

    // BFS from 'start' assigning levels (1-indexed). Returns the maximum level reached.
    private int bfsDepth(int start, int n) {
        int[] level = new int[n + 1];
        Arrays.fill(level, 0);
        Queue<Integer> q = new ArrayDeque<>();
        level[start] = 1;
        q.add(start);
        int maxLevel = 1;
        while (!q.isEmpty()) {
            int u = q.poll();
            for (int v : adj.get(u)) {
                if (level[v] == 0) {
                    level[v] = level[u] + 1;
                    maxLevel = Math.max(maxLevel, level[v]);
                    q.add(v);
                }
                // (No same-level conflict possible here since graph is bipartite;
                //  BFS layering of a bipartite component is always valid.)
            }
        }
        return maxLevel;
    }

    // Flood-fill labeling of one connected component.
    private void labelComponent(int src, int id) {
        Queue<Integer> q = new ArrayDeque<>();
        compIdArr[src] = id;
        q.add(src);
        while (!q.isEmpty()) {
            int u = q.poll();
            for (int v : adj.get(u)) {
                if (compIdArr[v] == -1) {
                    compIdArr[v] = id;
                    q.add(v);
                }
            }
        }
    }

    // Backing array for labelComponent (set up in magnificentSets).
    private int[] compIdArr;

    public static void main(String[] args) {
        DivideNodesIntoTheMaximumNumberOfGroups s = new DivideNodesIntoTheMaximumNumberOfGroups();
        int[][] e1 = {{1,2},{1,4},{1,5},{2,6},{2,3},{4,6}};
        System.out.println(s.magnificentSets(6, e1)); // 4
        int[][] e2 = {{1,2},{2,3},{3,1}};
        System.out.println(s.magnificentSets(3, e2)); // -1 (triangle = odd cycle)
    }
}

/* COMPLEXITY: Time O(V * (V + E)) - BFS from every node. Space O(V + E).
   TIPS/GOTCHAS: Valid grouping <=> graph is bipartite (odd cycle -> -1). Max groups
   per component = longest BFS layering over all start nodes; sum across components. */
