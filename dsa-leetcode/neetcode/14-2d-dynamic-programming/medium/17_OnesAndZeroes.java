/*
Problem 17: Ones and Zeroes  [2-D Dynamic Programming | Medium]
LeetCode: 474 - https://leetcode.com/problems/ones-and-zeroes/

--- PROBLEM STATEMENT ---
You are given an array of binary strings strs and two integers m and n. Return the size of the
largest subset of strs such that there are at most m zeros and n ones in total across the chosen
strings. A set x is a subset of y if every element of x is also in y.
Constraints: 1 <= strs.length <= 600; 1 <= strs[i].length <= 100; strs[i] is binary; 1 <= m, n <= 100.
Example: strs = ["10","0001","111001","1","0"], m = 5, n = 3 -> Output: 4
  (e.g. {"10","0001","1","0"} uses 5 zeros and 3 ones).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
This is a take-or-skip subset problem: for each string decide to include it (if budget allows) or
skip it, recursing on (index, zerosLeft, onesLeft) and maximizing the count. Exploring all 2^k
subsets of k strings is exponential, O(2^k), and recomputes many identical (index, zeros, ones)
states, so it is impractical for 600 strings.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a 0/1 knapsack with TWO capacities — zeros (m) and ones (n) — so the DP table is 2-D over
those two budgets. dp[i][j] = max number of strings selectable using at most i zeros and j ones.
Process strings one at a time; for a string with z zeros and o ones, update dp[i][j] = max(dp[i][j],
dp[i-z][j-o] + 1), iterating i and j DOWNWARD so each string is used at most once. The answer is
dp[m][n]. This is O(L * m * n) where L = number of strings.
*/

class OnesAndZeroes {
    public int findMaxForm(String[] strs, int m, int n) {
        // dp[i][j] = max strings chosen using at most i zeros and j ones
        int[][] dp = new int[m + 1][n + 1];
        for (String s : strs) {
            int zeros = 0, ones = 0;
            for (char c : s.toCharArray()) {     // count this string's cost
                if (c == '0') zeros++;
                else ones++;
            }
            // 0/1 knapsack: iterate budgets downward so this string is used at most once
            for (int i = m; i >= zeros; i--) {
                for (int j = n; j >= ones; j--) {
                    dp[i][j] = Math.max(dp[i][j], dp[i - zeros][j - ones] + 1);
                }
            }
        }
        return dp[m][n];
    }

    public static void main(String[] args) {
        OnesAndZeroes sol = new OnesAndZeroes();
        System.out.println(sol.findMaxForm(new String[]{"10", "0001", "111001", "1", "0"}, 5, 3)); // 4
        System.out.println(sol.findMaxForm(new String[]{"10", "0", "1"}, 1, 1));                     // 2
    }
}

/* COMPLEXITY: Time O(L * m * n) (L = strs.length), Space O(m * n).
   TIPS/GOTCHAS: Two budgets => 2-D knapsack. Iterate BOTH i and j downward to keep it 0/1 (each string once). Counting zeros/ones per string is part of the per-item cost. */
