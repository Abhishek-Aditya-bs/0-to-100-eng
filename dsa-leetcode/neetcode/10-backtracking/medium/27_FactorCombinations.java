/*
Problem 27: Factor Combinations  [Backtracking | Medium]
LeetCode: 254 - https://leetcode.com/problems/factor-combinations/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Numbers can be regarded as the product of their factors. Given an integer n,
return all possible combinations of its factors. Each factor must be in the range
[2, n-1] (factors strictly greater than 1 and strictly less than n; i.e. the
trivial combination [n] itself and the factor 1 are NOT allowed). You may return
the answer in any order, and each combination's factors should be in
non-decreasing order.

Constraints:
  - 1 <= n <= 10^7

Example:
  Input:  n = 12
  Output: [[2,6],[2,2,3],[3,4]]
  Explanation: 2*6=12, 2*2*3=12, 3*4=12. Note [12] alone is excluded.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach tries every factor from 2 up to n for the first position, then
recursively factor the quotient with the same full range, generating many
duplicate orderings like [3,4] and [4,3] that must later be deduplicated via a
set. Scanning up to n at every level and deduping is both slow (O(n) per level)
and memory-heavy. Time is loosely exponential in the number of factorizations.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtrack while enforcing non-decreasing factors: carry a "start" lower bound so
each chosen factor is >= the previous one — this eliminates duplicates without a
set. From the current remaining value, try factors f from start up to sqrt(remaining):
if f divides remaining, record the combination [...path, f, remaining/f] (a valid
2+ factor split), then recurse with remaining/f and start = f to keep going
deeper. Stopping the loop at sqrt(remaining) avoids redundant work since the
larger cofactor is handled by the recorded pair. This yields each combination
exactly once in sorted order.
*/

import java.util.ArrayList;
import java.util.List;

class FactorCombinations {

    public List<List<Integer>> getFactors(int n) {
        List<List<Integer>> result = new ArrayList<>();
        backtrack(n, 2, new ArrayList<>(), result);
        return result;
    }

    // remaining = value still to be factored; start = smallest allowed next factor.
    private void backtrack(int remaining, int start, List<Integer> path,
                           List<List<Integer>> result) {
        // Try factors only up to sqrt(remaining); the cofactor handles the rest.
        for (int f = start; (long) f * f <= remaining; f++) {
            if (remaining % f == 0) {
                // Record the split [...path, f, remaining/f].
                path.add(f);
                List<Integer> combo = new ArrayList<>(path);
                combo.add(remaining / f);
                result.add(combo);

                // Recurse to further factor the quotient, keeping factors non-decreasing.
                backtrack(remaining / f, f, path, result);

                path.remove(path.size() - 1); // undo
            }
        }
    }

    public static void main(String[] args) {
        FactorCombinations sol = new FactorCombinations();
        System.out.println(sol.getFactors(12)); // [[2, 6], [2, 2, 3], [3, 4]]
        System.out.println(sol.getFactors(37)); // [] (prime -> no non-trivial factors)
    }
}

/* COMPLEXITY: Time O(number_of_combinations * sqrt(n)) roughly, Space O(log n)
   recursion depth (path length) plus the output.
   TIPS/GOTCHAS: Passing "start" enforces sorted, duplicate-free combinations.
   Loop to sqrt(remaining) and always emit the (f, remaining/f) pair. */
