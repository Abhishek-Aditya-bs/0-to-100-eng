/*
Problem 09: Minimum Cost Walk in Weighted Graph  [Advanced Graphs | Hard]
LeetCode: 3108 - https://leetcode.com/problems/minimum-cost-walk-in-weighted-graph/

--- PROBLEM STATEMENT ---
There is an undirected weighted graph with n vertices labeled 0..n-1, given by an
array edges where edges[i] = [u, v, w] is an edge with weight w. A walk may use
nodes and edges multiple times. The cost of a walk that uses edges with weights
w0, w1, ... is the bitwise AND of all those weights. You are given a 2D array query
where query[i] = [s, t]. For each query, return the MINIMUM possible cost of a walk
from s to t; if there is no walk between them, return -1. (If s == t the answer is 0.)
Constraints: 2 <= n <= 10^5; 0 <= w < 2^31; 1 <= queries <= 10^5.
Example:
  Input:  n=5, edges=[[0,1,7],[1,3,7],[1,2,1]], query=[[0,3],[3,4]]
  Output: [1,-1]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Since a walk may revisit edges freely, you might think to search paths, but the walk
space is infinite. Conceptually you could try to find, per query, the subset of
edges within the connecting component that minimizes the AND - but enumerating edge
subsets is exponential, and even per-query graph traversal across up to 10^5 queries
on a 10^5-node graph would be far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Two key insights. (1) Bitwise AND only ever stays the same or DROPS bits as you AND
in more weights, so to minimize cost you should use EVERY edge in the connected
component - more edges can only clear more bits, never raise the cost. (2) Connectivity
is all that matters: if s and t are in the same component, the answer is the AND of
ALL edge weights in that component; if not, it's -1 (and 0 when s==t). So: union-find
to group nodes, and during unioning accumulate the running AND of weights per
component root. Each query is then an O(alpha) lookup. Complexity: O((n+E+Q) alpha).
*/

import java.util.*;

class MinimumCostWalkInWeightedGraph {

    private int[] parent, rank_;

    public int[] minimumCost(int n, int[][] edges, int[][] query) {
        parent = new int[n];
        rank_ = new int[n];
        // compAnd[root] = bitwise AND of all edge weights in that component.
        // Initialize to all-ones so the first AND keeps the actual weight.
        int[] compAnd = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
            compAnd[i] = -1; // 0xFFFFFFFF: identity element for AND
        }

        // Union endpoints and fold each weight into the component's AND.
        for (int[] e : edges) {
            int a = find(e[0]), b = find(e[1]);
            int combined = compAnd[a] & compAnd[b] & e[2];
            if (a != b) {
                // Union by rank, then store the combined AND on the new root.
                if (rank_[a] < rank_[b]) { int tmp = a; a = b; b = tmp; }
                parent[b] = a;
                if (rank_[a] == rank_[b]) rank_[a]++;
                compAnd[a] = combined;
            } else {
                compAnd[a] = combined; // self-loop / multi-edge within a component
            }
        }

        int[] ans = new int[query.length];
        for (int i = 0; i < query.length; i++) {
            int s = query[i][0], t = query[i][1];
            if (s == t) ans[i] = 0;                       // trivial empty walk
            else if (find(s) != find(t)) ans[i] = -1;     // disconnected
            else ans[i] = compAnd[find(s)];               // AND of whole component
        }
        return ans;
    }

    private int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]]; // path compression (halving)
            x = parent[x];
        }
        return x;
    }

    public static void main(String[] args) {
        MinimumCostWalkInWeightedGraph sol = new MinimumCostWalkInWeightedGraph();
        System.out.println(Arrays.toString(sol.minimumCost(
            5, new int[][]{{0, 1, 7}, {1, 3, 7}, {1, 2, 1}},
            new int[][]{{0, 3}, {3, 4}}))); // [1, -1]
        System.out.println(Arrays.toString(sol.minimumCost(
            3, new int[][]{{0, 2, 7}, {0, 1, 15}, {1, 2, 6}, {1, 2, 1}},
            new int[][]{{1, 2}}))); // [0]  (component AND = 7&15&6&1 = 0)
    }
}

/* COMPLEXITY: Time O((n+E+Q)*alpha), Space O(n). TIPS/GOTCHAS: Walks can reuse edges
   so AND-ing MORE weights never increases cost -> answer = AND of the entire
   component. Init each component's AND to -1 (all ones) as the AND identity, and
   handle s==t -> 0 and disconnected -> -1. */
