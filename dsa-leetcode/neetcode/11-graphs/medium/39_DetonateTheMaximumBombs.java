/*
Problem 39: Detonate the Maximum Bombs  [Graphs | Medium]
LeetCode: 2101 - https://leetcode.com/problems/detonate-the-maximum-bombs/

--- PROBLEM STATEMENT ---
You're given bombs where bombs[i] = [xi, yi, ri]: a bomb at (xi, yi) with blast
radius ri. When a bomb detonates, it triggers any other bomb whose CENTER lies
within its blast radius, which can chain-react. You may manually detonate exactly
one bomb. Return the maximum number of bombs that can be detonated.

Constraints:
- 1 <= bombs.length <= 100
- 1 <= xi, yi, ri <= 10^5

Example:
Input: bombs = [[2,1,3],[6,1,4]]
Output: 2
(Bomb 0 reaches bomb 1: distance 4 <= radius... actually dist=4, r0=3 so 0 does
NOT trigger 1, but bomb 1 (r=4) reaches bomb 0 (dist 4 <= 4). Detonating bomb 1
triggers bomb 0, total 2. Detonating bomb 0 alone gives 1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The relation is DIRECTED and asymmetric: bomb i triggering j does not imply j
triggers i, because the radii differ. A naive misread treats it as undirected
connected components, which is wrong. The honest brute force is: build the
directed reachability and, for each starting bomb, traverse to count how many it
ultimately detonates, then take the max. Building edges is O(n^2) (all pairs) and
each traversal is O(n^2), so overall O(n^3) which is fine for n<=100.

--- OPTIMAL (how I'd explain it in an interview) ---
There's no big asymptotic win here; the standard accepted solution is exactly the
"directed graph + per-source traversal" approach. I add a directed edge i->j when
the distance between centers <= r_i (j's center is inside i's blast). To avoid
floating error and overflow I compare squared distance against r_i*r_i using long
arithmetic. Then for each bomb I BFS/DFS the directed graph to count reachable
bombs and return the maximum. Time O(n^2) to build + O(n * (n + edges)) = O(n^3)
worst case, space O(n^2).
*/

import java.util.*;

class DetonateTheMaximumBombs {

    public static int maximumDetonation(int[][] bombs) {
        int n = bombs.length;
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());

        // Directed edge i -> j if bomb j's center is within bomb i's radius.
        for (int i = 0; i < n; i++) {
            long xi = bombs[i][0], yi = bombs[i][1], ri = bombs[i][2];
            for (int j = 0; j < n; j++) {
                if (i == j) continue;
                long dx = xi - bombs[j][0];
                long dy = yi - bombs[j][1];
                // Use squared distance with long to avoid float error / overflow.
                if (dx * dx + dy * dy <= ri * ri) {
                    adj.get(i).add(j);
                }
            }
        }

        int best = 0;
        // Try detonating each bomb as the manual trigger; BFS the chain.
        for (int start = 0; start < n; start++) {
            boolean[] visited = new boolean[n];
            Queue<Integer> q = new ArrayDeque<>();
            q.offer(start);
            visited[start] = true;
            int count = 0;
            while (!q.isEmpty()) {
                int u = q.poll();
                count++;
                for (int v : adj.get(u)) {
                    if (!visited[v]) { visited[v] = true; q.offer(v); }
                }
            }
            best = Math.max(best, count);
        }
        return best;
    }

    public static void main(String[] args) {
        System.out.println("Max: " + maximumDetonation(new int[][]{{2,1,3},{6,1,4}})); // 2
        System.out.println("Max: " + maximumDetonation(new int[][]{{1,1,5},{10,10,5}})); // 1
        System.out.println("Max: " + maximumDetonation(
            new int[][]{{1,2,3},{2,3,1},{3,4,2},{4,5,3},{5,6,4}})); // 5
    }
}

/* COMPLEXITY: Time O(n^3) worst case, Space O(n^2).
   TIPS/GOTCHAS: The graph is DIRECTED (asymmetric radii) - do NOT use union-find
   / undirected components. Compare squared distances with long to avoid sqrt
   precision issues and int overflow (coords up to 1e5 -> products up to 4e10). */
