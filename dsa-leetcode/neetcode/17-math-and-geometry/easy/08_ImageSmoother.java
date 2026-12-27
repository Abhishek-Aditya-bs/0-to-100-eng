/*
Problem 08: Image Smoother  [Math & Geometry | Easy]
LeetCode: 661 - https://leetcode.com/problems/image-smoother/

--- PROBLEM STATEMENT ---
An image smoother is a filter where each cell of the output is the rounded-DOWN average of
that cell and its surrounding 8 neighbors (the cell plus the up-to-8 cells around it). Cells
near borders/corners simply use fewer neighbors. Given an m x n integer matrix img, return
the smoothed image.
Constraints: 1 <= m, n <= 200; 0 <= img[i][j] <= 255.

Example:
  Input:  img = [[1,1,1],
                 [1,0,1],
                 [1,1,1]]
  Output: [[0,0,0],
           [0,0,0],
           [0,0,0]]
  (center = (1+1+1+1+0+1+1+1+1)/9 = 8/9 = 0 floored; corner = (1+1+1+0)/4 = 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The brute idea would be to compute prefix sums over the 2D grid so each 3x3 block sum is O(1),
giving O(m*n) overall. But since each cell only has at most 9 contributing neighbors, a direct
per-cell scan of its 3x3 window is already O(9*m*n) = O(m*n), so the prefix-sum machinery adds
complexity without improving the asymptotic cost for this small fixed window.

--- OPTIMAL (how I'd explain it in an interview) ---
For each cell (i, j), iterate over the 3x3 block of offsets (di, dj) in {-1, 0, 1}, skip any
neighbor that falls outside the grid bounds, accumulate the sum and a count of valid cells,
then store sum / count (integer division floors automatically for non-negative values). Write
results into a NEW matrix so in-progress updates don't corrupt neighbors still being read.
This is O(m*n) time with a constant 9-cell window and O(m*n) output space.
*/

class ImageSmoother {

    static int[][] imageSmoother(int[][] img) {
        int m = img.length, n = img[0].length;
        int[][] res = new int[m][n];
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                int sum = 0, count = 0;
                // scan the 3x3 window centered at (i, j)
                for (int di = -1; di <= 1; di++) {
                    for (int dj = -1; dj <= 1; dj++) {
                        int r = i + di, c = j + dj;
                        if (r >= 0 && r < m && c >= 0 && c < n) {  // skip out-of-bounds
                            sum += img[r][c];
                            count++;
                        }
                    }
                }
                res[i][j] = sum / count;   // floor of the average (values are non-negative)
            }
        }
        return res;
    }

    public static void main(String[] args) {
        int[][] a = {{1, 1, 1}, {1, 0, 1}, {1, 1, 1}};
        System.out.println(java.util.Arrays.deepToString(imageSmoother(a)));
        // [[0, 0, 0], [0, 0, 0], [0, 0, 0]]
        int[][] b = {{100, 200, 100}, {200, 50, 200}, {100, 200, 100}};
        System.out.println(java.util.Arrays.deepToString(imageSmoother(b)));
        // [[137, 141, 137], [141, 138, 141], [137, 141, 137]]
    }
}

/* COMPLEXITY: Time O(m*n) (constant 9-cell window), Space O(m*n) for the output.
   TIPS/GOTCHAS: Write to a NEW matrix - mutating in place corrupts neighbors. Integer
   division floors for non-negative ints, exactly what "rounded down" needs. */
