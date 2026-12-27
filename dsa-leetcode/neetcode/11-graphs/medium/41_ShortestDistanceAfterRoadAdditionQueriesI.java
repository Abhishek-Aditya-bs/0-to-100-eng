/*
Problem 41: Shortest Distance After Road Addition Queries I  [Graphs | Medium]
LeetCode: 3243 - https://leetcode.com/problems/shortest-distance-after-road-addition-queries-i/

--- PROBLEM STATEMENT ---
There are n cities numbered 0 to n-1. Initially there is a unidirectional road from city i
to city i+1 for all 0 <= i < n-1. You are given queries[i] = [u, v] meaning add a NEW
unidirectional road from u to v. After processing each query, return the length of the
shortest path from city 0 to city n-1.
Constraints: 3 <= n <= 500; 1 <= queries.length <= 500; queries[i] = [ui, vi] with
0 <= ui < vi < n; the new road is shorter (vi - ui > 1); no repeated roads.
Return answer[i] = shortest path length from 0 to n-1 after the first i+1 queries.

Example:
Input: n = 5, queries = [[2,4],[0,2],[0,4]]
Output: [3,2,1]
Explanation: Start path 0->1->2->3->4 = length 4.
  After [2,4]: 0->1->2->4 = 3. After [0,2]: 0->2->4 = 2. After [0,4]: 0->4 = 1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
After each query I add the edge to an adjacency list and then run a fresh BFS from node 0
to n-1 to recompute the shortest path (unweighted graph, so BFS gives shortest hops). With
q queries and a graph of n nodes and up to n+q edges, each BFS is O(n+q), giving roughly
O(q*(n+q)) total. For the small constraints (n,q <= 500) this is completely fine and is in
fact the intended solution for the "I" variant of this problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Since the graph is unweighted, the shortest path from 0 to n-1 is just the minimum number of
edges. Maintain an adjacency list seeded with the chain edges i -> i+1. For each query, append
the new directed edge u -> v, then BFS from node 0 and record the distance to n-1. BFS on an
unweighted graph yields the exact shortest hop count. Same O(q*(n+q)) complexity but it is the
clean, correct answer. (The harder "II" variant needs a smarter interval/DSU trick, not needed here.)
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

class ShortestDistanceAfterRoadAdditionQueriesI {

    public int[] shortestDistanceAfterQueries(int n, int[][] queries) {
        // adjacency list; start with the chain 0->1->2->...->n-1
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int i = 0; i + 1 < n; i++) adj.get(i).add(i + 1);

        int[] answer = new int[queries.length];
        for (int q = 0; q < queries.length; q++) {
            int u = queries[q][0], v = queries[q][1];
            adj.get(u).add(v);                 // add the new directed road
            answer[q] = bfs(adj, n);           // recompute shortest hops 0 -> n-1
        }
        return answer;
    }

    // standard BFS shortest path on an unweighted directed graph
    private int bfs(List<List<Integer>> adj, int n) {
        int[] dist = new int[n];
        Arrays.fill(dist, -1);
        dist[0] = 0;
        Queue<Integer> queue = new ArrayDeque<>();
        queue.add(0);
        while (!queue.isEmpty()) {
            int cur = queue.poll();
            if (cur == n - 1) return dist[cur];        // reached target
            for (int next : adj.get(cur)) {
                if (dist[next] == -1) {                // first visit = shortest
                    dist[next] = dist[cur] + 1;
                    queue.add(next);
                }
            }
        }
        return dist[n - 1];                            // n-1 always reachable via the chain
    }

    public static void main(String[] args) {
        ShortestDistanceAfterRoadAdditionQueriesI s = new ShortestDistanceAfterRoadAdditionQueriesI();
        System.out.println(Arrays.toString(
                s.shortestDistanceAfterQueries(5, new int[][]{{2, 4}, {0, 2}, {0, 4}}))); // [3, 2, 1]
        System.out.println(Arrays.toString(
                s.shortestDistanceAfterQueries(4, new int[][]{{0, 3}, {0, 2}}))); // [1, 1]
    }
}

/* COMPLEXITY: Time O(q*(n+q)), Space O(n+q).
   TIPS/GOTCHAS: Graph is unweighted so BFS = shortest hops; edges are directed (u->v only).
   The "II" variant needs DSU/interval merging — don't over-engineer this easier "I" version. */
