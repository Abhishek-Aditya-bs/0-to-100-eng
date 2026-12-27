/*
Problem 06: Number of Ships in a Rectangle  [Arrays & Hashing | Hard]
LeetCode: 1274 - https://leetcode.com/problems/number-of-ships-in-a-rectangle/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
INTERACTIVE problem. Ships sit on integer points of a Cartesian plane; each integer
point holds at most one ship. You are given a black-box API
  Sea.hasShips(topRight, bottomLeft)
which returns true iff there is at least one ship inside the axis-aligned rectangle
defined by those two corner points (boundary inclusive). Given the top-right and
bottom-left corners of a rectangle, return the number of ships inside it WITHOUT
knowing the ships' positions.
Constraints: at most 10 ships in the queried rectangle; at most 400 calls to
hasShips allowed; 0 <= x,y <= 1000; topRight != bottomLeft.

Example:
  ships = [[1,1],[2,2],[3,3],[5,5]], topRight = [4,4], bottomLeft = [0,0]
  Output: 3   (ships at (1,1),(2,2),(3,3) lie inside; (5,5) is outside)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Scan every integer point in the rectangle and call hasShips on that single 1x1 cell
to test for a ship. For a 1000x1000 region that is up to ~10^6 calls — astronomically
over the 400-call budget. Even a coarse grid sweep without pruning blows the limit.

--- OPTIMAL (how I'd explain it in an interview) ---
Divide and conquer (quadtree). If hasShips is false for the current rectangle,
return 0 immediately (prune the whole empty region). If the rectangle has collapsed
to a single point and hasShips is true, return 1. Otherwise split the rectangle into
four quadrants along the midpoints and recurse, summing the results. Because the
region halves in each dimension, depth is ~log(1000) ~ 10; with <=10 ships the
pruning keeps total calls under 4*10*10 = 400, satisfying the budget. Time is
O(ships * log(maxDim)).
*/

class NumberOfShipsInARectangle {

    // ---- Stub support classes so this file compiles and main() can demo it. ----
    // On LeetCode, Point and Sea are provided; do NOT redefine them there.
    static class Point {
        int x, y;
        Point(int x, int y) { this.x = x; this.y = y; }
    }

    // Demo Sea: backed by a known ship list. The real judge hides the ships.
    static class Sea {
        private final int[][] ships;
        Sea(int[][] ships) { this.ships = ships; }
        public boolean hasShips(Point topRight, Point bottomLeft) {
            for (int[] s : ships) {
                if (s[0] >= bottomLeft.x && s[0] <= topRight.x
                        && s[1] >= bottomLeft.y && s[1] <= topRight.y) {
                    return true;
                }
            }
            return false;
        }
    }
    // ---------------------------------------------------------------------------

    public int countShips(Sea sea, Point topRight, Point bottomLeft) {
        // Empty or invalid rectangle (no area in either dimension is fine; we check below).
        if (bottomLeft.x > topRight.x || bottomLeft.y > topRight.y) return 0;

        // Prune: if no ship anywhere in this rectangle, stop.
        if (!sea.hasShips(topRight, bottomLeft)) return 0;

        // Single point that has a ship -> exactly one ship here.
        if (topRight.x == bottomLeft.x && topRight.y == bottomLeft.y) return 1;

        // Split into four quadrants around the midpoints.
        int midX = (topRight.x + bottomLeft.x) / 2;
        int midY = (topRight.y + bottomLeft.y) / 2;

        // Bottom-left quadrant: [bottomLeft .. (midX, midY)]
        int count = countShips(sea, new Point(midX, midY), bottomLeft);
        // Top-left quadrant: x in [bottomLeft.x..midX], y in [midY+1..topRight.y]
        count += countShips(sea, new Point(midX, topRight.y), new Point(bottomLeft.x, midY + 1));
        // Bottom-right quadrant: x in [midX+1..topRight.x], y in [bottomLeft.y..midY]
        count += countShips(sea, new Point(topRight.x, midY), new Point(midX + 1, bottomLeft.y));
        // Top-right quadrant: x in [midX+1..topRight.x], y in [midY+1..topRight.y]
        count += countShips(sea, new Point(topRight.x, topRight.y), new Point(midX + 1, midY + 1));

        return count;
    }

    public static void main(String[] args) {
        NumberOfShipsInARectangle s = new NumberOfShipsInARectangle();
        Sea sea = new Sea(new int[][]{{1, 1}, {2, 2}, {3, 3}, {5, 5}});
        System.out.println("Test 1: " + s.countShips(sea, new Point(4, 4), new Point(0, 0))); // 3
        System.out.println("Test 2: " + s.countShips(sea, new Point(5, 5), new Point(0, 0))); // 4
    }
}

/* COMPLEXITY: Time O(ships * log(maxDim)) calls (~<=400 here), Space O(log(maxDim)) recursion.
   TIPS/GOTCHAS: Prune empty quadrants with the hasShips check FIRST. Partition the four
   quadrants disjointly (use mid+1 boundaries) so no ship is double-counted. */
