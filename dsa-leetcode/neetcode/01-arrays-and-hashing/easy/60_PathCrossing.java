/*
Problem 60: Path Crossing  [Arrays & Hashing | Easy]
LeetCode: 1496 - https://leetcode.com/problems/path-crossing/

--- PROBLEM STATEMENT ---
Given a string `path` where each character is one of 'N', 'S', 'E', 'W' (move North, South,
East, West by one unit), starting at the origin (0,0) on a 2D plane, return true if the path
CROSSES itself at any point — i.e. it visits a coordinate (including the origin) more than
once. Otherwise return false.

Constraints:
- 1 <= path.length <= 10^4
- path consists only of 'N', 'S', 'E', 'W'.

Example:
  Input:  path = "NES"
  Output: false   (visits (0,0),(0,1),(1,1),(1,0) — all distinct)
  Input:  path = "NESWW"
  Output: true    (returns to (0,0) at the end -> revisits the origin)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could store the list of every visited coordinate in an array, and for each new position
scan the whole list to see if it already appears. That detects a revisit but the membership
check is linear each step, giving O(n^2) total time. Conceptually clear but slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Track the current (x,y) and store every visited coordinate in a hash set, starting with the
origin. For each move I update x or y by one, encode the coordinate as a single key (e.g.
"x,y"), and check the set: if it's already present the path crossed itself, so return true;
otherwise add it. O(n) time with O(n) space for the visited set.
*/

import java.util.*;

class PathCrossing {

    static boolean isPathCrossing(String path) {
        Set<String> seen = new HashSet<>(); // all coordinates visited so far
        int x = 0, y = 0;
        seen.add(x + "," + y);              // record the starting origin
        for (char c : path.toCharArray()) {
            // Apply the single-unit move.
            switch (c) {
                case 'N': y++; break;
                case 'S': y--; break;
                case 'E': x++; break;
                case 'W': x--; break;
            }
            String key = x + "," + y;       // unique key for this coordinate
            if (!seen.add(key)) return true; // add returns false if already present -> crossing
        }
        return false;
    }

    public static void main(String[] args) {
        System.out.println(isPathCrossing("NES"));   // false
        System.out.println(isPathCrossing("NESWW")); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: Seed the set with the origin (0,0) so a
   return to start counts as crossing; Set.add() returning false is a clean revisit check. */
