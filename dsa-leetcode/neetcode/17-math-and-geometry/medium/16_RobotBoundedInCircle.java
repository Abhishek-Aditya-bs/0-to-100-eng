/*
Problem 16: Robot Bounded In Circle  [Math & Geometry | Medium]
LeetCode: 1041 - https://leetcode.com/problems/robot-bounded-in-circle/

--- PROBLEM STATEMENT ---
On an infinite plane, a robot starts at (0,0) facing north. Given a string of
instructions it repeats FOREVER, where:
  'G' = move forward one unit,  'L' = turn left 90 degrees,  'R' = turn right 90.
Return true if and only if there exists a circle such that the robot always stays
within it (i.e. its movement is bounded).
Constraints: 1 <= instructions.length <= 100; chars in {'G','L','R'}.
Example: Input instructions = "GGLLGG"  ->  Output true
         Input instructions = "GG"      ->  Output false (drifts north forever)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You might try simulating many repetitions of the instruction string and watch whether
the robot's position ever exceeds some growing bound. But the robot moves on an
infinite plane and "forever" has no natural stopping point, so picking a cutoff is
guesswork and you cannot definitively prove boundedness by finite simulation. It is
unreliable and not the intended reasoning.

--- OPTIMAL (how I'd explain it in an interview) ---
Simulate the instruction string EXACTLY ONCE, tracking the final (x,y) and final
facing direction. Key insight: the motion is bounded iff after one pass the robot is
back at the origin, OR it is no longer facing north. If it returns to the origin it
obviously cycles. If its facing changed, then after at most 4 passes the cumulative
rotation brings it back to north having traced a closed (rotationally symmetric) loop,
so it stays bounded. Only when it ends at a non-origin point STILL facing north does
it drift away unboundedly. This is O(n) time, O(1) space.
*/

class RobotBoundedInCircle {
    public boolean isRobotBounded(String instructions) {
        // Direction vectors for north, east, south, west (clockwise order).
        int[] dx = {0, 1, 0, -1};
        int[] dy = {1, 0, -1, 0};
        int x = 0, y = 0, dir = 0;   // start at origin facing north (index 0)

        for (char c : instructions.toCharArray()) {
            if (c == 'G') {
                x += dx[dir];        // step forward in current direction
                y += dy[dir];
            } else if (c == 'R') {
                dir = (dir + 1) % 4; // turn right = next clockwise direction
            } else { // 'L'
                dir = (dir + 3) % 4; // turn left = previous direction (+3 mod 4)
            }
        }
        // Bounded if back at origin, or not facing north anymore.
        return (x == 0 && y == 0) || dir != 0;
    }

    public static void main(String[] args) {
        RobotBoundedInCircle s = new RobotBoundedInCircle();
        System.out.println(s.isRobotBounded("GGLLGG")); // expect true
        System.out.println(s.isRobotBounded("GG"));     // expect false
        System.out.println(s.isRobotBounded("GL"));     // expect true
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: One pass suffices; bounded iff returns to origin OR final direction != north. */
