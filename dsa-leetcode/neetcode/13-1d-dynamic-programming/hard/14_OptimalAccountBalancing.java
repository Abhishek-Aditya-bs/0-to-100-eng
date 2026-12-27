/*
Problem 14: Optimal Account Balancing  [1-D Dynamic Programming | Hard]
LeetCode: 465 - https://leetcode.com/problems/optimal-account-balancing/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an array of transactions, where transactions[i] = [from_i, to_i, amount_i]
means person from_i gave amount_i dollars to person to_i. Return the minimum number of
transactions required to settle the debt (make everyone's net balance zero).

Constraints:
  - 1 <= transactions.length <= 8
  - transactions[i].length == 3
  - 0 <= from_i, to_i < 12  (person ids), from_i != to_i
  - 1 <= amount_i <= 100

Example:
  Input:  transactions = [[0,1,10],[2,0,5]]
  Output: 2
  Explanation: Net balances: person0 = -10+5 = -5, person1 = +10, person2 = -5.
               #1 person1 pays person0 $5; #2 person1 pays person2 $5. Two transactions.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
First collapse transactions into net balances per person and drop the zeros, leaving a list of
debts (some negative, some positive) that sum to zero. A greedy "match biggest debtor with
biggest creditor" gives a valid but not always minimal answer. To be exact you'd try every
pairing of who-settles-with-whom, which is exponential in the number of non-zero accounts.

--- OPTIMAL (how I'd explain it in an interview) ---
After reducing to a list of non-zero net balances, the goal is to partition them into the
maximum number of groups that each sum to zero; the answer is (count of non-zero accounts)
minus (number of zero-sum groups). Equivalently, DFS/backtracking from index i: skip zeros,
then try giving account[i]'s debt to every later account[j] of opposite sign, recurse, and
take the minimum transaction count. With at most ~12 non-zero balances, a bitmask DP over
subsets (dp[mask] = max zero-sum subgroups within mask) or memoized backtracking runs in
acceptable time. Here I use clean recursive backtracking with pruning.
*/

import java.util.HashMap;
import java.util.Map;

class OptimalAccountBalancing {

    public int minTransfers(int[][] transactions) {
        // Compute net balance for each person.
        Map<Integer, Integer> bal = new HashMap<>();
        for (int[] t : transactions) {
            bal.merge(t[0], -t[2], Integer::sum); // payer loses money
            bal.merge(t[1], t[2], Integer::sum);  // receiver gains money
        }

        // Keep only non-zero balances; these are what we must settle.
        int[] debts = bal.values().stream().filter(v -> v != 0).mapToInt(Integer::intValue).toArray();
        return dfs(debts, 0);
    }

    // Settle debts starting from index i, return min transactions needed.
    private int dfs(int[] debts, int i) {
        // Skip already-settled accounts.
        while (i < debts.length && debts[i] == 0) i++;
        if (i == debts.length) return 0; // everyone settled

        int min = Integer.MAX_VALUE;
        for (int j = i + 1; j < debts.length; j++) {
            // Only settle with an account of opposite sign (a creditor pairs with a debtor).
            if (debts[j] * debts[i] < 0) {
                debts[j] += debts[i];          // transfer debts[i] onto account j (one transaction)
                min = Math.min(min, 1 + dfs(debts, i + 1));
                debts[j] -= debts[i];          // backtrack
                // If we found an exact match, no later choice can do better for this i.
                if (debts[i] + debts[j] == 0) break;
            }
        }
        return min;
    }

    public static void main(String[] args) {
        OptimalAccountBalancing s = new OptimalAccountBalancing();
        System.out.println(s.minTransfers(new int[][]{{0, 1, 10}, {2, 0, 5}})); // 2
        System.out.println(s.minTransfers(new int[][]{{0, 1, 10}, {1, 0, 1}, {1, 2, 5}, {2, 0, 5}})); // 1
    }
}

/* COMPLEXITY: Time O(n!) worst case over n non-zero accounts (heavily pruned), Space O(n) recursion.
   TIPS/GOTCHAS: Reduce to net balances FIRST and drop zeros. The early `break` on an exact-zero
   match is an important optimization that keeps the search tractable for up to ~12 accounts. */
