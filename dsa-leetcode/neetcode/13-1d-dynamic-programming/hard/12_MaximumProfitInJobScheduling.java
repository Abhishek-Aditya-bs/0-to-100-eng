/*
Problem 12: Maximum Profit in Job Scheduling  [1-D Dynamic Programming | Hard]
LeetCode: 1235 - https://leetcode.com/problems/maximum-profit-in-job-scheduling/

--- PROBLEM STATEMENT ---
We have n jobs, where every job is scheduled to start at startTime[i], finish at endTime[i]
and earns profit[i]. You're given three arrays of the same length. Return the maximum profit
you can earn such that no two chosen jobs OVERLAP in time. If a job ends at time X, another
job that starts exactly at X (X >= the previous end) is allowed.

Constraints:
  - 1 <= startTime.length == endTime.length == profit.length <= 5 * 10^4
  - 1 <= startTime[i] < endTime[i] <= 10^9
  - 1 <= profit[i] <= 10^4

Example:
  Input:  startTime = [1,2,3,3], endTime = [3,4,5,6], profit = [50,10,40,70]
  Output: 120
  Explanation: choose jobs 1 and 4 -> profit 50 + 70 = 120 (they don't overlap: end 3 <= start 3).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each job decide include or exclude. If we sort by start time, at each job we either skip it
or take it and recurse to the next job whose start time is >= this job's end time. Without
memoization this branches into 2^n possibilities, which is exponential and infeasible for
n up to 50000. We could memoize by index, but we still need an efficient way to find the next
compatible job.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort jobs by END time. Process jobs in that order; maintain a running "best profit achievable
by some end time" via a sorted map keyed on end time, where the value is the max profit using
any subset of jobs ending at or before that time. For the current job, binary-search the map
(floorEntry) for the largest end time <= this job's start time to get the best compatible
prior profit, add this job's profit, and if that beats the current running best, record it at
this job's end time. The answer is the last (largest) value in the map. This is O(n log n).
*/

import java.util.Arrays;
import java.util.TreeMap;

class MaximumProfitInJobScheduling {

    public int jobScheduling(int[] startTime, int[] endTime, int[] profit) {
        int n = startTime.length;

        // Pack into [start, end, profit] and sort by end time.
        int[][] jobs = new int[n][3];
        for (int i = 0; i < n; i++) jobs[i] = new int[]{startTime[i], endTime[i], profit[i]};
        Arrays.sort(jobs, (a, b) -> a[1] - b[1]);

        // dp maps endTime -> max profit using jobs that finish at or before that endTime.
        TreeMap<Integer, Integer> dp = new TreeMap<>();
        dp.put(0, 0); // base case: zero time, zero profit

        for (int[] job : jobs) {
            int start = job[0], end = job[1], p = job[2];
            // Best profit from jobs finishing at or before this job's start time.
            int prior = dp.floorEntry(start).getValue();
            int candidate = prior + p;
            // Only record if it improves the best profit seen so far (lastEntry holds current max).
            if (candidate > dp.lastEntry().getValue()) {
                dp.put(end, candidate);
            }
        }
        return dp.lastEntry().getValue();
    }

    public static void main(String[] args) {
        MaximumProfitInJobScheduling s = new MaximumProfitInJobScheduling();
        System.out.println(s.jobScheduling(new int[]{1, 2, 3, 3}, new int[]{3, 4, 5, 6}, new int[]{50, 10, 40, 70})); // 120
        System.out.println(s.jobScheduling(new int[]{1, 2, 3, 4, 6}, new int[]{3, 5, 10, 6, 9}, new int[]{20, 20, 100, 70, 60})); // 150
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Sort by END time so the TreeMap's lastEntry always holds the global max so far.
   floorEntry(start) (not lowerEntry) correctly allows a job to start exactly when another ends. */
