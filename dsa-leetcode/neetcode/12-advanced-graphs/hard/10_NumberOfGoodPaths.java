/*
Problem 10: Number of Good Paths  [Advanced Graphs | Hard]
LeetCode: 2421 - https://leetcode.com/problems/number-of-good-paths/

--- PROBLEM STATEMENT ---
There is a tree (connected, undirected, acyclic) of n nodes numbered 0..n-1 with
n-1 edges. You are given a 0-indexed integer array vals of length n where vals[i]
is the value of the i-th node, and a 2D array edges. A good path is a simple path
such that: (1) the starting node and ending node have the SAME value, and (2) all
nodes between the start and end (inclusive) have values <= the start/end value.
Return the number of distinct good paths. A single node counts as a good path (start
== end), and a path and its reverse are considered the same path.
Constraints: 1 <= n <= 3*10^4; 0 <= vals[i] <= 10^5.
Example:
  Input:  vals = [1,3,2,1,3], edges = [[0,1],[0,2],[2,3],[2,4]]
  Output: 6

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could enumerate every pair of nodes with equal value, then for each pair walk the
unique tree path between them and verify no intermediate node exceeds that value.
Finding and checking each path is O(n), and there can be O(n^2) equal-value pairs, so
this is O(n^3) worst case - far too slow for n up to 30000.

--- OPTIMAL (how I'd explain it in an interview) ---
Process nodes in increasing value order and grow connected components with union-find.
Sort edges so we only union an edge once BOTH endpoints have value <= the current
threshold (sort by max endpoint value). For each component root, track maxVal in that
component and how many nodes equal that max. When two components merge: if their max
values are equal, the cnt_a nodes on one side each pair with the cnt_b nodes on the
other to form good paths -> add cnt_a*cnt_b, and the merged count is cnt_a+cnt_b. If
the maxima differ, the smaller-max side contributes nothing new, so the merged max/
count is just the larger side's. Add n at the end for single-node paths. O(n log n).
*/

import java.util.*;

class NumberOfGoodPaths {

    private int[] parent;
    private int[] maxVal;   // maxVal[root] = max node value in that component
    private int[] cntMax;   // cntMax[root] = how many nodes equal maxVal[root]

    public int numberOfGoodPaths(int[] vals, int[][] edges) {
        int n = vals.length;
        parent = new int[n];
        maxVal = new int[n];
        cntMax = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
            maxVal[i] = vals[i]; // each node starts as its own component
            cntMax[i] = 1;
        }

        // Activate edges in ascending order of their larger endpoint value, so when an
        // edge is processed both endpoints are already "revealed" up to that threshold.
        Arrays.sort(edges, (a, b) ->
            Math.max(vals[a[0]], vals[a[1]]) - Math.max(vals[b[0]], vals[b[1]]));

        int goodPaths = n; // every single node is a trivial good path

        for (int[] e : edges) {
            int ra = find(e[0]), rb = find(e[1]);
            if (ra == rb) continue;

            if (maxVal[ra] == maxVal[rb]) {
                // Same peak value on both sides: each max-node on the left pairs with
                // each on the right to form a new good path.
                goodPaths += cntMax[ra] * cntMax[rb];
                int newCnt = cntMax[ra] + cntMax[rb];
                parent[rb] = ra;
                cntMax[ra] = newCnt;       // maxVal[ra] unchanged (same value)
            } else if (maxVal[ra] > maxVal[rb]) {
                // Lower-max component absorbed; no new equal-value pairs created.
                parent[rb] = ra;           // ra keeps its larger max & count
            } else {
                parent[ra] = rb;           // rb keeps its larger max & count
            }
        }
        return goodPaths;
    }

    private int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]]; // path compression (halving)
            x = parent[x];
        }
        return x;
    }

    public static void main(String[] args) {
        NumberOfGoodPaths sol = new NumberOfGoodPaths();
        System.out.println(sol.numberOfGoodPaths(
            new int[]{1, 3, 2, 1, 3}, new int[][]{{0, 1}, {0, 2}, {2, 3}, {2, 4}})); // 6
        System.out.println(sol.numberOfGoodPaths(
            new int[]{1, 1, 2, 2, 3}, new int[][]{{0, 1}, {1, 2}, {2, 3}, {2, 4}})); // 7
        System.out.println(sol.numberOfGoodPaths(new int[]{1}, new int[][]{})); // 1
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n). TIPS/GOTCHAS: Process edges in ascending
   max-endpoint order. Track per-component max value and count of nodes at that max.
   Equal maxima on merge -> add cnt_a*cnt_b good paths; differing maxima add none.
   Don't forget the +n single-node paths. */
