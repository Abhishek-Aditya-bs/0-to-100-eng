/*
Problem 82: Range Sum Query 2D - Mutable  [Arrays & Hashing | Medium]
LeetCode: 308 - https://leetcode.com/problems/range-sum-query-2d-mutable/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a 2D matrix, support two operations efficiently while the matrix can change:
  - NumMatrix(int[][] matrix): initialize with the given matrix.
  - void update(int row, int col, int val): set matrix[row][col] = val.
  - int sumRegion(int row1, int col1, int row2, int col2): return the sum of the submatrix
    bounded by (row1,col1) top-left and (row2,col2) bottom-right, inclusive.
There may be many calls to update and sumRegion interleaved.
Constraints: m, n <= ~200; up to 10^4 calls to sumRegion and update each; -10^5 <= val <= 10^5;
0 <= row1 <= row2 < m; 0 <= col1 <= col2 < n.

Worked example:
  NumMatrix([[3,0,1,4,2],[5,6,3,2,1],[1,2,0,1,5],[4,1,0,1,7],[1,0,3,0,5]])
  sumRegion(2,1,4,3) -> 8
  update(3,2,2)
  sumRegion(2,1,4,3) -> 10

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep the matrix as-is. update is trivial O(1). For sumRegion, iterate over every cell in the
queried rectangle and add them up, costing O(rows*cols) per query, up to O(m*n) worst case.
A 2D prefix-sum array makes queries O(1) but then every update forces an O(m*n) rebuild of the
prefix sums, so neither static structure handles the mixed update+query workload well.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a 2D Binary Indexed Tree (Fenwick tree) which supports both point updates and prefix-sum
queries in O(log m * log n). The BIT stores cumulative sums indexed 1-based. A point update adds a
delta and propagates to all responsible nodes (i += i & -i). A prefix query sumPrefix(r,c) returns
the sum of the top-left rectangle [0..r][0..c] by walking back (i -= i & -i). Then sumRegion uses
2D inclusion-exclusion: pre(r2,c2) - pre(r1-1,c2) - pre(r2,c1-1) + pre(r1-1,c1-1). For update we
store the original values and apply the delta (newVal - oldVal) to the tree.
*/

class RangeSumQuery2DMutable {

    // ---- The required class for LeetCode is NumMatrix; implemented with a 2D BIT. ----
    static class NumMatrix {
        private int m, n;
        private int[][] tree;   // 1-indexed Fenwick tree
        private int[][] nums;   // current values, to compute deltas on update

        public NumMatrix(int[][] matrix) {
            if (matrix == null || matrix.length == 0 || matrix[0].length == 0) return;
            m = matrix.length;
            n = matrix[0].length;
            tree = new int[m + 1][n + 1];
            nums = new int[m][n];
            // Build by issuing an update from 0 for each cell (O(m*n*log m*log n) build).
            for (int i = 0; i < m; i++)
                for (int j = 0; j < n; j++)
                    update(i, j, matrix[i][j]);
        }

        // Set cell (row,col) to val by applying the delta to the BIT.
        public void update(int row, int col, int val) {
            int delta = val - nums[row][col]; // how much this cell changes
            nums[row][col] = val;
            // BIT is 1-indexed; propagate the delta to all affected nodes.
            for (int i = row + 1; i <= m; i += i & (-i))
                for (int j = col + 1; j <= n; j += j & (-j))
                    tree[i][j] += delta;
        }

        // Sum of rectangle from origin (0,0) to (row,col) inclusive, using 1-indexed BIT.
        private int prefix(int row, int col) {
            int sum = 0;
            for (int i = row; i > 0; i -= i & (-i))
                for (int j = col; j > 0; j -= j & (-j))
                    sum += tree[i][j];
            return sum;
        }

        // Inclusion-exclusion over four prefix rectangles (indices shifted to 1-based).
        public int sumRegion(int row1, int col1, int row2, int col2) {
            return prefix(row2 + 1, col2 + 1)
                 - prefix(row1, col2 + 1)
                 - prefix(row2 + 1, col1)
                 + prefix(row1, col1);
        }
    }

    public static void main(String[] args) {
        int[][] matrix = {
            {3, 0, 1, 4, 2},
            {5, 6, 3, 2, 1},
            {1, 2, 0, 1, 5},
            {4, 1, 0, 1, 7},
            {1, 0, 3, 0, 5}
        };
        NumMatrix nm = new NumMatrix(matrix);
        System.out.println(nm.sumRegion(2, 1, 4, 3)); // 8
        nm.update(3, 2, 2);                            // matrix[3][2]: 0 -> 2
        System.out.println(nm.sumRegion(2, 1, 4, 3)); // 10
    }
}

/* COMPLEXITY: Time O(log m * log n) per update and per sumRegion; build is O(m*n*log m*log n). Space O(m*n).
   TIPS/GOTCHAS: BIT is 1-indexed, so shift +1 everywhere; update takes a DELTA (new-old), not the raw value,
   so keep a copy of current values. The inclusion-exclusion uses row1/col1 (not -1) because of the +1 shift. */
