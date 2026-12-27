/*
Problem 12: Divide Players Into Teams of Equal Skill  [Two Pointers | Medium]
LeetCode: 2491 - https://leetcode.com/problems/divide-players-into-teams-of-equal-skill/

--- PROBLEM STATEMENT ---
You are given a positive integer array skill of EVEN length n, where skill[i] is the skill of
the i-th player. Divide the players into n/2 teams of size 2 such that the total skill of each
team is EQUAL. The "chemistry" of a team is the PRODUCT of the skills of its two players.
Return the SUM of the chemistry of all teams, or return -1 if there is no valid division such
that every team has the same total skill.

Key constraints:
  - 2 <= skill.length <= 10^5, skill.length is even.
  - 1 <= skill[i] <= 1000.

Example:
  Input:  skill = [3,2,5,1,3,4]
  Output: 22
  Explanation: Teams (1,5),(2,4),(3,3) each sum to 6. Chemistry = 1*5 + 2*4 + 3*3 = 5+8+9 = 22.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to try every way to partition the n players into pairs, check that all
pairs share the same sum, and accumulate the products. The number of pairings grows factorially
((n-1)!! pairings), so this is exponential and infeasible even for moderate n. We need a way to
fix the required pair sum and pair players deterministically.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: if a valid division exists, every team must sum to total/(n/2). After sorting, the
smallest skill MUST pair with the largest skill (otherwise the small element can never reach the
target sum with anything smaller). So sort, then use two pointers from both ends: each pair must
equal the fixed target sum; if any pair deviates, return -1. Otherwise add the product to the
answer. This is O(n log n) for the sort and O(n) for the two-pointer sweep.
*/

import java.util.Arrays;

class DividePlayersIntoTeamsOfEqualSkill {

    public long dividePlayers(int[] skill) {
        Arrays.sort(skill);                        // ascending so smallest pairs with largest
        int n = skill.length;
        long total = 0;
        for (int s : skill) total += s;
        // required sum per team; each of the n/2 teams must equal this
        long target = total / (n / 2);
        // (no need to check divisibility separately - the pair check below catches mismatches)

        long chemistry = 0;
        int lo = 0, hi = n - 1;                    // two pointers from both ends
        while (lo < hi) {
            // each pair must sum exactly to target, else division is impossible
            if (skill[lo] + skill[hi] != target) return -1;
            chemistry += (long) skill[lo] * skill[hi];  // accumulate the product (chemistry)
            lo++;
            hi--;
        }
        return chemistry;
    }

    public static void main(String[] args) {
        DividePlayersIntoTeamsOfEqualSkill sol = new DividePlayersIntoTeamsOfEqualSkill();

        System.out.println(sol.dividePlayers(new int[]{3, 2, 5, 1, 3, 4})); // 22
        System.out.println(sol.dividePlayers(new int[]{3, 4}));             // 12
        System.out.println(sol.dividePlayers(new int[]{1, 1, 2, 3}));       // -1
    }
}

/* COMPLEXITY: Time O(n log n) (sort dominates), Space O(1) extra.
   TIPS/GOTCHAS: Use long for the chemistry sum (up to ~5e7 here, but be safe). The pair-sum
   check naturally rejects non-divisible totals, so no separate divisibility test is needed. */
