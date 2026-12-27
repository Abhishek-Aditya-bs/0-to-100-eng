/*
Problem 25: Solving Questions With Brainpower  [1-D Dynamic Programming | Medium]
LeetCode: 2140 - https://leetcode.com/problems/solving-questions-with-brainpower/

--- PROBLEM STATEMENT ---
You are given a 0-indexed 2D array questions where questions[i] = [points_i, brainpower_i].
Processing the exam in order, at each question you either SOLVE it (gain points_i but must
then SKIP the next brainpower_i questions) or SKIP it (move to the next question, gaining
nothing). Return the maximum points you can earn.
Constraints: 1 <= questions.length <= 10^5, 1 <= points_i, brainpower_i <= 10^5.
Example: questions = [[3,2],[4,3],[4,4],[2,5]]  ->  Output: 5
  (Solve q0 for 3 points then skip q1,q2; solve q3 for 2 -> 3+2 = 5.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Recurse from index i: either skip (recurse i+1) or solve (points_i + recurse i+1+brainpower_i),
taking the max. Without memoization the branching is exponential in the number of questions.
Memoizing on i collapses it to linear, which is essentially the DP below.

--- OPTIMAL (how I'd explain it in an interview) ---
Process from the back so future answers are already computed. dp[i] = max points achievable
from question i onward. Solving i jumps to index i + brainpower_i + 1; let next = that index.
dp[i] = max( points_i + (next < n ? dp[next] : 0),   // solve, then resume after the cooldown
             dp[i+1] );                                // skip this question
Answer is dp[0]. Use long to avoid overflow since up to 1e5 questions of 1e5 points each.
O(n) time, O(n) space.
*/

class SolvingQuestionsWithBrainpower {
    public long mostPoints(int[][] questions) {
        int n = questions.length;
        long[] dp = new long[n + 1];                 // dp[i] = best score from question i..end; dp[n]=0
        for (int i = n - 1; i >= 0; i--) {
            int points = questions[i][0];
            int next = i + questions[i][1] + 1;       // first question reachable after solving i
            long solve = points + (next < n ? dp[next] : 0); // clamp out-of-range to 0
            long skip = dp[i + 1];                    // ignore question i
            dp[i] = Math.max(solve, skip);
        }
        return dp[0];
    }

    public static void main(String[] args) {
        SolvingQuestionsWithBrainpower s = new SolvingQuestionsWithBrainpower();
        System.out.println(s.mostPoints(new int[][]{{3,2},{4,3},{4,4},{2,5}}));          // 5
        System.out.println(s.mostPoints(new int[][]{{1,1},{2,2},{3,3},{4,4},{5,5}}));    // 7
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Iterate backwards so dp[next]/dp[i+1] are ready. next can exceed n-1 (long
   cooldown ends the exam) -> treat as 0. Use long; int overflows at the constraint limits. */
