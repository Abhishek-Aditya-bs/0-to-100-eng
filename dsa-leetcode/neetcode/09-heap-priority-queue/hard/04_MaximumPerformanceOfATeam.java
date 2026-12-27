/*
Problem 04: Maximum Performance of a Team  [Heap / Priority Queue | Hard]
LeetCode: 1383 - https://leetcode.com/problems/maximum-performance-of-a-team/

--- PROBLEM STATEMENT ---
You are given two integers n and k, and two integer arrays speed and efficiency,
both of length n. There are n engineers; engineer i has speed[i] and efficiency[i].
Choose at most k of the n engineers to form a team. The performance of a team is
the sum of the team members' speeds multiplied by the minimum efficiency among them.
Return the maximum performance. Since the answer may be large, return it modulo
10^9 + 7.

Key constraints:
  - 1 <= n <= 10^5, 1 <= k <= n.
  - 1 <= speed[i] <= 10^5, 1 <= efficiency[i] <= 10^8.

Worked example:
  Input:  n=6, speed=[2,10,3,1,5,8], efficiency=[5,4,3,9,7,2], k=2
  Output: 60
  Explanation: pick engineers 2 and 5 (0-indexed): speeds 10+5=15, min efficiency
  min(4,7)=4, performance = 15*4 = 60.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Try every subset of size up to k, compute sum-of-speeds times the subset's minimum
efficiency, and take the maximum. The number of subsets is exponential (sum of
C(n, j) for j up to k), which is far too large for n = 10^5. Even fixing the team
size, enumerating subsets is intractable.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort engineers by efficiency descending. Iterate in that order, treating the current
engineer's efficiency as the team's minimum (since everyone before has >= efficiency).
Maintain a min-heap of the speeds of the chosen engineers and a running speedSum.
Add the current speed; if the heap exceeds k members, pop the smallest speed to keep
the best k speeds. At each step the candidate answer is speedSum * currentEfficiency.
Take the running max. This works because once efficiency is fixed as the floor, we
want the largest possible speed sum. O(n log n).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class MaximumPerformanceOfATeam {

    public int maxPerformance(int n, int[] speed, int[] efficiency, int k) {
        final int MOD = 1_000_000_007;

        // Pair up (efficiency, speed) and sort by efficiency descending.
        int[][] engineers = new int[n][2];
        for (int i = 0; i < n; i++) {
            engineers[i][0] = efficiency[i];
            engineers[i][1] = speed[i];
        }
        Arrays.sort(engineers, (a, b) -> b[0] - a[0]);

        // Min-heap of chosen speeds so we can evict the slowest when over k.
        PriorityQueue<Integer> minHeap = new PriorityQueue<>();
        long speedSum = 0;
        long best = 0;

        for (int[] eng : engineers) {
            int eff = eng[0], spd = eng[1];

            // Current eff is the smallest among all chosen so far (sorted desc),
            // so it is the team's minimum efficiency if we include this engineer.
            minHeap.offer(spd);
            speedSum += spd;

            // Keep at most k members; drop the slowest to maximize the speed sum.
            if (minHeap.size() > k) {
                speedSum -= minHeap.poll();
            }

            // Candidate performance with eff as the floor efficiency.
            best = Math.max(best, speedSum * eff);
        }

        return (int) (best % MOD);
    }

    public static void main(String[] args) {
        MaximumPerformanceOfATeam sol = new MaximumPerformanceOfATeam();
        System.out.println(sol.maxPerformance(6,
                new int[]{2, 10, 3, 1, 5, 8},
                new int[]{5, 4, 3, 9, 7, 2}, 2)); // 60
        System.out.println(sol.maxPerformance(6,
                new int[]{2, 10, 3, 1, 5, 8},
                new int[]{5, 4, 3, 9, 7, 2}, 3)); // 68
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Apply the modulo only at the END - taking it earlier breaks the
   running max comparison. Use long for speedSum*eff (up to ~10^5 * 10^5 * 10^8). */
