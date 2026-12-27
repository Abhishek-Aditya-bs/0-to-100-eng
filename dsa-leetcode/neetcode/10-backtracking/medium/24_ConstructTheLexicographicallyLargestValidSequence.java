/*
Problem 24: Construct the Lexicographically Largest Valid Sequence  [Backtracking | Medium]
LeetCode: 1718 - https://leetcode.com/problems/construct-the-lexicographically-largest-valid-sequence/

--- PROBLEM STATEMENT ---
Given an integer n, find a sequence that satisfies all of the following:
  - The integer 1 occurs once in the sequence.
  - Each integer between 2 and n occurs twice in the sequence.
  - For every integer i in [2, n], the distance between the two occurrences of i
    is exactly i (i.e. |firstIndex - secondIndex| == i).
The sequence has length 2*n - 1. Return the lexicographically largest such
sequence (it is guaranteed a solution exists).

Constraints:
  - 1 <= n <= 20

Example:
  Input:  n = 3
  Output: [3,1,2,3,2]
  Explanation: [2,3,2,1,3] is also valid but [3,1,2,3,2] is lexicographically
               larger.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to generate every arrangement that uses 1 once and each of
2..n twice, then verify the distance constraint for each value and pick the
lexicographically largest valid one. The number of arrangements is enormous
(multinomial over 2n-1 positions), so this factorial-scale search is hopeless
even for moderate n. Time is super-exponential, space O(n).

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack position by position, always TRYING THE LARGEST unused value first so
the first complete sequence we build is automatically the lexicographically
largest (greedy + DFS). At each empty slot, try placing value v (from n down to
1): for v >= 2 we must also place its partner at index+v, both slots must be
empty and in bounds; for v == 1 only one slot is needed. Mark used[v], fill the
slots, recurse to the next empty index; if it fails, undo. Returning at the first
full fill gives the answer. Strong pruning from the "fill leftmost empty slot"
ordering keeps it fast for n <= 20.
*/

import java.util.Arrays;

class ConstructTheLexicographicallyLargestValidSequence {

    public int[] constructDistancedSequence(int n) {
        int len = 2 * n - 1;
        int[] result = new int[len];      // 0 means empty slot
        boolean[] used = new boolean[n + 1];
        backtrack(result, used, n, 0);
        return result;
    }

    private boolean backtrack(int[] result, boolean[] used, int n, int idx) {
        // Reached the end -> every slot is filled successfully.
        if (idx == result.length) return true;
        // Skip already-filled slots.
        if (result[idx] != 0) return backtrack(result, used, n, idx + 1);

        // Try the largest value first to get the lexicographically largest sequence.
        for (int v = n; v >= 1; v--) {
            if (used[v]) continue;

            if (v == 1) {
                // 1 occupies a single slot.
                result[idx] = 1;
                used[1] = true;
                if (backtrack(result, used, n, idx + 1)) return true;
                used[1] = false;
                result[idx] = 0;
            } else {
                // v needs a partner at idx + v; both must be in range and empty.
                int j = idx + v;
                if (j < result.length && result[j] == 0) {
                    result[idx] = v;
                    result[j] = v;
                    used[v] = true;
                    if (backtrack(result, used, n, idx + 1)) return true;
                    // Undo both placements.
                    used[v] = false;
                    result[idx] = 0;
                    result[j] = 0;
                }
            }
        }
        return false;
    }

    public static void main(String[] args) {
        ConstructTheLexicographicallyLargestValidSequence sol =
                new ConstructTheLexicographicallyLargestValidSequence();
        System.out.println(Arrays.toString(sol.constructDistancedSequence(3))); // [3, 1, 2, 3, 2]
        System.out.println(Arrays.toString(sol.constructDistancedSequence(5))); // [5,3,1,4,3,5,2,4,2]
    }
}

/* COMPLEXITY: Time exponential worst case (backtracking over arrangements), but
   "largest-first + leftmost-empty" pruning makes n<=20 fast. Space O(n).
   TIPS/GOTCHAS: Always fill the leftmost empty index; trying values high->low is
   what guarantees the first solution found is lexicographically largest. */
