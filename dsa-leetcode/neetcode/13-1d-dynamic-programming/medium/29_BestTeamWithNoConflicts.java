/*
Problem 29: Best Team With No Conflicts  [1-D Dynamic Programming | Medium]
LeetCode: 1626 - https://leetcode.com/problems/best-team-with-no-conflicts/

--- PROBLEM STATEMENT ---
You are forming a basketball team from players given by parallel arrays scores and ages
(scores[i], ages[i] for player i). A team has a conflict if a YOUNGER player has a STRICTLY
HIGHER score than an OLDER player; players of the SAME age never conflict regardless of score.
Choose any subset of players with no conflict to maximize the team's total score. Return that
maximum total score.
Constraints: 1 <= scores.length == ages.length <= 1000, 1 <= scores[i] <= 10^6, 1 <= ages[i] <= 1000.
Example: scores = [1,3,5,10,15], ages = [1,2,3,4,5]  ->  Output: 34  (pick everyone; ages and scores agree)
  scores = [4,5,6,5], ages = [2,1,2,1]  ->  Output: 16  (the two age-1 players + one age-2 with score>=5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try all 2^n subsets, and for each check every pair to confirm no younger-but-higher-scoring
conflict, summing scores of valid teams and taking the max. This is exponential in the number
of players (n up to 1000), completely infeasible. We need to impose an order that makes the
no-conflict rule equivalent to a monotone condition.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort players by age, breaking ties by score (both ascending). After sorting, a no-conflict team
is exactly a subsequence whose scores are non-decreasing -- this is a weighted Longest
Increasing Subsequence where the "length" is replaced by the sum of scores. dp[i] = best total
score of a valid team whose last (highest-age/score) member is player i. dp[i] = scores[i] +
max(dp[j]) over j < i with scores[j] <= scores[i]. Answer is max dp[i]. O(n^2) time, O(n) space.
*/

import java.util.Arrays;

class BestTeamWithNoConflicts {
    public int bestTeamScore(int[] scores, int[] ages) {
        int n = scores.length;
        int[][] players = new int[n][2];             // [age, score]
        for (int i = 0; i < n; i++) {
            players[i][0] = ages[i];
            players[i][1] = scores[i];
        }
        // sort by age asc, then score asc -> a valid team is now a non-decreasing-score subsequence
        Arrays.sort(players, (a, b) -> a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]);

        int[] dp = new int[n];                       // dp[i] = best team total ending at player i
        int best = 0;
        for (int i = 0; i < n; i++) {
            dp[i] = players[i][1];                   // team of just player i
            for (int j = 0; j < i; j++) {
                // j is older-or-equal in sort order; safe to precede i iff its score is <= i's
                if (players[j][1] <= players[i][1]) {
                    dp[i] = Math.max(dp[i], dp[j] + players[i][1]);
                }
            }
            best = Math.max(best, dp[i]);
        }
        return best;
    }

    public static void main(String[] args) {
        BestTeamWithNoConflicts s = new BestTeamWithNoConflicts();
        System.out.println(s.bestTeamScore(new int[]{1,3,5,10,15}, new int[]{1,2,3,4,5})); // 34
        System.out.println(s.bestTeamScore(new int[]{4,5,6,5}, new int[]{2,1,2,1}));       // 16
        System.out.println(s.bestTeamScore(new int[]{1,2,3,5}, new int[]{8,9,10,1}));      // 6
    }
}

/* COMPLEXITY: Time O(n log n + n^2) = O(n^2), Space O(n).
   TIPS/GOTCHAS: Tie-break by score ascending so equal-age players sort by score; then the
   "scores[j] <= scores[i]" check (<=, not <) correctly allows same-age players to coexist. */
