/*
Problem 15: Detect Squares  [Math & Geometry | Medium]
LeetCode: 2013 - https://leetcode.com/problems/detect-squares/

--- PROBLEM STATEMENT ---
Design a data structure that processes a stream of points and can query the number
of ways to choose three points (from those added) that together with a given query
point form an AXIS-ALIGNED square with positive area.
Implement DetectSquares:
  - DetectSquares() initializes the object.
  - void add(int[] point) adds point [x, y]; the same point may be added repeatedly.
  - int count(int[] point) returns how many ways to pick 3 added points forming an
    axis-aligned square with the query point.
Constraints: 0 <= x, y <= 1000; up to 3000 add+count calls.
Example:
  add([3,10]); add([11,2]); add([3,2]);
  count([11,10]) -> 1   (uses [3,10],[11,2],[3,2])
  count([14,8])  -> 0

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For a count query, iterate over all stored points and, for every triple of points,
check if those three plus the query form an axis-aligned square. With up to thousands
of points this triple loop is O(p^3) per query and far too slow. Even checking all
pairs as potential opposite corners against a list is wasteful if we re-scan
everything each time.

--- OPTIMAL (how I'd explain it in an interview) ---
Fix the query point (qx, qy) and treat any stored point with the SAME y as a
horizontal neighbor; that neighbor's x gives the side length d = |px - qx| and d
must be nonzero. The square is then determined: the other two corners are at
(qx, qy+d) and (px, qy+d) (and similarly qy-d). The number of squares for that side
is the product of multiplicities of those two missing corners. I keep a frequency
map keyed by an encoded (x,y) so add is O(1) and count loops only over points sharing
the query's y-row, multiplying the relevant corner counts. With coordinates bounded,
this is efficient.
*/

import java.util.HashMap;
import java.util.Map;

class DetectSquares {
    private final Map<Integer, Integer> count;  // encoded point -> frequency

    public DetectSquares() {
        count = new HashMap<>();
    }

    // Encode (x,y) into one int key (y in [0,1000] fits in lower bits).
    private int key(int x, int y) {
        return x * 1001 + y;
    }

    public void add(int[] point) {
        int k = key(point[0], point[1]);
        count.merge(k, 1, Integer::sum);  // increment frequency (duplicates allowed)
    }

    public int count(int[] point) {
        int qx = point[0], qy = point[1];
        int total = 0;
        // Scan every distinct stored point; use those sharing the query's row as a side.
        for (Map.Entry<Integer, Integer> e : count.entrySet()) {
            int px = e.getKey() / 1001;
            int py = e.getKey() % 1001;
            if (py != qy) continue;       // need a horizontal partner on the same y
            int d = px - qx;
            if (d == 0) continue;         // zero side length -> not a square
            int freqSide = e.getValue();  // multiplicity of the partner on the row
            // Two candidate squares: one above (qy+d), one below (qy-d).
            // Their top/bottom corners are (qx, qy+d)&(px, qy+d) and (qx, qy-d)&(px, qy-d).
            total += freqSide
                   * count.getOrDefault(key(qx, qy + d), 0)
                   * count.getOrDefault(key(px, qy + d), 0);
            total += freqSide
                   * count.getOrDefault(key(qx, qy - d), 0)
                   * count.getOrDefault(key(px, qy - d), 0);
        }
        return total;
    }

    public static void main(String[] args) {
        DetectSquares ds = new DetectSquares();
        ds.add(new int[]{3, 10});
        ds.add(new int[]{11, 2});
        ds.add(new int[]{3, 2});
        System.out.println(ds.count(new int[]{11, 10}));  // expect 1
        System.out.println(ds.count(new int[]{14, 8}));   // expect 0
    }
}

/* COMPLEXITY: add O(1); count O(p) where p = number of distinct stored points. Space O(p).
   TIPS/GOTCHAS: side length d = px-qx must be nonzero; multiply frequencies of BOTH missing
   corners; check the squares both above and below the query row. */
