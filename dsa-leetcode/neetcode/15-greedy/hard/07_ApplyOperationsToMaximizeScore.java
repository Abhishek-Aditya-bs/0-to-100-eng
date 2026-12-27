/*
Problem 07: Apply Operations to Maximize Score  [Greedy | Hard]
LeetCode: 2818 - https://leetcode.com/problems/apply-operations-to-maximize-score/

--- PROBLEM STATEMENT ---
You are given an array nums of n positive integers and an integer k. You start
with score = 1. Apply the following operation AT MOST k times:
  1) Choose a non-empty subarray nums[l..r] you have NOT chosen before.
  2) From it, pick the element x with the highest "prime score"; ties broken by
     SMALLEST index.
  3) Multiply your score by x.
The prime score of an integer is its number of DISTINCT prime factors (e.g.
prime score of 300 = 2*2*3*5*5 is 3). Return the maximum score modulo 1e9+7.

Constraints: 1 <= nums.length <= 10^5 ; 1 <= nums[i] <= 10^5 ; 1 <= k <=
min(n*(n+1)/2, 10^9).

Example:
  Input:  nums = [8,3,9,3,8], k = 2
  Output: 81
  Pick subarray [9] -> score 9; pick [9,3] (9 has higher tie via index) -> score 81.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all O(n^2) subarrays; for each, find the element with the highest
prime score (smallest index on ties) — that's the element this subarray would
contribute. Then greedily, k times, choose the still-unused subarray whose
"chosen element" has the largest value and multiply it in. Tracking used
subarrays and re-scanning is astronomically slow (O(n^2) subarrays, each scan
O(n)), totally infeasible for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
For each index i, figure out HOW MANY subarrays select nums[i] as their chosen
element: i wins a subarray when it has a strictly higher prime score than every
other element, and on ties wins only against equal-score elements to its right
and strictly-higher to its left. Using a monotonic stack, find left[i] = nearest
index with prime score >= score[i], and right[i] = nearest with score > score[i].
Then count = (i-left)*(right-i) subarrays where i is the chosen element. Now sort
indices by VALUE descending (these are greedy: spend operations on the largest
values first). For each, multiply score by value^min(k, count) via fast modular
exponentiation and subtract that many from k, until k runs out.
*/

import java.util.Arrays;

class ApplyOperationsToMaximizeScore {
    private static final int MOD = 1_000_000_007;

    public int maximumScore(java.util.List<Integer> numsList, int k) {
        int n = numsList.size();
        int[] nums = new int[n];
        int maxVal = 0;
        for (int i = 0; i < n; i++) {
            nums[i] = numsList.get(i);
            maxVal = Math.max(maxVal, nums[i]);
        }

        // Prime score = number of distinct prime factors. Precompute the smallest
        // prime factor (SPF) up to maxVal via a sieve, then count distinct primes.
        int[] spf = new int[maxVal + 1];
        for (int i = 2; i <= maxVal; i++) {
            if (spf[i] == 0) { // i is prime
                for (int j = i; j <= maxVal; j += i) {
                    if (spf[j] == 0) spf[j] = i;
                }
            }
        }
        int[] primeScore = new int[n];
        for (int i = 0; i < n; i++) {
            int x = nums[i], cnt = 0;
            while (x > 1) {
                int p = spf[x];
                cnt++;                       // a new distinct prime factor
                while (x % p == 0) x /= p;   // strip all copies of p
            }
            primeScore[i] = cnt;
        }

        // For each i, count subarrays where nums[i] is the chosen element.
        // left[i]: nearest index left with primeScore >= primeScore[i] (else -1).
        // right[i]: nearest index right with primeScore >  primeScore[i] (else n).
        int[] left = new int[n];
        int[] right = new int[n];
        java.util.Deque<Integer> stack = new java.util.ArrayDeque<>();
        for (int i = 0; i < n; i++) {
            while (!stack.isEmpty() && primeScore[stack.peek()] < primeScore[i]) stack.pop();
            left[i] = stack.isEmpty() ? -1 : stack.peek();
            stack.push(i);
        }
        stack.clear();
        for (int i = n - 1; i >= 0; i--) {
            while (!stack.isEmpty() && primeScore[stack.peek()] <= primeScore[i]) stack.pop();
            right[i] = stack.isEmpty() ? n : stack.peek();
            stack.push(i);
        }

        // subarray count for index i = choices of left endpoint * choices of right endpoint.
        long[] counts = new long[n];
        for (int i = 0; i < n; i++) {
            counts[i] = (long) (i - left[i]) * (right[i] - i);
        }

        // Greedy: spend operations on the largest VALUES first.
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(nums[b], nums[a]));

        long score = 1;
        long remaining = k;
        for (int idx : order) {
            if (remaining <= 0) break;
            long use = Math.min(remaining, counts[idx]); // ops we can put on this value
            score = (score * power(nums[idx], use)) % MOD;
            remaining -= use;
        }
        return (int) score;
    }

    // Fast modular exponentiation: base^exp mod MOD.
    private long power(long base, long exp) {
        base %= MOD;
        long result = 1;
        while (exp > 0) {
            if ((exp & 1) == 1) result = (result * base) % MOD;
            base = (base * base) % MOD;
            exp >>= 1;
        }
        return result;
    }

    public static void main(String[] args) {
        ApplyOperationsToMaximizeScore s = new ApplyOperationsToMaximizeScore();
        System.out.println(s.maximumScore(Arrays.asList(8, 3, 9, 3, 8), 2));        // 81
        System.out.println(s.maximumScore(Arrays.asList(19, 12, 14, 6, 10, 18), 3)); // 4788
    }
}

/* COMPLEXITY: Time O(maxVal log log maxVal + n log n) (sieve + sort + stacks),
   Space O(maxVal + n). TIPS/GOTCHAS: Tie-break asymmetry is critical: use >= on
   the left scan and > (<= pop) on the right scan so each subarray is counted by
   exactly one index. Use modular exponentiation—counts can be huge. */
