/*
Problem 31: Brick Wall  [Arrays & Hashing | Medium]
LeetCode: 554 - https://leetcode.com/problems/brick-wall/

--- PROBLEM STATEMENT ---
There is a rectangular brick wall in front of you with n rows of bricks. The i-th row
has some bricks each of the same height (i.e. 1) but they can be of different widths.
The total width of each row is the same. Draw a vertical line from the top to the bottom
and cross the least number of bricks. If the line goes through an edge between two bricks
(the gap), that brick is NOT crossed. You cannot draw the line along either of the two
vertical edges of the wall (the line must cross at least one brick if it must go through
a row that has no aligned gap). Return the minimum number of bricks the line crosses.

Constraints:
- n == wall.length, 1 <= n <= 10^4
- 1 <= wall[i].length <= 10^4
- 1 <= sum(wall[i].length) <= 2*10^4
- Each row width sum is the same.

Example:
Input:  wall = [[1,2,2,1],[3,1,2],[1,3,2],[2,4],[3,1,2],[1,3,1,1]]
Output: 2
(The optimal vertical line passes through gaps at offset 4 for most rows; only 2 rows are crossed.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea: for every possible horizontal offset position where a line could be drawn
(from 1 up to width-1), walk through every row and count how many bricks that position
cuts through. Track the minimum across all offsets. If the total width is W and there are
n rows, this is O(W * total_bricks) which is far too slow when W is large. The brute force
essentially re-scans the whole wall for each candidate line position, wasting work.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a vertical line crosses fewer bricks when it passes through more brick edges
(gaps). Instead of counting bricks crossed, count how many rows have a GAP at each offset.
For each row I accumulate prefix sums of brick widths (excluding the last brick edge, which
is the wall's right boundary), and tally each gap offset in a HashMap. The offset with the
most gaps is where the line crosses the fewest bricks. Answer = totalRows - maxGapsAtAnyOffset.
This is O(total_bricks) time using a single hash map of edge frequencies.
*/

import java.util.*;

class BrickWall {
    public int leastBricks(List<List<Integer>> wall) {
        // map: gap-offset -> number of rows that have an edge (gap) at that offset
        Map<Integer, Integer> gapCount = new HashMap<>();
        int maxGaps = 0; // most rows sharing a single gap offset

        for (List<Integer> row : wall) {
            int edge = 0; // running prefix sum = position of brick's right edge
            // iterate all but the LAST brick: the final edge is the wall boundary, not a valid gap
            for (int i = 0; i < row.size() - 1; i++) {
                edge += row.get(i);                       // advance to this brick's right edge
                int c = gapCount.merge(edge, 1, Integer::sum); // count rows with a gap here
                maxGaps = Math.max(maxGaps, c);           // track the most popular gap
            }
        }

        // crossing fewest bricks = total rows minus rows we can slip through via a shared gap
        return wall.size() - maxGaps;
    }

    public static void main(String[] args) {
        BrickWall sol = new BrickWall();

        List<List<Integer>> wall1 = Arrays.asList(
            Arrays.asList(1, 2, 2, 1),
            Arrays.asList(3, 1, 2),
            Arrays.asList(1, 3, 2),
            Arrays.asList(2, 4),
            Arrays.asList(3, 1, 2),
            Arrays.asList(1, 3, 1, 1)
        );
        System.out.println(sol.leastBricks(wall1)); // expected 2

        List<List<Integer>> wall2 = Arrays.asList(
            Arrays.asList(1),
            Arrays.asList(1),
            Arrays.asList(1)
        );
        System.out.println(sol.leastBricks(wall2)); // expected 3 (no internal gaps; line crosses every row)
    }
}

/* COMPLEXITY: Time O(total number of bricks), Space O(distinct gap offsets).
   TIPS/GOTCHAS: Skip the last brick of each row (its edge is the wall boundary). A wall
   of single bricks per row has no gaps, so the answer equals the row count. */
