/*
Problem 30: Minimum Score of a Path Between Two Cities  [Graphs | Medium]
LeetCode: 2492 - https://leetcode.com/problems/minimum-score-of-a-path-between-two-cities/

--- PROBLEM STATEMENT ---
You are given a positive integer n representing n cities numbered 1..n, and a 2D array roads
where roads[i] = [a, b, distance] is a bidirectional road between a and b with the given
distance. The SCORE of a path is the MINIMUM edge distance used on that path. Return the
minimum possible score of any path from city 1 to city n. Paths may repeat edges/cities, and
it is guaranteed 1 and n are connected.
Constraints: 2 <= n <= 10^5, 1 <= roads.length <= 10^5, roads[i].length == 3, distinct (a,b),
1 <= distance <= 10^4.

Example:
  Input: n = 4, roads = [[1,2,9],[2,3,6],[2,4,5],[1,4,7]]
  Output: 5
  (1 and 4 lie in one connected component; the smallest edge in that component is 5.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate paths from 1 to n (DFS), and for each path track the minimum edge along it, then
take the overall minimum across all paths. Because paths may revisit nodes and edges, the
number of walks is unbounded/exponential, so this does not terminate cleanly without extra
constraints. Even bounded to simple paths it is exponential. Space O(n) for recursion. This
ignores the key structural insight.

--- OPTIMAL (how I'd explain it in an interview) ---
Since a path may reuse edges freely, from city 1 you can reach EVERY edge in 1's connected
component and traverse it (back and forth). So the answer is simply the minimum edge weight
among all edges in the connected component that contains both 1 and n (they are guaranteed
connected). I find that component via BFS/DFS (or Union-Find) starting at node 1, and while
exploring I track the smallest edge weight encountered. This is O(n + E) time and space.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

class MinimumScoreOfAPathBetweenTwoCities {
    public int minScore(int n, int[][] roads) {
        // adjacency list of (neighbor, weight); nodes 1..n
        List<int[]>[] adj = new List[n + 1];
        for (int i = 1; i <= n; i++) adj[i] = new ArrayList<>();
        for (int[] r : roads) {
            adj[r[0]].add(new int[]{r[1], r[2]});
            adj[r[1]].add(new int[]{r[0], r[2]});
        }

        boolean[] visited = new boolean[n + 1];
        int minEdge = Integer.MAX_VALUE;

        // BFS over the connected component containing node 1
        Deque<Integer> queue = new ArrayDeque<>();
        queue.offer(1);
        visited[1] = true;
        while (!queue.isEmpty()) {
            int node = queue.poll();
            for (int[] e : adj[node]) {
                minEdge = Math.min(minEdge, e[1]); // track smallest edge in this component
                if (!visited[e[0]]) { visited[e[0]] = true; queue.offer(e[0]); }
            }
        }
        return minEdge; // 1 and n share the component, so this is the answer
    }

    public static void main(String[] args) {
        MinimumScoreOfAPathBetweenTwoCities sol = new MinimumScoreOfAPathBetweenTwoCities();
        System.out.println(sol.minScore(4, new int[][]{{1,2,9},{2,3,6},{2,4,5},{1,4,7}})); // expected 5
        System.out.println(sol.minScore(4, new int[][]{{1,2,2},{1,3,4},{3,4,7}}));         // expected 2
    }
}

/* COMPLEXITY: Time O(n + E), Space O(n + E).
   TIPS/GOTCHAS: Key insight - edges can be reused, so the answer is just the minimum edge
   weight in node 1's connected component (n is guaranteed in it). No real shortest-path needed. */
