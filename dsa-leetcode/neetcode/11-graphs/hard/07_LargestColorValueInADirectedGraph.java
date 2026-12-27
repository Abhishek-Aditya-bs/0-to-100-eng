/*
Problem 07: Largest Color Value in a Directed Graph  [Graphs | Hard]
LeetCode: 1857 - https://leetcode.com/problems/largest-color-value-in-a-directed-graph/

--- PROBLEM STATEMENT ---
There is a directed graph of n colored nodes and m edges. You are given a string
colors where colors[i] is the lowercase letter color of node i, and a 2D array
edges where edges[j] = [a,b] is a directed edge from a to b. The color value of a
path is the maximum number of nodes of any single color on that path. Return the
largest color value over all valid paths in the graph. If the graph contains a
cycle, return -1.

Constraints: 1 <= n <= 10^5; 0 <= m <= 10^5; colors length == n, lowercase.

Example:
  Input:  colors = "abaca", edges = [[0,1],[0,2],[2,3],[3,4]]
  Output: 3
  The path 0 -> 2 -> 3 -> 4 has colors a,a,c,a -> color 'a' appears 3 times.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all paths via DFS from every node, counting per-color frequencies along
each path and tracking the maximum. The number of paths in a DAG can be
exponential, so this is intractable for n up to 10^5, and detecting cycles must be
layered on top. Space is O(n) for recursion plus the per-path color counts. This
does not scale at all.

--- OPTIMAL (how I'd explain it in an interview) ---
Process the DAG in topological order (Kahn's BFS). Maintain a dp table dp[node][c]
= the maximum count of color c over any path ending at node. When we pop a node u
in topo order, first add 1 to dp[u][color(u)] for u itself, then relax each
outgoing edge u->v by dp[v][c] = max(dp[v][c], dp[u][c]). The global answer is the
max dp value seen. If we cannot topologically order all n nodes (fewer processed
than n), the graph has a cycle, so return -1. This is O((n+m)*26).
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

class LargestColorValueInADirectedGraph {
    public int largestPathValue(String colors, int[][] edges) {
        int n = colors.length();
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        int[] indegree = new int[n];
        for (int[] e : edges) { // directed a -> b
            adj.get(e[0]).add(e[1]);
            indegree[e[1]]++;
        }

        // dp[node][c]: best count of color c on any path ending at node.
        int[][] dp = new int[n][26];
        Queue<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < n; i++) if (indegree[i] == 0) q.offer(i);

        int processed = 0; // nodes finalized in topo order
        int answer = 0;

        while (!q.isEmpty()) {
            int u = q.poll();
            processed++;
            int cu = colors.charAt(u) - 'a';
            dp[u][cu]++;            // count u's own color on paths ending at u
            answer = Math.max(answer, dp[u][cu]);

            for (int v : adj.get(u)) {
                // Relax: any path through u can extend to v.
                for (int c = 0; c < 26; c++) {
                    dp[v][c] = Math.max(dp[v][c], dp[u][c]);
                }
                if (--indegree[v] == 0) q.offer(v);
            }
        }

        // Not all nodes ordered => a cycle exists.
        return processed == n ? answer : -1;
    }

    public static void main(String[] args) {
        LargestColorValueInADirectedGraph sol = new LargestColorValueInADirectedGraph();
        System.out.println(sol.largestPathValue("abaca",
            new int[][]{{0, 1}, {0, 2}, {2, 3}, {3, 4}})); // 3
        System.out.println(sol.largestPathValue("a",
            new int[][]{{0, 0}})); // -1 (self-loop => cycle)
    }
}

/* COMPLEXITY: Time O((n + m) * 26), Space O(n * 26).
   TIPS/GOTCHAS: Increment dp[u][color(u)] when popping u (after inheriting from
   predecessors); if fewer than n nodes get processed there is a cycle -> -1; a
   self-loop counts as a cycle. */
