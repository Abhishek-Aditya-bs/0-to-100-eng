/*
Problem 12: Check if Grid can be Cut into Sections  [Intervals | Medium]
LeetCode: 3394 - https://leetcode.com/problems/check-if-grid-can-be-cut-into-sections/

--- PROBLEM STATEMENT ---
You are given an integer n representing an n x n grid (origin at bottom-left), and a 2D array
rectangles where rectangles[i] = [startx, starty, endx, endy] gives the bottom-left and top-right
corners of a non-overlapping rectangle. Determine whether you can make either two horizontal OR
two vertical cuts so that the three resulting sections each contain at least one rectangle, and
every rectangle lies entirely within exactly one section. Return true if possible, else false.

Constraints:
  3 <= n <= 10^9
  3 <= rectangles.length <= 10^5
  0 <= startx < endx <= n, 0 <= starty < endy <= n
  No two rectangles overlap.

Example:
  Input:  n = 4, rectangles = [[0,2,2,4],[1,0,3,2],[2,2,3,4],[3,0,4,2],[3,2,4,4]]
  Output: false   (no pair of horizontal or vertical cuts splits it into 3 non-empty sections)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Two cuts produce three slabs. A cut at coordinate c is "clean" only if no rectangle straddles it.
Naively, try every candidate cut line (each rectangle's start/end edge) and for each pair of lines
check all rectangles to see if they fall cleanly into the three groups. With O(R) candidate lines
and O(R) verification per pair, that's O(R^3) which is far too slow for R = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
The two axes are independent: try the x-projection (vertical cuts) and the y-projection (horizontal
cuts) separately. Project each rectangle to an interval on the chosen axis ([startx,endx] or
[starty,endy]), sort the intervals by start, then sweep merging overlaps. Each "gap" between two
merged non-overlapping interval groups is a valid cut line. If the merge produces at least 3
disjoint groups (i.e. at least 2 gaps), two clean cuts exist on that axis. Check both axes; return
true if either works. Time O(R log R).
*/

import java.util.Arrays;

class CheckIfGridCanBeCutIntoSections {

    public boolean checkValidCuts(int n, int[][] rectangles) {
        // Independent axes: vertical cuts use x-interval [0]=startx,[2]=endx;
        // horizontal cuts use y-interval [1]=starty,[3]=endy.
        return canSplit(rectangles, 0, 2) || canSplit(rectangles, 1, 3);
    }

    // Returns true if projecting rectangles onto the axis given by (startIdx,endIdx)
    // yields at least 3 disjoint groups -> at least 2 clean cut lines.
    private boolean canSplit(int[][] rects, int startIdx, int endIdx) {
        int R = rects.length;

        // Build intervals on the chosen axis.
        int[][] intervals = new int[R][2];
        for (int i = 0; i < R; i++) {
            intervals[i][0] = rects[i][startIdx];
            intervals[i][1] = rects[i][endIdx];
        }

        // Sort intervals by start coordinate.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));

        int gaps = 0;                 // number of clean cut lines (disjoint group boundaries)
        int curEnd = intervals[0][1]; // running max end of the current merged group

        for (int i = 1; i < R; i++) {
            int s = intervals[i][0], e = intervals[i][1];
            if (s >= curEnd) {
                // This interval starts at/after the current group's end -> a clean gap exists here.
                gaps++;
                if (gaps == 2) return true; // two clean cuts found -> three sections
                curEnd = e;
            } else {
                // Overlaps the current group -> extend the group's end.
                curEnd = Math.max(curEnd, e);
            }
        }

        return false;
    }

    public static void main(String[] args) {
        CheckIfGridCanBeCutIntoSections sol = new CheckIfGridCanBeCutIntoSections();

        // Expected: true (horizontal cuts at y=2 and y=4 split into 3 row-slabs).
        System.out.println(sol.checkValidCuts(5,
                new int[][]{{1, 0, 5, 2}, {0, 2, 2, 4}, {3, 2, 5, 3}, {0, 4, 4, 5}}));

        // Expected: false.
        System.out.println(sol.checkValidCuts(4,
                new int[][]{{0, 2, 2, 4}, {1, 0, 3, 2}, {2, 2, 3, 4}, {3, 0, 4, 2}, {3, 2, 4, 4}}));
    }
}

/* COMPLEXITY: Time O(R log R), Space O(R).
   TIPS/GOTCHAS: Touching intervals (s == curEnd) DO form a valid cut line (rectangles share an edge
   but don't overlap), so use s >= curEnd, not s > curEnd. The two axes are fully independent. */
