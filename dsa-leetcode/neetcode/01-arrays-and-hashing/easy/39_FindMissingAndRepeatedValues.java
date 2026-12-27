/*
Problem 39: Find Missing and Repeated Values  [Arrays & Hashing | Easy]
LeetCode: 2965 - https://leetcode.com/problems/find-missing-and-repeated-values/

--- PROBLEM STATEMENT ---
You are given a 0-indexed n x n integer matrix grid whose values are in the range [1, n^2].
Each integer from 1 to n^2 appears exactly once EXCEPT one value a which appears twice and
one value b which is missing. Return an array ans of size 2 where ans[0] = a (the repeated
value) and ans[1] = b (the missing value).

Constraints:
  2 <= n == grid.length == grid[i].length <= 50
  1 <= grid[i][j] <= n * n
  Exactly one value repeats (twice) and exactly one value is missing.

Example:
  Input:  grid = [[9,1,7],[8,9,2],[3,4,6]]
  Output: [9,5]
  (9 appears twice; 5 in range 1..9 never appears.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to count occurrences of every value, e.g. with a frequency array of size
n^2+1. Walk the grid incrementing counts, then scan 1..n^2: the value with count 2 is the
repeated one and the value with count 0 is the missing one. This is O(n^2) time and O(n^2)
extra space for the count array. It is correct and easy but uses linear extra space relative
to the number of cells.

--- OPTIMAL (how I'd explain it in an interview) ---
I use math to avoid the count array. Let m = n^2. The sum of 1..m is m(m+1)/2 and the sum of
squares is m(m+1)(2m+1)/6. Let S and Sq be the actual sum and sum-of-squares over the grid.
Then (S - expectedSum) = a - b and (Sq - expectedSq) = a^2 - b^2 = (a-b)(a+b). Dividing gives
a+b, and combined with a-b I solve the two-equation system to recover a and b directly in
O(n^2) time and O(1) extra space.
*/

class FindMissingAndRepeatedValues {
    public int[] findMissingAndRepeatedValues(int[][] grid) {
        int n = grid.length;
        long m = (long) n * n;                         // total count of distinct expected values

        // Expected sums for the full set {1..m} using closed-form formulas.
        long expectedSum = m * (m + 1) / 2;            // 1 + 2 + ... + m
        long expectedSq = m * (m + 1) * (2 * m + 1) / 6; // 1^2 + 2^2 + ... + m^2

        long actualSum = 0, actualSq = 0;              // observed totals from the grid
        for (int[] row : grid) {
            for (int v : row) {
                actualSum += v;
                actualSq += (long) v * v;
            }
        }

        // a = repeated (counted twice), b = missing (counted zero times).
        long diff = actualSum - expectedSum;           // = a - b
        long sqDiff = actualSq - expectedSq;           // = a^2 - b^2 = (a-b)(a+b)
        long sum = sqDiff / diff;                      // = a + b  (diff != 0 since a != b)

        long a = (sum + diff) / 2;                      // solve: a = ((a+b)+(a-b))/2
        long b = (sum - diff) / 2;                      // b = ((a+b)-(a-b))/2
        return new int[]{(int) a, (int) b};
    }

    public static void main(String[] args) {
        FindMissingAndRepeatedValues s = new FindMissingAndRepeatedValues();
        int[] r1 = s.findMissingAndRepeatedValues(new int[][]{{1, 3}, {2, 2}});
        System.out.println(r1[0] + ", " + r1[1]); // expected 2, 4
        int[] r2 = s.findMissingAndRepeatedValues(new int[][]{{9, 1, 7}, {8, 9, 2}, {3, 4, 6}});
        System.out.println(r2[0] + ", " + r2[1]); // expected 9, 5
    }
}

/* COMPLEXITY: Time O(n^2), Space O(1).  TIPS/GOTCHAS: Use long for sums/squares (n^2 up to 2500,
   sum of squares can overflow int). A frequency-array solution is just as accepted if math feels risky. */
