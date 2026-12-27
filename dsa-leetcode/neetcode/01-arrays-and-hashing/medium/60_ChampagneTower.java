/*
Problem 60: Champagne Tower  [Arrays & Hashing | Medium]
LeetCode: 799 - https://leetcode.com/problems/champagne-tower/

--- PROBLEM STATEMENT ---
We stack glasses in a pyramid: row 0 has 1 glass, row 1 has 2, ..., row i has
i+1 glasses. Each glass holds 1 cup of champagne. We pour poured cups into the
top glass. When a glass is full, the excess (amount over 1) splits equally and
overflows into the two glasses directly below it (left and right). Excess from
the bottom row spills onto the floor. Given poured, query_row and query_glass
(both 0-indexed), return how full the glass at [query_row][query_glass] is
(a value between 0 and 1).

Constraints:
  0 <= poured <= 10^9
  0 <= query_glass <= query_row < 100

Example:
  Input:  poured = 2, query_row = 1, query_glass = 1
  Output: 0.50000
  (Top glass keeps 1, overflows 1 cup split as 0.5 to each glass in row 1.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You might try to simulate poured as many discrete units and trickle each unit
down the pyramid, or recursively compute the inflow to a target glass by summing
contributions from its two parents, which itself recurses to their parents.
The recursion overlaps heavily (a glass is reached via many paths) so without
memoization it is exponential, and unit-by-unit simulation is infeasible for
poured up to 1e9. We want a clean polynomial simulation.

--- OPTIMAL (how I'd explain it in an interview) ---
Simulate the FLOW (not full glasses). Keep an array where flow[j] is the total
champagne that arrived at glass j of the current row (can exceed 1). For each
row, the next row's inflow is computed: any glass holding more than 1 has its
excess (amount - 1) split in half to the two glasses below. Propagate row by row
until query_row. The amount actually held in a glass is min(1, flow), so the
answer is min(1.0, flow[query_glass]) at the target row. We only need rows up to
query_row (< 100), so it is O(query_row^2) time.
*/

class ChampagneTower {

    public double champagneTower(int poured, int queryRow, int queryGlass) {
        // row[j] = champagne that flowed INTO glass j of the current row (may be > 1).
        double[] row = new double[queryRow + 2]; // +2 to safely index j+1 in last step
        row[0] = poured;                          // all poured into the top glass

        // Propagate overflow down to the queryRow.
        for (int r = 0; r < queryRow; r++) {
            double[] next = new double[queryRow + 2];
            for (int j = 0; j <= r; j++) {
                // Excess above capacity 1 overflows; nothing overflows if <= 1.
                double excess = (row[j] - 1.0) / 2.0;
                if (excess > 0) {
                    next[j] += excess;     // spill to the glass below-left
                    next[j + 1] += excess; // spill to the glass below-right
                }
            }
            row = next;
        }

        // A glass can hold at most 1 full cup.
        return Math.min(1.0, row[queryGlass]);
    }

    public static void main(String[] args) {
        ChampagneTower sol = new ChampagneTower();
        System.out.println(sol.champagneTower(1, 1, 1)); // 0.0
        System.out.println(sol.champagneTower(2, 1, 1)); // 0.5
        System.out.println(sol.champagneTower(100000009, 33, 17)); // 1.0
    }
}

/* COMPLEXITY: Time O(queryRow^2), Space O(queryRow).
   TIPS/GOTCHAS: Track FLOW (which can exceed 1), split (flow-1)/2 to each child, and clamp the final answer with min(1.0, flow). Only simulate guard against negative excess. */
