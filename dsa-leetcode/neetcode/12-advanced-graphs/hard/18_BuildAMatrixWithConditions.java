/*
Problem 18: Build a Matrix With Conditions  [Advanced Graphs | Hard]
LeetCode: 2392 - https://leetcode.com/problems/build-a-matrix-with-conditions/

--- PROBLEM STATEMENT ---
Given a positive integer k, you must build a k x k matrix containing each number
from 1 to k EXACTLY ONCE, all other cells are 0. Two constraint lists are given:
rowConditions[i] = [above_i, below_i] means above_i must appear in a row STRICTLY
above the row of below_i. colConditions[j] = [left_j, right_j] means left_j must
appear in a column STRICTLY left of right_j. Return any valid matrix, or an empty
matrix if none exists.
Constraints: 2 <= k <= 400; conditions lengths up to 1e4; values in [1, k].

Worked Example:
  Input:  k = 3, rowConditions = [[1,2],[3,2]], colConditions = [[2,1],[3,2]]
  Output: [[3,0,0],[0,0,1],[0,2,0]]  (one valid arrangement)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach tries all permutations of row positions and column positions
for the k numbers and checks every ordering against the constraints - that's
(k!)^2 possibilities, astronomically large even for small k. We need ordering
constraints satisfied simultaneously, which screams dependency ordering rather
than brute enumeration.

--- OPTIMAL (how I'd explain it in an interview) ---
The two condition sets are INDEPENDENT: rowConditions only fix relative row
order, colConditions only fix relative column order. So treat each as a directed
graph over values 1..k and TOPOLOGICALLY SORT it. The row topo-order tells us
which row each value sits in; the column topo-order tells us which column. If
either graph has a cycle, no valid arrangement exists -> return empty. Once we
have both orders, value v goes at row = rowIndex[v], col = colIndex[v]. Use
Kahn's algorithm (BFS on in-degrees) for the topological sort and detect a cycle
when the produced order doesn't contain all k values.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

class BuildAMatrixWithConditions {

    public int[][] buildMatrix(int k, int[][] rowConditions, int[][] colConditions) {
        int[] rowOrder = topoSort(k, rowConditions); // order of values down the rows
        int[] colOrder = topoSort(k, colConditions); // order of values across the cols
        if (rowOrder == null || colOrder == null) return new int[0][0]; // cycle -> impossible

        // Map value -> its row index and column index.
        int[] rowIndex = new int[k + 1];
        int[] colIndex = new int[k + 1];
        for (int i = 0; i < k; i++) rowIndex[rowOrder[i]] = i;
        for (int i = 0; i < k; i++) colIndex[colOrder[i]] = i;

        // Place each value 1..k at (rowIndex[v], colIndex[v]).
        int[][] matrix = new int[k][k];
        for (int v = 1; v <= k; v++) {
            matrix[rowIndex[v]][colIndex[v]] = v;
        }
        return matrix;
    }

    // Kahn's topological sort over values 1..k. Returns ordering, or null if cyclic.
    private int[] topoSort(int k, int[][] conditions) {
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i <= k; i++) adj.add(new ArrayList<>());
        int[] indeg = new int[k + 1];
        for (int[] c : conditions) {
            adj.get(c[0]).add(c[1]); // c[0] must come before c[1]
            indeg[c[1]]++;
        }

        Queue<Integer> q = new ArrayDeque<>();
        for (int v = 1; v <= k; v++) if (indeg[v] == 0) q.add(v);

        int[] order = new int[k];
        int idx = 0;
        while (!q.isEmpty()) {
            int u = q.poll();
            order[idx++] = u;
            for (int next : adj.get(u)) {
                if (--indeg[next] == 0) q.add(next);
            }
        }
        // If we couldn't place all k values, there is a cycle.
        return idx == k ? order : null;
    }

    public static void main(String[] args) {
        BuildAMatrixWithConditions s = new BuildAMatrixWithConditions();
        int[][] r1 = {{1,2},{3,2}}, c1 = {{2,1},{3,2}};
        int[][] m = s.buildMatrix(3, r1, c1);
        printMatrix(m); // a valid 3x3 arrangement
        int[][] r2 = {{1,2},{2,3},{3,1},{2,3}}, c2 = {{2,1}};
        printMatrix(s.buildMatrix(3, r2, c2)); // [] (cycle in row conditions)
    }

    private static void printMatrix(int[][] m) {
        if (m.length == 0) { System.out.println("[]"); return; }
        for (int[] row : m) System.out.println(java.util.Arrays.toString(row));
        System.out.println("---");
    }
}

/* COMPLEXITY: Time O(k + conditions), Space O(k + conditions).
   TIPS/GOTCHAS: Row and column orderings are fully independent topo sorts. A cycle
   in EITHER graph -> return empty matrix. Map value->index from each order. */
