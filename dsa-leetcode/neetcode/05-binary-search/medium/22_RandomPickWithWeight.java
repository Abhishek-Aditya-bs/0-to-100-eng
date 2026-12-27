/*
Problem 22: Random Pick with Weight  [Binary Search | Medium]
LeetCode: 528 - https://leetcode.com/problems/random-pick-with-weight/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array of positive integers w, where w[i] is the weight of
index i. Implement the function pickIndex() which randomly picks an index in the range
[0, w.length - 1] and returns it. The probability of picking index i is
w[i] / sum(w). Calls to pickIndex should follow these probabilities.

Constraints:
  1 <= w.length <= 1e4
  1 <= w[i] <= 1e5
  pickIndex will be called at most 1e4 times.

Example:
  Input: ["Solution","pickIndex"], [[[1,3]],[]]
  w = [1,3] -> index 0 has probability 1/4, index 1 has probability 3/4.
  pickIndex() returns 0 about 25% of the time and 1 about 75% of the time.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is to build an expanded "bag" array repeating each index i exactly w[i]
times, then pick a uniformly random slot. That gives correct probabilities but uses
O(sum(w)) memory which can blow up (up to 1e9 here), and construction is O(sum(w)). It
wastes huge space just to encode proportions that a prefix sum captures compactly.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute a prefix-sum array where prefix[i] = w[0]+...+w[i]; the total is prefix[n-1].
Each index i "owns" the half-open range (prefix[i-1], prefix[i]] within [1, total]. To
pick, generate a uniform target in [1, total] and binary-search for the smallest prefix
value >= target (lower bound). That index is returned, and the size of each owned range
is exactly w[i], so probabilities are proportional. Construction is O(N), each pick is
O(log N).
*/

import java.util.Random;

class RandomPickWithWeight {

    private final int[] prefix; // prefix[i] = cumulative weight up to and including index i
    private final int total;    // total weight = prefix[n-1]
    private final Random rng = new Random();

    RandomPickWithWeight(int[] w) {
        prefix = new int[w.length];
        int running = 0;
        for (int i = 0; i < w.length; i++) {
            running += w[i];      // accumulate weights into a monotonically increasing array
            prefix[i] = running;
        }
        total = running;
    }

    int pickIndex() {
        // target is uniform in [1, total]; nextInt(total) gives [0,total-1], so +1.
        int target = rng.nextInt(total) + 1;
        // Binary search for the smallest index whose prefix >= target (lower bound).
        int lo = 0, hi = prefix.length - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (prefix[mid] < target) {
                lo = mid + 1;     // need a larger cumulative bucket
            } else {
                hi = mid;         // prefix[mid] >= target: candidate, keep searching left
            }
        }
        return lo;
    }

    public static void main(String[] args) {
        RandomPickWithWeight s = new RandomPickWithWeight(new int[]{1, 3});
        // Sample many times and show the empirical distribution (~25% index 0, ~75% index 1).
        int[] counts = new int[2];
        int trials = 100000;
        for (int i = 0; i < trials; i++) counts[s.pickIndex()]++;
        System.out.printf("index0 ~%.2f, index1 ~%.2f%n",
                counts[0] / (double) trials, counts[1] / (double) trials); // ~0.25, ~0.75
    }
}

/* COMPLEXITY: Time O(N) build, O(log N) per pick; Space O(N).
   TIPS/GOTCHAS: Target must be 1-based (use nextInt(total)+1) and search for lower bound
   (smallest prefix >= target), otherwise off-by-one bias creeps into the distribution. */
