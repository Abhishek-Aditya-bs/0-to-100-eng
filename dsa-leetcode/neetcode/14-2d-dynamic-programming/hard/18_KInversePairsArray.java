/*
Problem 18: K Inverse Pairs Array  [2-D Dynamic Programming | Hard]
LeetCode: 629 - https://leetcode.com/problems/k-inverse-pairs-array/

--- PROBLEM STATEMENT ---
For an array of integers 1..n (a permutation), an inverse pair is a pair (i, j) with i < j
and a[i] > a[j]. Given two integers n and k, return the number of different permutations of
1..n that have EXACTLY k inverse pairs, modulo 1e9 + 7.

Constraints:
- 1 <= n <= 1000
- 0 <= k <= 1000

Example:
  Input: n = 3, k = 1
  Output: 2
  (Permutations [1,3,2] and [2,1,3] each have exactly 1 inverse pair.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate all n! permutations of 1..n, count inverse pairs in each (O(n^2) or via merge sort),
and tally those equal to k. Factorial explosion makes this impossible beyond tiny n; even n=12
is already over 400 million permutations.

--- OPTIMAL (how I'd explain it in an interview) ---
DP over (n, k). When inserting the largest element n into a permutation of 1..n-1, placing it
in the last position adds 0 inverse pairs, second-to-last adds 1, ..., first adds n-1. So
dp[n][k] = sum over i=0..min(k, n-1) of dp[n-1][k-i]. That inner sum is a sliding window, which
we collapse using prefix sums / the recurrence dp[n][k] = dp[n][k-1] + dp[n-1][k] - dp[n-1][k-n].
This gives O(n*k) time and O(k) space with a rolling row.
*/

class KInversePairsArray {
    static final int MOD = 1_000_000_007;

    public int kInversePairs(int n, int k) {
        // prev[j] = number of perms of size (i-1) with j inverse pairs
        long[] prev = new long[k + 1];
        prev[0] = 1; // one permutation of size 1, zero inverse pairs (also base for size 0)

        for (int i = 2; i <= n; i++) {
            long[] cur = new long[k + 1];
            long windowSum = 0; // sum of prev[j-(i-1) .. j]
            for (int j = 0; j <= k; j++) {
                // sliding window of width i: add prev[j], drop prev[j-i] when it leaves window
                windowSum = (windowSum + prev[j]) % MOD;
                if (j >= i) {
                    windowSum = (windowSum - prev[j - i] + MOD) % MOD;
                }
                cur[j] = windowSum;
            }
            prev = cur;
        }
        return (int) prev[k];
    }

    public static void main(String[] args) {
        KInversePairsArray s = new KInversePairsArray();
        System.out.println(s.kInversePairs(3, 0)); // 1
        System.out.println(s.kInversePairs(3, 1)); // 2
        System.out.println(s.kInversePairs(1000, 1000)); // large modular value
    }
}

/* COMPLEXITY: Time O(n*k), Space O(k).
   TIPS/GOTCHAS: Inserting element i can contribute 0..i-1 new inverse pairs -> a width-i
   sliding-window sum over the previous row. Add MOD before taking mod on the subtraction. */
