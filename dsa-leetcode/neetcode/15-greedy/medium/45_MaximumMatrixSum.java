/*
Problem 45: Maximum Matrix Sum  [Greedy | Medium]
LeetCode: 1975 - https://leetcode.com/problems/maximum-matrix-sum/

--- PROBLEM STATEMENT ---
You are given an n x n integer matrix. In one operation you may pick two ADJACENT (sharing an
edge) cells and multiply BOTH of their values by -1. You may perform this any number of times.
Return the maximum possible sum of the matrix's elements after applying operations optimally.
Constraints: n == matrix.length == matrix[i].length, 2 <= n <= 250, -10^5 <= matrix[i][j] <= 10^5.
Example: Input matrix = [[1,-1],[-1,1]] -> Output 4
  (flip the two -1s together -> all become 1 -> sum 4).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You might try BFS/DFS over reachable matrix configurations, applying every adjacent-pair flip and
exploring states. The state space is exponential (each cell sign can vary), so this blows up
immediately even for small n. Simulating flips also obscures the underlying invariant.

--- OPTIMAL (how I'd explain it in an interview) ---
Each operation flips the sign of two cells, so the PARITY of the number of negative entries is
invariant. Because flips can move a negative sign to any adjacent cell, we can route two negatives
together and cancel them. Therefore: if the count of negatives is EVEN, we can make every entry
non-negative -> answer is the sum of absolute values. If it is ODD, exactly one negative must
remain; to minimize its damage, leave it on the element with the SMALLEST absolute value. So
answer = sum(|a|) - (odd ? 2 * min|a| : 0). One linear pass, O(n^2).
*/

class MaximumMatrixSum {
    static long maxMatrixSum(int[][] matrix) {
        long sumAbs = 0;                  // sum of absolute values (best case, all positive)
        int negatives = 0;                // how many entries are strictly negative
        int minAbs = Integer.MAX_VALUE;   // smallest absolute value (cheapest to leave negative)
        for (int[] row : matrix) {
            for (int v : row) {
                int a = Math.abs(v);
                sumAbs += a;
                if (v < 0) negatives++;
                minAbs = Math.min(minAbs, a);
            }
        }
        // Even negatives -> all can be made positive. Odd -> one negative stays on min|a|.
        if (negatives % 2 == 0) return sumAbs;
        return sumAbs - 2L * minAbs;      // subtract twice (flip +min to -min costs 2*min)
    }

    public static void main(String[] args) {
        System.out.println(maxMatrixSum(new int[][]{{1, -1}, {-1, 1}}));           // 4
        System.out.println(maxMatrixSum(new int[][]{{1, 2, 3}, {-1, -2, -3}, {1, 2, 3}})); // 16
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1).
   TIPS/GOTCHAS: Parity of negatives is the invariant. A zero counts as |0|=0, so if any zero
   exists the odd case costs nothing (min|a| = 0). Use long for the sum to avoid overflow. */
