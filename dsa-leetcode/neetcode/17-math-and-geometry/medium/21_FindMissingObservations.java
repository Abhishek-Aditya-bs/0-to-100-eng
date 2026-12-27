/*
Problem 21: Find Missing Observations  [Math & Geometry | Medium]
LeetCode: 2028 - https://leetcode.com/problems/find-missing-observations/

--- PROBLEM STATEMENT ---
You rolled a 6-sided die n + m times. You can see m of the rolls (array `rolls`)
but lost the other n rolls. Given the integer `mean` of ALL n + m rolls, return
an array of length n containing the missing observations such that the average of
all n + m rolls equals exactly `mean`. Each value must be in [1, 6].
If no valid answer exists, return an empty array. Any valid answer is accepted.

Constraints: m == rolls.length; 1 <= n, m <= 1e5; 1 <= mean <= 6; 1 <= rolls[i] <= 6.

Example:
  Input: rolls = [3,2,4,3], mean = 4, n = 2
  Output: [6,6]   (total must be 4*(2+4)=24; observed sum=12; missing sum=12 -> [6,6])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to try every combination of n dice values (each 1..6) and check
whether the combined average equals mean. That's 6^n possibilities, which is
exponential and completely infeasible for n up to 1e5. So brute force is only a
conceptual baseline; it is O(6^n) time and we never actually run it.

--- OPTIMAL (how I'd explain it in an interview) ---
The total sum over all n+m rolls must be mean*(n+m). Subtract the known sum of
`rolls` to get the required missing sum S for the n missing dice. Feasibility:
the missing sum must lie in [n*1, n*6]; if S < n or S > 6n there's no answer.
Otherwise distribute S across n dice greedily: base each die at S/n and add the
remainder (S % n) by bumping that many dice up by 1. This is O(n+m) time.
*/

import java.util.Arrays;

class FindMissingObservations {

    public int[] missingRolls(int[] rolls, int mean, int n) {
        int m = rolls.length;
        // Sum of all n+m rolls must equal mean*(n+m).
        int totalSum = mean * (n + m);
        // Subtract the observed sum to get the sum the n missing rolls must add up to.
        int observed = 0;
        for (int r : rolls) observed += r;
        int missingSum = totalSum - observed;

        // Each missing die is in [1,6], so the missing sum must be within [n, 6n].
        if (missingSum < n || missingSum > 6 * n) return new int[0];

        int[] ans = new int[n];
        int base = missingSum / n;     // floor value every die gets at minimum
        int rem = missingSum % n;      // leftover to spread one-by-one
        for (int i = 0; i < n; i++) {
            // First `rem` dice get base+1, the rest get base. All stay within [1,6].
            ans[i] = base + (i < rem ? 1 : 0);
        }
        return ans;
    }

    public static void main(String[] args) {
        FindMissingObservations sol = new FindMissingObservations();
        System.out.println(Arrays.toString(sol.missingRolls(new int[]{3, 2, 4, 3}, 4, 2))); // e.g. [6,6]
        System.out.println(Arrays.toString(sol.missingRolls(new int[]{1, 5, 6}, 3, 4)));    // [2,3,2,3] etc
        System.out.println(Arrays.toString(sol.missingRolls(new int[]{1, 2, 3, 4}, 6, 4))); // [] (impossible)
    }
}

/* COMPLEXITY: Time O(n+m), Space O(n) for the output.
   TIPS/GOTCHAS: Watch the feasibility bound [n, 6n]; integer mean means total is exact, no rounding. */
