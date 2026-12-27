/*
Problem 06: Maximize Score After N Operations  [1-D Dynamic Programming | Hard]
LeetCode: 1799 - https://leetcode.com/problems/maximize-score-after-n-operations/

--- PROBLEM STATEMENT ---
You are given nums, an array of positive integers of size 2*n. You must perform n operations.
In the i-th operation (1-indexed), you pick two remaining elements x and y, gain a score of
i * gcd(x, y), and remove both x and y from nums. Return the maximum total score achievable
after all n operations.

Constraints:
  - 1 <= n <= 7
  - nums.length == 2 * n
  - 1 <= nums[i] <= 10^6

Example:
  Input: nums = [3,4,6,8]
  Output: 11
  (Op1: gcd(3,6)=3 -> 1*3=3; Op2: gcd(4,8)=4 -> 2*4=8; total 11.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach tries every way to pair up the 2n elements across the n operations,
multiplying each pair's gcd by its operation index and maximizing the sum. The number of perfect
pairings of 2n elements is (2n-1)!!, and assigning which pair goes to which operation multiplies
that further, so pure enumeration is super-exponential. Since 2n can be 14, this explodes into
billions of arrangements, far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Since 2n <= 14, represent the set of still-available elements as a bitmask over their indices
(2^14 states). dp[mask] = max score reachable from the state where elements in 'mask' are still
present. The operation number is derivable from how many bits are already used: if k bits remain,
we are about to perform operation (n - k/2 + 1). For each pair of set bits i<j in the mask, we
clear them and add (opIndex * gcd(nums[i], nums[j])) to dp of the smaller mask, taking the max.
This memoized bitmask DP runs over all masks with pair transitions.
*/

class MaximizeScoreAfterNOperations {
    public int maxScore(int[] nums) {
        int m = nums.length;            // = 2n
        int n = m / 2;
        int full = 1 << m;
        // Precompute gcd of every pair to avoid recomputation inside the DP.
        int[][] g = new int[m][m];
        for (int i = 0; i < m; i++)
            for (int j = i + 1; j < m; j++)
                g[i][j] = gcd(nums[i], nums[j]);

        int[] dp = new int[full]; // dp[mask] = best score using exactly the elements set in 'mask'

        // Iterate masks; only process masks whose popcount is even (valid mid-game states).
        for (int mask = 1; mask < full; mask++) {
            int used = Integer.bitCount(mask);
            if ((used & 1) != 0) continue;        // odd count can't be a clean post-operation state
            int op = used / 2;                    // this many operations have been completed -> next op index
            for (int i = 0; i < m; i++) {
                if ((mask & (1 << i)) == 0) continue;
                for (int j = i + 1; j < m; j++) {
                    if ((mask & (1 << j)) == 0) continue;
                    int prev = mask ^ (1 << i) ^ (1 << j); // state before adding this pair
                    // Adding pair (i,j) as the op-th operation contributes op * gcd.
                    int cand = dp[prev] + op * g[i][j];
                    if (cand > dp[mask]) dp[mask] = cand;
                }
            }
        }
        return dp[full - 1];
    }

    private int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }

    public static void main(String[] args) {
        MaximizeScoreAfterNOperations s = new MaximizeScoreAfterNOperations();
        System.out.println(s.maxScore(new int[]{1,2}));             // 1
        System.out.println(s.maxScore(new int[]{3,4,6,8}));         // 11
        System.out.println(s.maxScore(new int[]{1,2,3,4,5,6}));     // 14
    }
}

/* COMPLEXITY: Time O(2^(2n) * (2n)^2) for the pair scan per mask. Space O(2^(2n)).
   TIPS/GOTCHAS: Operation index comes from popcount/2 of the mask, so build masks bottom-up.
   Precompute pairwise gcd; n<=7 keeps 2^14 states tiny. Build "forward" (add a pair) to read dp[prev]. */
