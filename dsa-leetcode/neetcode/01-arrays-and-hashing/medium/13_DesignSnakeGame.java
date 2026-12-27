/*
Problem 13: Design Snake Game  [Arrays & Hashing | Medium]
LeetCode: 353 - https://leetcode.com/problems/design-snake-game/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a Snake game played on a screen of size height x width. The snake starts at the top-left
corner (0,0) with length 1. Food appears one at a time at positions given by the food array
(in order). When the snake eats food its length grows by 1.
Implement SnakeGame:
  - SnakeGame(int width, int height, int[][] food): initialize with screen size and food queue.
  - int move(String direction): direction is "U","D","L","R". Returns the game score after the move,
    or -1 if the game is over (snake hits a wall or its own body).
Eating food: when the head reaches the current food cell, score increases by 1 and the tail does NOT
shrink that move. Food[i] = [row, col].

Constraints:
  1 <= width, height <= 10^4,  1 <= food.length <= 50,  food[i] within bounds, no two same cells.
  At most 10^4 calls to move.

Example:
  SnakeGame g = new SnakeGame(3, 2, new int[][]{{1,2},{0,1}});
  g.move("R") -> 0
  g.move("D") -> 0
  g.move("R") -> 1   // eats food at (1,2)
  g.move("U") -> 1
  g.move("L") -> 2   // eats food at (0,1)
  g.move("U") -> -1  // hits the top wall

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach keeps the snake body as a list and, on each move, computes the new head and then
checks self-collision by linearly scanning every body cell. With a body up to O(food.length) long and
up to 10^4 moves, that linear scan per move is wasteful, and accidentally including the tail (which is
about to move) in the collision check causes subtle bugs.

--- OPTIMAL (how I'd explain it in an interview) ---
Model the body as a Deque of cells (head at front, tail at back) for O(1) head insert and tail removal,
and keep a HashSet of occupied cells for O(1) self-collision lookup. Each move: compute the new head,
fail if it goes out of bounds. If the new head matches the next food, grow (don't pop tail) and advance
the food index; otherwise pop the tail from both deque and set first (so a move INTO the current tail
cell is legal). Then check the set for a body collision, and if clear, push the new head into both
structures. Encode each cell as a single int (row*width+col) for fast hashing.
*/

import java.util.*;

class DesignSnakeGame {

    static class SnakeGame {
        private final int width, height;
        private final int[][] food;
        private int foodIndex = 0;
        private int score = 0;
        private final Deque<Integer> body = new ArrayDeque<>(); // encoded cells, head=first
        private final Set<Integer> occupied = new HashSet<>();  // body cells for O(1) collision check

        SnakeGame(int width, int height, int[][] food) {
            this.width = width;
            this.height = height;
            this.food = food;
            body.offerFirst(0);  // start at (0,0) encoded as 0
            occupied.add(0);
        }

        int move(String direction) {
            // current head decoded from the front of the deque
            int head = body.peekFirst();
            int r = head / width, c = head % width;
            switch (direction) {            // compute new head position
                case "U": r--; break;
                case "D": r++; break;
                case "L": c--; break;
                case "R": c++; break;
            }
            // Wall collision -> game over.
            if (r < 0 || r >= height || c < 0 || c >= width) return -1;

            int newHead = r * width + c;
            boolean ate = foodIndex < food.length
                    && food[foodIndex][0] == r && food[foodIndex][1] == c;

            if (ate) {
                score++;          // grow: keep the tail in place
                foodIndex++;
            } else {
                int tail = body.pollLast();  // tail moves: remove it BEFORE collision check
                occupied.remove(tail);       // so moving into the old tail cell is allowed
            }

            // Self collision against remaining body.
            if (occupied.contains(newHead)) return -1;

            body.offerFirst(newHead); // advance head
            occupied.add(newHead);
            return score;
        }
    }

    public static void main(String[] args) {
        SnakeGame g = new SnakeGame(3, 2, new int[][]{{1, 2}, {0, 1}});
        System.out.println(g.move("R")); // 0
        System.out.println(g.move("D")); // 0
        System.out.println(g.move("R")); // 1
        System.out.println(g.move("U")); // 1
        System.out.println(g.move("L")); // 2
        System.out.println(g.move("U")); // -1
    }
}

/* COMPLEXITY: move O(1) time; space O(L) for body of length L. TIPS/GOTCHAS: remove the tail from the
   collision set BEFORE checking the new head, otherwise a valid move into the vacating tail cell is
   wrongly flagged as a crash. */
