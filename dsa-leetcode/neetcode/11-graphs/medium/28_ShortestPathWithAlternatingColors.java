/*
Problem 28: Shortest Path with Alternating Colors  [Graphs | Medium]
LeetCode: 1129 - https://leetcode.com/problems/shortest-path-with-alternating-colors/

--- PROBLEM STATEMENT ---
You are given an integer n (nodes 0..n-1) and two arrays of directed edges: redEdges and
blueEdges, where each entry [a, b] is a directed edge a->b of that color (self-loops and
parallel edges allowed). Return an array answer of length n where answer[i] is the length of
the SHORTEST path from node 0 to node i such that edge colors ALTERNATE along the path, or
-1 if no such path exists. answer[0] = 0.
Constraints: 1 <= n <= 100; 0 <= redEdges.length, blueEdges.length <= 400; edges within
range [0, n).

Example:
  Input: n = 3, redEdges = [[0,1],[1,2]], blueEdges = []
  Output: [0,1,-1]
  (0->1 is red. 1->2 would need a blue edge but there is none, so node 2 is unreachable.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate alternating-color walks from node 0 via DFS, tracking the last edge color, and
record the shortest length found to each node. Because alternating walks can revisit nodes
with the opposite color, naive DFS without state pruning explodes exponentially. Even with
memo on (node) only it is wrong, since the reachable continuations depend on last color.
Time is exponential in the worst case, space O(n) for recursion.

--- OPTIMAL (how I'd explain it in an interview) ---
Model STATE as (node, lastColor) and BFS from 0 in both starting colors at distance 0. From a
state whose last edge was red we may only traverse blue edges next, and vice versa. We keep a
visited[node][color] array so each state is expanded once; BFS guarantees the first time we
reach a node (in either color) is its shortest alternating distance. The answer per node is
the min over its two color-states. This is O(n + E) time and O(n) space.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

class ShortestPathWithAlternatingColors {
    public int[] shortestAlternatingPaths(int n, int[][] redEdges, int[][] blueEdges) {
        // adj[color] : color 0 = red, 1 = blue
        List<List<Integer>>[] adj = new List[2];
        adj[0] = new ArrayList<>(); adj[1] = new ArrayList<>();
        for (int i = 0; i < n; i++) { adj[0].add(new ArrayList<>()); adj[1].add(new ArrayList<>()); }
        for (int[] e : redEdges)  adj[0].get(e[0]).add(e[1]);
        for (int[] e : blueEdges) adj[1].get(e[0]).add(e[1]);

        int[] ans = new int[n];
        Arrays.fill(ans, -1);
        // visited[node][color] where color is the color of the edge USED to arrive
        boolean[][] visited = new boolean[n][2];

        // BFS state: {node, lastColor}. Start node 0 can begin with either color.
        Deque<int[]> queue = new ArrayDeque<>();
        ans[0] = 0;
        visited[0][0] = true; visited[0][1] = true;
        queue.offer(new int[]{0, 0}); // pretend arrived via red, next must be blue
        queue.offer(new int[]{0, 1}); // pretend arrived via blue, next must be red

        int dist = 0;
        while (!queue.isEmpty()) {
            int size = queue.size();
            dist++;
            for (int i = 0; i < size; i++) {
                int[] state = queue.poll();
                int node = state[0], lastColor = state[1];
                int nextColor = 1 - lastColor; // must alternate
                for (int nei : adj[nextColor].get(node)) {
                    if (visited[nei][nextColor]) continue; // this (node,color) state already settled
                    visited[nei][nextColor] = true;
                    if (ans[nei] == -1) ans[nei] = dist; // first arrival = shortest
                    queue.offer(new int[]{nei, nextColor});
                }
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        ShortestPathWithAlternatingColors sol = new ShortestPathWithAlternatingColors();
        System.out.println(Arrays.toString(
            sol.shortestAlternatingPaths(3, new int[][]{{0,1},{1,2}}, new int[][]{}))); // [0,1,-1]
        System.out.println(Arrays.toString(
            sol.shortestAlternatingPaths(3, new int[][]{{0,1}}, new int[][]{{2,1}})));   // [0,1,-1]
    }
}

/* COMPLEXITY: Time O(n + E), Space O(n + E).
   TIPS/GOTCHAS: State is (node, lastEdgeColor) - NOT just node. Seed BFS with BOTH colors
   from node 0. Track visited per (node,color) so the same node reachable in both colors works. */
