/*
Problem 01: Count Servers that Communicate  [Graphs | Medium]
LeetCode: 1267 - https://leetcode.com/problems/count-servers-that-communicate/

--- PROBLEM STATEMENT ---
You are given a map of a server center represented as a m*n integer matrix grid,
where 1 means a server is located at that cell and 0 means no server. Two servers
"communicate" if they are on the same row OR the same column. Return the number of
servers that communicate with at least one other server.
Constraints: m == grid.length, n == grid[i].length, 1 <= m,n <= 250, grid[i][j] in {0,1}.

Example:
  Input: grid = [[1,1,0,0],[0,0,1,0],[0,0,1,0],[0,0,0,1]]
  Output: 4
  (The 1 at row3/col3 is isolated; the two in row0 communicate, and the two in col2
   communicate -> 2 + 2 = 4.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every server cell, scan its entire row and entire column to check whether any other
server shares that row or column; if so count it. For an m*n grid with up to m*n servers
each scan costs O(m+n), giving O(m*n*(m+n)) time which is wasteful because we re-scan the
same rows/columns repeatedly. Space is O(1).

--- OPTIMAL (how I'd explain it in an interview) ---
A server communicates iff its row has >1 server or its column has >1 server. So I first
do one pass to count servers per row (rowCount[]) and per column (colCount[]). In a second
pass over each server cell, I add it to the answer if rowCount[r] > 1 OR colCount[c] > 1.
This is O(m*n) time and O(m+n) space and avoids any repeated scanning.
*/

class CountServersThatCommunicate {
    public int countServers(int[][] grid) {
        int m = grid.length, n = grid[0].length;
        int[] rowCount = new int[m]; // servers per row
        int[] colCount = new int[n]; // servers per column

        // Pass 1: tally servers in each row and column
        for (int r = 0; r < m; r++)
            for (int c = 0; c < n; c++)
                if (grid[r][c] == 1) { rowCount[r]++; colCount[c]++; }

        // Pass 2: a server communicates if its row or column has another server
        int count = 0;
        for (int r = 0; r < m; r++)
            for (int c = 0; c < n; c++)
                if (grid[r][c] == 1 && (rowCount[r] > 1 || colCount[c] > 1))
                    count++;
        return count;
    }

    public static void main(String[] args) {
        CountServersThatCommunicate sol = new CountServersThatCommunicate();
        int[][] g1 = {{1,0},{1,1}};
        System.out.println(sol.countServers(g1)); // expected 3
        int[][] g2 = {{1,1,0,0},{0,0,1,0},{0,0,1,0},{0,0,0,1}};
        System.out.println(sol.countServers(g2)); // expected 4
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m+n).
   TIPS/GOTCHAS: An isolated server (alone in both its row AND column) is NOT counted.
   Pre-counting rows/cols avoids the O(m+n) per-cell rescan of the brute force. */
