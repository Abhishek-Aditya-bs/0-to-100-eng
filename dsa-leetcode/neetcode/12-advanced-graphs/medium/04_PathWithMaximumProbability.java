/*
Problem 04: Path with Maximum Probability  [Advanced Graphs | Medium]
LeetCode: 1514 - https://leetcode.com/problems/path-with-maximum-probability/

--- PROBLEM STATEMENT ---
You are given an undirected weighted graph of n nodes (0..n-1), edges where
edges[i] = [a, b] connects a and b, and a parallel array succProb[i] giving the
probability of successfully traversing edge i. Given start_node and end_node,
return the maximum probability of success to go from start to end. If no path
exists return 0. The answer within 1e-5 of the actual is accepted.
Constraints: 2 <= n <= 10^4; 0 <= edges.length <= 2*10^4; 0 <= succProb[i] <= 1;
no two edges connect the same pair of nodes.
Example:
  Input: n=3, edges=[[0,1],[1,2],[0,2]], succProb=[0.5,0.5,0.2], start=0, end=2
  Output: 0.25  (path 0->1->2 = 0.5*0.5 = 0.25 beats direct 0->2 = 0.2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all paths from start to end via DFS, multiplying edge probabilities, and
keep the maximum product. The number of simple paths is exponential, so this blows
up on dense graphs. Even Bellman-Ford-style relaxation (maximize product over V-1
rounds) works in O(V*E) but is slower than needed.

--- OPTIMAL (how I'd explain it in an interview) ---
Maximizing a product of probabilities in [0,1] is a shortest-path-style problem
with non-negative "weights", so a Dijkstra variant works: use a MAX-heap keyed by
the best probability of reaching each node. Relax edges by MULTIPLYING the current
probability by the edge probability and keep the larger value. The first time we
pop end_node we have the maximum probability. No log transform needed since all
probabilities are >= 0. Complexity O(E log V).
*/

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

class PathWithMaximumProbability {

    public double maxProbability(int n, int[][] edges, double[] succProb, int start, int end) {
        // adj[u] = list of {neighbor, probability}; undirected -> add both directions.
        List<double[]>[] adj = new List[n];
        for (int i = 0; i < n; i++) adj[i] = new ArrayList<>();
        for (int i = 0; i < edges.length; i++) {
            int a = edges[i][0], b = edges[i][1];
            adj[a].add(new double[]{b, succProb[i]});
            adj[b].add(new double[]{a, succProb[i]});
        }

        double[] best = new double[n]; // best[i] = max probability to reach i (default 0)
        best[start] = 1.0;

        // MAX-heap on probability: {prob, node}.
        PriorityQueue<double[]> pq = new PriorityQueue<>((x, y) -> Double.compare(y[0], x[0]));
        pq.offer(new double[]{1.0, start});

        while (!pq.isEmpty()) {
            double[] cur = pq.poll();
            double p = cur[0];
            int u = (int) cur[1];
            if (u == end) return p;        // popped target with its best probability
            if (p < best[u]) continue;     // stale entry
            for (double[] e : adj[u]) {
                int v = (int) e[0];
                double np = p * e[1];       // multiply probabilities along the path
                if (np > best[v]) {
                    best[v] = np;
                    pq.offer(new double[]{np, v});
                }
            }
        }
        return 0.0; // end unreachable
    }

    public static void main(String[] args) {
        PathWithMaximumProbability sol = new PathWithMaximumProbability();
        System.out.println(sol.maxProbability(3, new int[][]{{0, 1}, {1, 2}, {0, 2}},
                new double[]{0.5, 0.5, 0.2}, 0, 2)); // 0.25
        System.out.println(sol.maxProbability(3, new int[][]{{0, 1}},
                new double[]{0.5}, 0, 2)); // 0.0 (no path)
    }
}

/* COMPLEXITY: Time O(E log V), Space O(V + E).
   TIPS/GOTCHAS: MAX-heap and multiply (not add). Graph is undirected -> add both
   directions. Default best prob is 0; start is 1.0. */
