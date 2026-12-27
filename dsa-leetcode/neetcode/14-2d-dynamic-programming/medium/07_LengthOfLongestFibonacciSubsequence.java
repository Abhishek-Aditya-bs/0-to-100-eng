/*
Problem 07: Length of Longest Fibonacci Subsequence  [2-D Dynamic Programming | Medium]
LeetCode: 873 - https://leetcode.com/problems/length-of-longest-fibonacci-like-subsequence/

--- PROBLEM STATEMENT ---
A sequence x1, x2, ..., xn is Fibonacci-like if n >= 3 and x[i] + x[i+1] == x[i+2] for all
valid i. Given a strictly increasing array arr of positive integers, return the length of the
longest Fibonacci-like subsequence (keeping order), or 0 if none exists.
Constraints: 3 <= arr.length <= 1000; 1 <= arr[i] < arr[i+1] <= 10^9.

Example:
  Input: arr = [1,2,3,4,5,6,7,8]
  Output: 5   (e.g. [1,2,3,5,8])

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every pair (i, j) as the first two elements, then greedily search forward for the required
next value arr[i]+arr[j], extending the chain while it keeps existing. Each extension search
costs a scan or a hash lookup; with up to n^2 starting pairs and chains as long as O(log(max))
(Fibonacci grows exponentially), this is about O(n^2 log(max)). It works but recomputes shared
chain tails repeatedly.

--- OPTIMAL (how I'd explain it in an interview) ---
A Fibonacci-like subsequence ending at indices (j, k) is determined by the prior element. I store
a value-to-index map, then for each pair (j, k) with j < k I check whether arr[k] - arr[j] exists
at some index i < j. If so, dp[j][k] = dp[i][j] + 1, otherwise the base length is 2. dp[i][j]
holds the length of the chain ending in arr[i], arr[j]. The answer is the max dp value that is
>= 3. This is O(n^2) time with O(n^2) space.
*/

import java.util.HashMap;
import java.util.Map;

class LengthOfLongestFibonacciSubsequence {
    public int lenLongestFibSubseq(int[] arr) {
        int n = arr.length;
        Map<Integer, Integer> indexOf = new HashMap<>();
        for (int i = 0; i < n; i++) indexOf.put(arr[i], i);

        // dp[j][k] = length of Fibonacci-like chain ending with arr[j], arr[k]. Base = 2.
        int[][] dp = new int[n][n];
        int best = 0;

        for (int k = 0; k < n; k++) {
            for (int j = 0; j < k; j++) {
                int need = arr[k] - arr[j];                 // the element that should precede arr[j]
                Integer i = indexOf.get(need);
                if (need < arr[j] && i != null) {
                    dp[j][k] = dp[i][j] + 1;                // extend the chain ending at (i, j)
                } else {
                    dp[j][k] = 2;                           // start a fresh pair
                }
                best = Math.max(best, dp[j][k]);
            }
        }
        return best >= 3 ? best : 0;                        // need length >= 3 to count
    }

    public static void main(String[] args) {
        LengthOfLongestFibonacciSubsequence sol = new LengthOfLongestFibonacciSubsequence();
        System.out.println(sol.lenLongestFibSubseq(new int[]{1,2,3,4,5,6,7,8}));   // 5
        System.out.println(sol.lenLongestFibSubseq(new int[]{1,3,7,11,12,14,18})); // 3
    }
}

/* COMPLEXITY: Time O(n^2), Space O(n^2).
   TIPS/GOTCHAS: Require need < arr[j] (strictly) so index i < j and we don't reuse arr[j].
   Initialize chains to length 2; only report a result of at least 3. */
