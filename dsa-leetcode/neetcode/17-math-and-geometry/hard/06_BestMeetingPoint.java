/*
Problem 06: Best Meeting Point  [Math & Geometry | Hard]
LeetCode: 296 - https://leetcode.com/problems/best-meeting-point/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an m x n binary grid where each 1 marks a friend's home, return the minimal total
travel distance so that all friends meet at one common cell. Distance is Manhattan
distance: |p1.x - p2.x| + |p1.y - p2.y|. The meeting point may be any grid cell.

Constraints:
  m == grid.length, n == grid[0].length
  1 <= m, n <= 200
  grid[i][j] is 0 or 1, and there is at least one friend (a 1).

Example:
  Input:  grid = [[1,0,0,0,1],
                  [0,0,0,0,0],
                  [0,0,1,0,0]]
  Output: 6
  Explanation: Meeting at (0,2) costs 2 + 2 + 2 = 6, which is minimal.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every cell as a candidate meeting point and, for each, sum the Manhattan distances
from all friends to it, keeping the minimum. With up to m*n candidate cells and up to
m*n friends, that's O((m*n)^2) time, i.e. up to ~1.6 billion ops for a 200x200 grid --
too slow, though it's the obvious correct baseline.

--- OPTIMAL (how I'd explain it in an interview) ---
Manhattan distance separates into independent x and y components, so I can minimize the
row-distance and column-distance problems separately, each a 1-D problem. For points on
a line, the total absolute distance is minimized at the MEDIAN of their coordinates. So
I collect all friends' row indices and all column indices, the answer is the summed
distances of each list to its median. I gather rows in sorted order naturally (scan top
to bottom) and columns by scanning column-by-column so both lists are sorted, then pair
inward from both ends -- each pair contributes (right - left). This is O(m*n).
*/

import java.util.ArrayList;
import java.util.List;

class BestMeetingPoint {

    public int minTotalDistance(int[][] grid) {
        List<Integer> rows = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();

        // Scan rows top-to-bottom so the row list is already sorted ascending.
        for (int i = 0; i < grid.length; i++) {
            for (int j = 0; j < grid[0].length; j++) {
                if (grid[i][j] == 1) rows.add(i);
            }
        }
        // Scan column-by-column so the column list is already sorted ascending.
        for (int j = 0; j < grid[0].length; j++) {
            for (int i = 0; i < grid.length; i++) {
                if (grid[i][j] == 1) cols.add(j);
            }
        }

        // Total distance = (distance of rows to their median) + (distance of cols to median).
        return minDistance1D(rows) + minDistance1D(cols);
    }

    // Sum of absolute distances to the median for a sorted list; pair ends inward.
    private int minDistance1D(List<Integer> sorted) {
        int total = 0;
        int lo = 0, hi = sorted.size() - 1;
        while (lo < hi) {
            // Each outer pair contributes (hi - lo) regardless of where the median lands.
            total += sorted.get(hi) - sorted.get(lo);
            lo++;
            hi--;
        }
        return total;
    }

    public static void main(String[] args) {
        BestMeetingPoint s = new BestMeetingPoint();
        int[][] grid = {
                {1, 0, 0, 0, 1},
                {0, 0, 0, 0, 0},
                {0, 0, 1, 0, 0}
        };
        System.out.println(s.minTotalDistance(grid)); // 6
        System.out.println(s.minTotalDistance(new int[][]{{1, 1}})); // 1
    }
}

/* COMPLEXITY: Time O(m*n), Space O(number of friends).
   TIPS/GOTCHAS: Manhattan distance decomposes into independent x and y -> minimize each at its
   MEDIAN, not the mean. Collect rows/cols in sorted order so no extra sort is needed. */
