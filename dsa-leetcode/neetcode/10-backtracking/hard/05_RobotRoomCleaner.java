/*
Problem 05: Robot Room Cleaner  [Backtracking | Hard]
LeetCode: 489 - https://leetcode.com/problems/robot-room-cleaner/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You control a robot cleaning a room modeled as an m x n grid of cells; some cells are
blocked (walls), others are empty. You do NOT know the grid, the robot's start position,
or its starting orientation. You may only use the robot's API:
  - boolean move():   if the cell in front is open, move forward and return true;
                      if the next cell is a wall, stay and return false.
  - void turnLeft():  rotate the robot 90 degrees counterclockwise in place.
  - void turnRight(): rotate the robot 90 degrees clockwise in place.
  - void clean():     clean the current cell.
The robot starts on an empty cell facing "up". Design an algorithm that cleans the ENTIRE
accessible room (every empty cell reachable from the start). The robot is guaranteed to be
on an empty cell, and all empty cells are connected (any empty cell is reachable).
Constraints: grid values 0 (wall) or 1 (empty); robot starts on a 1 cell.

Example:
  Input:  room = [[1,1,1,1,1,0,1,1],
                  [1,1,1,1,1,0,1,1],
                  [1,0,1,1,1,1,1,1],
                  [0,0,0,1,0,0,0,0],
                  [1,1,1,1,1,1,1,1]],
          row = 1, col = 3   (robot starting cell, facing up)
  Output: All accessible empty cells become cleaned (the harness verifies the room is
          fully cleaned). There is no value returned by cleanRoom.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The challenge is that we have no coordinates - only relative movement. A naive idea is to
wander randomly: pick directions and move until everything is clean, but with no memory we
revisit cells endlessly and may never terminate, and without a stable coordinate frame we
can't even tell which cells we've seen. So pure random/blind exploration is incorrect, not
just slow. We must impose our own virtual coordinate system to track visited cells.

--- OPTIMAL (how I'd explain it in an interview) ---
DFS backtracking on a virtual coordinate grid. Fix a global direction encoding
(0=up,1=right,2=down,3=left) and maintain the robot's facing index. Treat the start as
(0,0). From a cell: clean it, mark (r,c) visited, then for each of the 4 directions try to
move; if move() succeeds, recurse into the new virtual cell, and crucially "go back" by
turning 180 degrees, moving once, then turning 180 degrees again so the robot returns to
the parent cell with its original orientation. Rotate the facing index after each direction.
The visited HashSet of virtual (r,c) prevents revisits and guarantees full, terminating coverage.
*/

import java.util.HashSet;
import java.util.Set;

class RobotRoomCleaner {

    // ----- The Robot interface as defined by LeetCode (provided by the judge) -----
    interface Robot {
        boolean move();      // move forward one cell if open; false if blocked
        void turnLeft();     // rotate 90 deg counterclockwise
        void turnRight();    // rotate 90 deg clockwise
        void clean();        // clean current cell
    }

    // Direction vectors for facing 0=up,1=right,2=down,3=left (row, col deltas)
    private static final int[][] DIRS = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};

    private final Set<String> visited = new HashSet<>();

    public void cleanRoom(Robot robot) {
        backtrack(robot, 0, 0, 0); // start at virtual (0,0) facing up (dir = 0)
    }

    private void backtrack(Robot robot, int row, int col, int facing) {
        visited.add(row + "," + col); // mark current virtual cell
        robot.clean();                // clean it

        // Try all 4 directions, rotating the robot to face each in turn
        for (int i = 0; i < 4; i++) {
            int newFacing = (facing + i) % 4;          // absolute direction we now face
            int newRow = row + DIRS[newFacing][0];
            int newCol = col + DIRS[newFacing][1];

            if (!visited.contains(newRow + "," + newCol) && robot.move()) {
                backtrack(robot, newRow, newCol, newFacing); // explore the new cell
                goBack(robot);                               // return to this cell, same facing
            }
            robot.turnRight(); // rotate 90 deg clockwise to line up the next direction
        }
    }

    // Return to the previous cell while preserving orientation:
    // turn around, move one, turn around again.
    private void goBack(Robot robot) {
        robot.turnRight();
        robot.turnRight();
        robot.move();
        robot.turnRight();
        robot.turnRight();
    }

    // ----- A simple in-file Robot simulation so this file compiles and runs standalone -----
    static class SimRobot implements Robot {
        private final int[][] room;
        private int r, c, dir; // current row, col, facing (0=up,1=right,2=down,3=left)
        private int cleaned = 0;
        private final Set<String> cleanedCells = new HashSet<>();

        SimRobot(int[][] room, int startR, int startC) {
            this.room = room;
            this.r = startR;
            this.c = startC;
            this.dir = 0; // facing up, per problem
        }

        public boolean move() {
            int nr = r + DIRS[dir][0];
            int nc = c + DIRS[dir][1];
            if (nr < 0 || nr >= room.length || nc < 0 || nc >= room[0].length || room[nr][nc] == 0) {
                return false; // wall or out of bounds
            }
            r = nr;
            c = nc;
            return true;
        }

        public void turnLeft()  { dir = (dir + 3) % 4; }
        public void turnRight() { dir = (dir + 1) % 4; }

        public void clean() {
            if (cleanedCells.add(r + "," + c)) cleaned++;
        }

        int cleanedCount() { return cleaned; }
    }

    public static void main(String[] args) {
        int[][] room = {
                {1, 1, 1, 1, 1, 0, 1, 1},
                {1, 1, 1, 1, 1, 0, 1, 1},
                {1, 0, 1, 1, 1, 1, 1, 1},
                {0, 0, 0, 1, 0, 0, 0, 0},
                {1, 1, 1, 1, 1, 1, 1, 1}
        };
        int startR = 1, startC = 3;

        // Count accessible empty cells (flood fill from start) for verification
        int accessible = countAccessible(room, startR, startC);

        SimRobot robot = new SimRobot(room, startR, startC);
        new RobotRoomCleaner().cleanRoom(robot);

        System.out.println("Accessible empty cells : " + accessible);
        System.out.println("Cells cleaned by robot : " + robot.cleanedCount());
        System.out.println("Fully cleaned          : " + (accessible == robot.cleanedCount()));
    }

    // Helper used only by main to know the expected count of reachable empty cells.
    private static int countAccessible(int[][] room, int sr, int sc) {
        boolean[][] seen = new boolean[room.length][room[0].length];
        return floodFill(room, sr, sc, seen);
    }

    private static int floodFill(int[][] room, int r, int c, boolean[][] seen) {
        if (r < 0 || r >= room.length || c < 0 || c >= room[0].length
                || room[r][c] == 0 || seen[r][c]) return 0;
        seen[r][c] = true;
        return 1 + floodFill(room, r - 1, c, seen) + floodFill(room, r + 1, c, seen)
                 + floodFill(room, r, c - 1, seen) + floodFill(room, r, c + 1, seen);
    }
}

/* COMPLEXITY: Time O(N) where N = number of empty cells (each visited once, constant moves/turns per cell), Space O(N) for the visited set + recursion.
   TIPS/GOTCHAS: Build your own virtual coordinates since the robot exposes only relative moves; the "go back" maneuver (turn 180, move, turn 180) must restore BOTH position and orientation, and rotate the facing index consistently with your direction array. */
