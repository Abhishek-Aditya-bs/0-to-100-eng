/*
Problem 17: Walking Robot Simulation  [Math & Geometry | Medium]
LeetCode: 874 - https://leetcode.com/problems/walking-robot-simulation/

--- PROBLEM STATEMENT ---
A robot on an infinite XY-plane starts at (0,0) facing north. It receives commands:
  -2 = turn left 90 degrees,  -1 = turn right 90 degrees,
   1..9 = move forward that many units (one cell at a time).
There are obstacles at given integer points. If the robot's next forward cell is an
obstacle, it stays put and skips the rest of that move, then continues with the next
command. Return the MAXIMUM Euclidean-distance-squared (max of x^2 + y^2) the robot
ever reaches from the origin.
Constraints: 1 <= commands.length <= 10^4; 0 <= obstacles.length <= 10^4;
coords in [-3*10^4, 3*10^4].
Example: commands = [4,-1,3], obstacles = []  ->  Output 25
  Move 4 north to (0,4); turn right (face east); move 3 to (3,4); max = 3^2+4^2 = 25.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate step by step, but for each unit step check whether the next cell is an
obstacle by scanning the entire obstacles list linearly. With up to 10^4 commands
each moving up to 9 cells and 10^4 obstacles, that scan makes it O(steps * obstacles)
which can blow up to hundreds of millions of comparisons. Functionally correct but
too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Same step-by-step simulation, but put all obstacles into a HashSet keyed by an encoded
(x,y) string/long so obstacle lookups are O(1). Maintain a facing direction with the
standard 4-direction vector arrays; -2/-1 rotate the direction index, and a positive k
advances one cell at a time, stopping early if the next cell is in the obstacle set.
After each successful unit step, update the running maximum of x^2+y^2. This is
O(total steps + obstacles) time.
*/

import java.util.HashSet;
import java.util.Set;

class WalkingRobotSimulation {
    public int robotSim(int[] commands, int[][] obstacles) {
        // North, East, South, West (clockwise).
        int[] dx = {0, 1, 0, -1};
        int[] dy = {1, 0, -1, 0};

        // Encode obstacle coords into a Set for O(1) lookup.
        Set<Long> blocked = new HashSet<>();
        for (int[] o : obstacles) {
            blocked.add(encode(o[0], o[1]));
        }

        int x = 0, y = 0, dir = 0;  // origin, facing north
        int best = 0;

        for (int cmd : commands) {
            if (cmd == -2) {
                dir = (dir + 3) % 4;      // turn left
            } else if (cmd == -1) {
                dir = (dir + 1) % 4;      // turn right
            } else {
                // Move forward cmd cells, one at a time, stopping at obstacles.
                for (int step = 0; step < cmd; step++) {
                    int nx = x + dx[dir];
                    int ny = y + dy[dir];
                    if (blocked.contains(encode(nx, ny))) {
                        break;            // blocked: abandon the rest of this move
                    }
                    x = nx;
                    y = ny;
                    best = Math.max(best, x * x + y * y);  // track farthest reach
                }
            }
        }
        return best;
    }

    // Pack two coords into one long (offset keeps values non-negative-friendly).
    private long encode(int x, int y) {
        return (long) (x + 60000) * 120001L + (y + 60000);
    }

    public static void main(String[] args) {
        WalkingRobotSimulation s = new WalkingRobotSimulation();
        System.out.println(s.robotSim(new int[]{4, -1, 3}, new int[][]{}));            // 25
        System.out.println(s.robotSim(new int[]{4, -1, 4, -2, 4},
                                      new int[][]{{2, 4}}));                            // 65
    }
}

/* COMPLEXITY: Time O(sum of move magnitudes + #obstacles), Space O(#obstacles).
   TIPS/GOTCHAS: Track max DISTANCE-SQUARED (not distance); store obstacles in a Set and
   break the inner loop the instant a blocked cell is hit. */
