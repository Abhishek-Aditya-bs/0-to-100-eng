/*
Problem 16: Minimum Difficulty of a Job Schedule  [2-D Dynamic Programming | Hard]
LeetCode: 1335 - https://leetcode.com/problems/minimum-difficulty-of-a-job-schedule/

--- PROBLEM STATEMENT ---
You must schedule jobs over d days. Jobs are dependent: to work on job i you must finish
all jobs j < i first (jobs are done in order). On each of the d days you do at least one job.
The difficulty of a day is the maximum difficulty (jobDifficulty value) among the jobs done
that day. The total schedule difficulty is the sum of the daily difficulties. Return the
minimum possible total difficulty, or -1 if there are fewer jobs than days.

Constraints:
- 1 <= jobDifficulty.length <= 300
- 0 <= jobDifficulty[i] <= 1000
- 1 <= d <= 10

Example:
  Input: jobDifficulty = [6,5,4,3,2,1], d = 2
  Output: 7
  (Day 1: jobs [6,5,4,3,2] -> max 6 ; Day 2: job [1] -> max 1 ; total 7.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
We must partition the ordered job array into d contiguous non-empty groups. I'd recursively
try every split point for the current day, recursing on the remaining jobs for the remaining
days, summing each group's max. Number of compositions blows up combinatorially with n and d,
so without memoization it's exponential and too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
DP over (index i, days remaining). dp(i, d) = min difficulty to schedule jobs[i:] in exactly
d days. For the current day pick an ending index j (>= i), the day's cost is max(jobs[i..j]),
then add dp(j+1, d-1). I track a running max as j advances to avoid recomputation. Base cases:
d==1 means the day takes the max of all remaining jobs; if remaining jobs < remaining days,
it's impossible. Time O(n^2 * d), space O(n*d).
*/

class MinimumDifficultyOfAJobSchedule {
    public int minDifficulty(int[] jobDifficulty, int d) {
        int n = jobDifficulty.length;
        if (n < d) return -1; // not enough jobs to give each day at least one

        // dp[i][k] = min difficulty to do jobs[i..n-1] in k days
        int[][] dp = new int[n + 1][d + 1];
        final int INF = Integer.MAX_VALUE / 2;
        for (int[] row : dp) java.util.Arrays.fill(row, INF);
        dp[n][0] = 0; // all jobs done, no days left

        for (int i = n - 1; i >= 0; i--) {
            for (int k = 1; k <= d; k++) {
                int maxToday = 0;
                // day k covers jobs i..j; remaining jobs i..j-? must leave enough for k-1 days
                for (int j = i; j <= n - k; j++) {
                    maxToday = Math.max(maxToday, jobDifficulty[j]); // running max for today
                    if (dp[j + 1][k - 1] < INF) {
                        dp[i][k] = Math.min(dp[i][k], maxToday + dp[j + 1][k - 1]);
                    }
                }
            }
        }
        return dp[0][d];
    }

    public static void main(String[] args) {
        MinimumDifficultyOfAJobSchedule s = new MinimumDifficultyOfAJobSchedule();
        System.out.println(s.minDifficulty(new int[]{6, 5, 4, 3, 2, 1}, 2)); // 7
        System.out.println(s.minDifficulty(new int[]{9, 9, 9}, 4));          // -1
        System.out.println(s.minDifficulty(new int[]{1, 1, 1}, 3));          // 3
    }
}

/* COMPLEXITY: Time O(n^2 * d), Space O(n*d).
   TIPS/GOTCHAS: Return -1 when n < d. The inner loop bound j <= n-k guarantees enough jobs
   remain for the other k-1 days; keep a running max instead of recomputing per split. */
