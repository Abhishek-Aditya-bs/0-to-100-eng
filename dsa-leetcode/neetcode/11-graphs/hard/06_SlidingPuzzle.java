/*
Problem 06: Sliding Puzzle  [Graphs | Hard]
LeetCode: 773 - https://leetcode.com/problems/sliding-puzzle/

--- PROBLEM STATEMENT ---
On a 2x3 board there are 5 tiles labeled 1..5 and one empty square labeled 0. A
move swaps the 0 with one of its 4-directionally adjacent tiles. Given the initial
board, return the least number of moves to reach the solved state
[[1,2,3],[4,5,0]]. If it is unsolvable, return -1.

Constraints: board is 2x3 and contains exactly the values 0..5 once each.

Example:
  Input:  board = [[1,2,3],[4,0,5]]
  Output: 1
  Swap the 0 and the 5 to reach [[1,2,3],[4,5,0]].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try DFS exploring move sequences, but without tracking visited states it
loops forever, and even with a visited set DFS does not find the SHORTEST move
count without exploring the whole reachable space and minimizing. The reachable
state space is only 6! = 720 permutations though, so the real issue is choosing a
search that guarantees minimal moves rather than raw cost. Space is O(720).

--- OPTIMAL (how I'd explain it in an interview) ---
Model each board as a graph node and each legal swap as an edge, then BFS from the
start state; the first time we dequeue the solved string we have the minimum number
of moves. Flatten the 2x3 board into a 6-char string and precompute, for each index
of the 0, which indices it can swap with (adjacency on the flattened grid). Use a
visited set to avoid revisiting states. With at most 720 states this is very fast;
if BFS exhausts without reaching the goal, return -1.
*/

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

class SlidingPuzzle {
    public int slidingPuzzle(int[][] board) {
        String target = "123450";
        // Build the start string by reading the 2x3 board row by row.
        StringBuilder sb = new StringBuilder();
        for (int[] row : board) for (int v : row) sb.append(v);
        String start = sb.toString();

        if (start.equals(target)) return 0;

        // Neighbors of each flattened index (positions of 0) on a 2x3 grid:
        //  0 1 2
        //  3 4 5
        int[][] adj = {
            {1, 3}, {0, 2, 4}, {1, 5},
            {0, 4}, {1, 3, 5}, {2, 4}
        };

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.offer(start);
        visited.add(start);
        int moves = 0;

        while (!queue.isEmpty()) {
            int sz = queue.size();
            for (int i = 0; i < sz; i++) {
                String cur = queue.poll();
                if (cur.equals(target)) return moves;
                int zero = cur.indexOf('0'); // where the blank is
                for (int swap : adj[zero]) {
                    char[] arr = cur.toCharArray();
                    // Slide the adjacent tile into the blank.
                    char t = arr[zero]; arr[zero] = arr[swap]; arr[swap] = t;
                    String next = new String(arr);
                    if (!visited.contains(next)) {
                        visited.add(next);
                        queue.offer(next);
                    }
                }
            }
            moves++; // completed one BFS layer
        }
        return -1; // unsolvable
    }

    public static void main(String[] args) {
        SlidingPuzzle sol = new SlidingPuzzle();
        System.out.println(sol.slidingPuzzle(new int[][]{{1, 2, 3}, {4, 0, 5}})); // 1
        System.out.println(sol.slidingPuzzle(new int[][]{{1, 2, 3}, {5, 4, 0}})); // -1
        System.out.println(sol.slidingPuzzle(new int[][]{{4, 1, 2}, {5, 0, 3}})); // 5
    }
}

/* COMPLEXITY: Time O(6! * 6) ~ O(1) bounded states, Space O(6!).
   TIPS/GOTCHAS: Encode the board as a string for cheap hashing; precompute the
   swap adjacency for the flattened 2x3 grid; BFS (not DFS) guarantees the minimum
   move count. */
