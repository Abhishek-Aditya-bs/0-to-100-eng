/*
Problem 06: Minimum Cost to Hire K Workers  [Heap / Priority Queue | Hard]
LeetCode: 857 - https://leetcode.com/problems/minimum-cost-to-hire-k-workers/

--- PROBLEM STATEMENT ---
There are n workers. The ith worker has quality[i] and a minimum wage expectation
wage[i]. We want to hire exactly k workers to form a paid group. When hiring, every
worker in the group must be paid according to two rules:
  1. Every worker is paid in proportion to their quality relative to other workers
     in the group.
  2. Every worker must be paid at least their minimum wage expectation.
Return the least amount of money needed to form a paid group satisfying these
conditions. Answers within 1e-5 of the correct answer are accepted.

Key constraints:
  - n == quality.length == wage.length, 1 <= k <= n <= 10^4.
  - 1 <= quality[i], wage[i] <= 10^4.

Worked example:
  Input:  quality=[10,20,5], wage=[70,50,30], k=2
  Output: 105.00000
  Explanation: hire workers 0 and 2. Ratio set by worker 0: 70/10=7 per quality.
  Pay = 7*(10+5) = 105, and worker 2 gets 7*5=35 >= 30 (their min). Worker 1's
  ratio 50/20=2.5 would underpay others, so 7 is required -> 105 is minimal.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every worker, treat their wage/quality ratio as the group's pay rate (the group
rate must equal the max ratio among chosen workers). Given a fixed rate r, each
worker's pay is r*quality. To minimize total cost we'd want the k smallest qualities
among workers whose required ratio <= r. Doing this naively per worker means sorting
or scanning all others each time: O(n^2) or O(n^2 log n), too slow for n=10^4 at the
edge and not the intended clean solution.

--- OPTIMAL (how I'd explain it in an interview) ---
The group's pay rate is the MAX wage/quality ratio among its members. Sort workers by
ratio ascending; iterate so the current worker's ratio is the rate applied to the
whole group. Among everyone seen so far (all with ratio <= current), we want the k
with smallest total quality, since cost = rate * sumOfQualities. Maintain a max-heap
of qualities and a running qualitySum; when the heap exceeds k, pop the largest
quality. Once we have exactly k workers, cost candidate = currentRatio * qualitySum;
take the minimum over all valid steps. O(n log n).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class MinimumCostToHireKWorkers {

    public double mincostToHireWorkers(int[] quality, int[] wage, int k) {
        int n = quality.length;

        // Each worker: {wage/quality ratio, quality}. Sort by ratio ascending so the
        // current worker defines the (largest, hence binding) pay rate for the group.
        double[][] workers = new double[n][2];
        for (int i = 0; i < n; i++) {
            workers[i][0] = (double) wage[i] / quality[i];
            workers[i][1] = quality[i];
        }
        Arrays.sort(workers, (a, b) -> Double.compare(a[0], b[0]));

        // Max-heap of qualities so we can evict the highest-quality worker (most
        // expensive at a fixed rate) when the group grows beyond k.
        PriorityQueue<Double> maxHeap = new PriorityQueue<>((a, b) -> Double.compare(b, a));
        double qualitySum = 0;
        double minCost = Double.MAX_VALUE;

        for (double[] w : workers) {
            double ratio = w[0], q = w[1];
            maxHeap.offer(q);
            qualitySum += q;

            // Keep only the k smallest-quality workers for the cheapest group.
            if (maxHeap.size() > k) {
                qualitySum -= maxHeap.poll();
            }

            // When we have exactly k, this ratio (the max in the group) sets pay.
            if (maxHeap.size() == k) {
                minCost = Math.min(minCost, ratio * qualitySum);
            }
        }
        return minCost;
    }

    public static void main(String[] args) {
        MinimumCostToHireKWorkers sol = new MinimumCostToHireKWorkers();
        System.out.println(sol.mincostToHireWorkers(
                new int[]{10, 20, 5}, new int[]{70, 50, 30}, 2));        // 105.0
        System.out.println(sol.mincostToHireWorkers(
                new int[]{3, 1, 10, 10, 1}, new int[]{4, 8, 2, 2, 7}, 3)); // 30.66667
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Cost = max-ratio-in-group * sum-of-qualities; that's why we sort by
   ratio and minimize quality sum. Use doubles for the ratio comparator and accept
   answers within 1e-5. */
