/*
Problem 36: Remove Colored Pieces if Both Neighbors are the Same Color  [Greedy | Medium]
LeetCode: 2038 - https://leetcode.com/problems/remove-colored-pieces-if-both-neighbors-are-the-same-color/

--- PROBLEM STATEMENT ---
There are n pieces arranged in a line, each colored 'A' or 'B', given as a string colors.
Alice and Bob take turns; Alice goes first.
- Alice may remove a piece 'A' only if both its neighbors are also 'A' (so the piece is not at
  either end and both adjacent pieces are 'A').
- Bob may remove a piece 'B' only if both its neighbors are also 'B'.
Players cannot remove a piece of the other color, and cannot make a move when no valid piece of
their color exists. A player who cannot move loses. Assuming both play optimally, return true if
Alice wins, otherwise false.

Constraints:
- 1 <= colors.length <= 10^5
- colors consists only of 'A' and 'B'.

Example:
Input: colors = "AAABABB"
Output: true
Explanation: Alice's moves outnumber Bob's available moves, so Alice wins.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Model it as a game tree: at each state enumerate all legal removals for the current player,
recurse on resulting strings, and use minimax to decide the winner. The state space is huge
(strings up to length 10^5), so this is utterly infeasible. The moves are independent enough to
count directly.

--- OPTIMAL (how I'd explain it in an interview) ---
Key observation: each player's moves are completely independent of the other's. Alice's total
number of available moves equals the count of 'A' pieces that have an 'A' on both sides; over a
maximal run of k consecutive 'A's, that contributes (k - 2) moves. Likewise for Bob with 'B'.
Removing a middle piece never affects the OTHER color's count, so both move-budgets are fixed up
front. Alice wins iff her total move count is strictly greater than Bob's. O(n) one pass.
*/

class RemoveColoredPiecesIfBothNeighborsAreTheSameColor {

    public boolean winnerOfGame(String colors) {
        int aliceMoves = 0; // count of removable 'A's
        int bobMoves = 0;   // count of removable 'B's

        // Any interior position i (1 <= i <= n-2) with all of i-1, i, i+1 equal is a removable move.
        for (int i = 1; i + 1 < colors.length(); i++) {
            if (colors.charAt(i - 1) == colors.charAt(i)
                    && colors.charAt(i) == colors.charAt(i + 1)) {
                if (colors.charAt(i) == 'A') aliceMoves++;
                else bobMoves++;
            }
        }
        // Alice moves first; she wins only with a strict surplus of moves.
        return aliceMoves > bobMoves;
    }

    public static void main(String[] args) {
        RemoveColoredPiecesIfBothNeighborsAreTheSameColor sol =
                new RemoveColoredPiecesIfBothNeighborsAreTheSameColor();
        System.out.println(sol.winnerOfGame("AAABABB")); // true
        System.out.println(sol.winnerOfGame("AA"));        // false
        System.out.println(sol.winnerOfGame("ABBBBBBBAAA")); // false
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Moves of the two players are independent; just count interior same-color triples.
   Alice needs STRICTLY more moves (ties favor Bob since Alice runs out first). */
