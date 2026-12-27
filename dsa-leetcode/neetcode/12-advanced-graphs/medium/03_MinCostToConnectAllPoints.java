/*
Problem 03: Min Cost to Connect All Points  [Advanced Graphs | Medium]
LeetCode: 1584 - https://leetcode.com/problems/min-cost-to-connect-all-points/

--- PROBLEM STATEMENT ---
You are given an array points where points[i] = [xi, yi] is a point on a 2D plane.
The cost of connecting two points is their Manhattan distance |xi-xj| + |yi-yj|.
Return the minimum cost to make ALL points connected (there must be exactly one
simple path between any two points). This is a Minimum Spanning Tree problem on a
complete graph.
Constraints: 1 <= points.length <= 1000; -10^6 <= xi, yi <= 10^6; all points distinct.
Example:
  Input: points = [[0,0],[2,2],[3,10],[5,2],[7,0]]
  Output: 20

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build every edge between every pair of points (n^2 / 2 edges with Manhattan
weights), sort them all, then run Kruskal's with union-find. Sorting n^2 edges
costs O(n^2 log n) and O(n^2) memory for the edge list. Correct but memory-heavy
for n up to 1000 (~500k edges) and slower than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Because the graph is complete (every pair connectable), Prim's algorithm with a
dense O(n^2) implementation is ideal and uses only O(n) memory. Track the minimum
distance from the growing MST to each not-yet-added point. Repeatedly pick the
closest outside point, add it to the tree, accumulate its cost, then update every
remaining point's min distance against the newly added point. n iterations each
scanning n points => O(n^2), no heap or edge list needed.
*/

class MinCostToConnectAllPoints {

    public int minCostConnectPoints(int[][] points) {
        int n = points.length;
        if (n <= 1) return 0;

        boolean[] inMST = new boolean[n];          // points already in the tree
        int[] minDist = new int[n];                // cheapest edge from MST to point i
        java.util.Arrays.fill(minDist, Integer.MAX_VALUE);
        minDist[0] = 0;                            // start growing from point 0

        int total = 0;
        for (int iter = 0; iter < n; iter++) {
            // Pick the closest point not yet in the MST.
            int u = -1;
            for (int i = 0; i < n; i++) {
                if (!inMST[i] && (u == -1 || minDist[i] < minDist[u])) u = i;
            }
            inMST[u] = true;
            total += minDist[u];                   // add its connecting edge cost

            // Relax: update remaining points' distance against newly added u.
            for (int v = 0; v < n; v++) {
                if (!inMST[v]) {
                    int dist = Math.abs(points[u][0] - points[v][0])
                             + Math.abs(points[u][1] - points[v][1]);
                    if (dist < minDist[v]) minDist[v] = dist;
                }
            }
        }
        return total;
    }

    public static void main(String[] args) {
        MinCostToConnectAllPoints sol = new MinCostToConnectAllPoints();
        System.out.println(sol.minCostConnectPoints(
                new int[][]{{0, 0}, {2, 2}, {3, 10}, {5, 2}, {7, 0}})); // 20
        System.out.println(sol.minCostConnectPoints(new int[][]{{3, 12}, {-2, 5}, {-4, 1}})); // 18
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n).
   TIPS/GOTCHAS: Complete graph -> dense Prim beats Kruskal (no O(n^2) edge list).
   Don't double-count: each picked point contributes exactly one edge. */
