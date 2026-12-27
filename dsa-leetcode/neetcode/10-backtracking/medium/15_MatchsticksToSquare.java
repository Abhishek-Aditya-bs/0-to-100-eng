/*
Problem 15: Matchsticks to Square  [Backtracking | Medium]
LeetCode: 473 - https://leetcode.com/problems/matchsticks-to-square/

--- PROBLEM STATEMENT ---
You are given an integer array matchsticks where matchsticks[i] is the length of
the i-th matchstick. You want to use ALL the matchsticks to make one square. You
should not break any stick, but you can link them, and each stick must be used
exactly once. Return true if you can make this square, otherwise return false.

Constraints:
- 1 <= matchsticks.length <= 15
- 1 <= matchsticks[i] <= 10^8

Example:
  Input:  matchsticks = [1,1,2,2,2]
  Output: true
  Explanation: Form a square with side length 2 (one side is 1+1, others are 2).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try assigning each matchstick to one of the four sides in
every possible way (4^n assignments) and then check whether all four side sums
equal totalLength/4. With n up to 15 this is 4^15 (~10^9) combinations checked
without pruning, which is far too slow and does a lot of redundant work building
hopeless configurations to completion.

--- OPTIMAL (how I'd explain it in an interview) ---
First reject early: if the total length is not divisible by 4, or any stick is
longer than the target side, it is impossible. Then backtrack stick by stick,
keeping four running side sums; place each stick on a side only if it does not
overflow that side. Two key optimizations make it fast: sort sticks descending
so large sticks fail fast and prune the search tree early, and skip placing a
stick on a side whose current sum equals another already-tried side's sum (those
branches are symmetric and redundant). Succeed when all sticks are placed.
*/

import java.util.Arrays;

class MatchsticksToSquare {

    public boolean makesquare(int[] matchsticks) {
        long total = 0;
        for (int m : matchsticks) total += m;
        // Must be divisible by 4 to split into four equal sides
        if (total % 4 != 0) return false;
        int side = (int) (total / 4);

        // Sort descending: place big sticks first so dead-ends are found early
        Integer[] sticks = new Integer[matchsticks.length];
        for (int i = 0; i < matchsticks.length; i++) sticks[i] = matchsticks[i];
        Arrays.sort(sticks, (a, b) -> b - a);

        if (sticks[0] > side) return false; // a single stick longer than a side -> impossible

        return backtrack(sticks, 0, new int[4], side);
    }

    private boolean backtrack(Integer[] sticks, int idx, int[] sides, int target) {
        // Base case: all sticks placed -> all four sides must equal target (guaranteed by total)
        if (idx == sticks.length) return true;

        int stick = sticks[idx];
        for (int s = 0; s < 4; s++) {
            // Prune 1: don't overflow this side
            if (sides[s] + stick > target) continue;
            // Prune 2: skip symmetric sides with identical current sum (avoid duplicate work)
            boolean duplicate = false;
            for (int prev = 0; prev < s; prev++) {
                if (sides[prev] == sides[s]) { duplicate = true; break; }
            }
            if (duplicate) continue;

            sides[s] += stick;                                  // choose: place stick on side s
            if (backtrack(sticks, idx + 1, sides, target)) return true; // explore
            sides[s] -= stick;                                  // un-choose (backtrack)
        }
        return false;
    }

    public static void main(String[] args) {
        MatchsticksToSquare sol = new MatchsticksToSquare();
        System.out.println("[1,1,2,2,2] -> " + sol.makesquare(new int[]{1, 1, 2, 2, 2})); // true
        System.out.println("[3,3,3,3,4] -> " + sol.makesquare(new int[]{3, 3, 3, 3, 4})); // false
    }
}

/* COMPLEXITY: Time O(4^n) worst case but heavily pruned in practice, Space O(n) recursion depth.
   TIPS/GOTCHAS: Sort descending + skip equal-sum sides are the crucial prunes; use long for the total to avoid overflow. */
