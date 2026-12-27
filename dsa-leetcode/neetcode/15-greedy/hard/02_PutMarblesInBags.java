/*
Problem 02: Put Marbles in Bags  [Greedy | Hard]
LeetCode: 2551 - https://leetcode.com/problems/put-marbles-in-bags/

--- PROBLEM STATEMENT ---
You have k bags and a 0-indexed array weights where weights[i] is the weight of
the i-th marble. Distribute marbles into the k bags such that:
  - No bag is empty.
  - Each bag holds a CONTIGUOUS range of indices i..j (if marbles i and j share
    a bag, every marble between them is in that bag too).
  - The cost of a bag holding range i..j is weights[i] + weights[j].
The score is the sum of all k bag costs. Return the difference between the
MAXIMUM possible score and the MINIMUM possible score.

Constraints: 1 <= k <= weights.length <= 10^5 ; 1 <= weights[i] <= 10^9.

Example:
  Input:  weights = [1,3,5,1], k = 2
  Output: 4
  Min score = [1],[3,5,1] -> (1+1)+(3+1)=6 ; Max = [1,3],[5,1] -> (1+3)+(5+1)=10.
  Difference = 10 - 6 = 4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
We must split the array into k contiguous groups, i.e. choose k-1 cut positions
among the n-1 gaps. The score equals weights[0] + weights[n-1] (always paired
endpoints) plus, for each cut between index i and i+1, the value
weights[i] + weights[i+1]. Brute force enumerates every way to choose k-1 of the
n-1 gaps, computes each score, and tracks min/max — that's C(n-1, k-1) subsets,
exponential and hopeless for n=10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: weights[0] and weights[n-1] always belong to the first and last
bag, so they appear in every distribution and cancel out in (max - min). The
only thing that varies is the sum of the k-1 chosen "pair sums" pairSum[i] =
weights[i] + weights[i+1] for the gaps we cut at. To MAXIMIZE the score we pick
the k-1 largest gap pair-sums; to MINIMIZE, the k-1 smallest. So compute all n-1
adjacent pair sums, sort them, and return (sum of top k-1) - (sum of bottom k-1).
If k == 1 there are no cuts, so the answer is 0.
*/

import java.util.Arrays;

class PutMarblesInBags {
    public long putMarbles(int[] weights, int k) {
        int n = weights.length;
        if (k == 1 || n == k) return 0; // no choice in cuts (or forced cuts)

        // Each adjacent gap, if cut, contributes weights[i]+weights[i+1].
        long[] pairSums = new long[n - 1];
        for (int i = 0; i < n - 1; i++) {
            pairSums[i] = (long) weights[i] + weights[i + 1];
        }

        // Sort gaps; pick k-1 largest for max score, k-1 smallest for min score.
        Arrays.sort(pairSums);
        long diff = 0;
        for (int i = 0; i < k - 1; i++) {
            // Largest from the top minus smallest from the bottom.
            diff += pairSums[n - 2 - i] - pairSums[i];
        }
        return diff;
    }

    public static void main(String[] args) {
        PutMarblesInBags s = new PutMarblesInBags();
        System.out.println(s.putMarbles(new int[]{1, 3, 5, 1}, 2)); // 4
        System.out.println(s.putMarbles(new int[]{1, 3}, 2));       // 0
    }
}

/* COMPLEXITY: Time O(n log n) for the sort, Space O(n) for pair sums.
   TIPS/GOTCHAS: Endpoints weights[0]/weights[n-1] cancel in the difference—do
   not include them. Use long: weights up to 1e9 and n up to 1e5 overflow int. */
