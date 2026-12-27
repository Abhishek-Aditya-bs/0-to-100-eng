/*
Problem 02: Campus Bikes  [Heap / Priority Queue | Medium]
LeetCode: 1057 - https://leetcode.com/problems/campus-bikes/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
On a campus (X-Y plane) there are n workers and m bikes, with n <= m. workers[i] = [xi, yi] and
bikes[j] = [xj, yj]; all positions are unique. Assign one bike to each worker by repeatedly picking
the (worker, bike) pair with the SMALLEST Manhattan distance |x1-x2| + |y1-y2|; ties broken by
smallest worker index, then smallest bike index. Repeat until every worker has a bike. Return an
array answer where answer[i] is the index of the bike assigned to worker i.
Constraints: 1 <= n <= m <= 1000; 0 <= xi, yi < 1000. Manhattan distance is in [0, 1998].
Example:
  Input:  workers = [[0,0],[2,1]], bikes = [[1,2],[3,3]]
  Output: [1,0]
  Explanation: worker 1 <-> bike 0 is the closest pair (dist 3), assign it; worker 0 then takes
  the remaining bike 1.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan all remaining worker-bike pairs, find the globally minimum-distance pair under the
tie-break rules, assign it, and remove that worker and bike. Each round scans up to n*m pairs and we
do n rounds, giving O(n^2 * m) time — too slow when n, m reach 1000 (10^9 work). It works but does
the same scan over and over.

--- OPTIMAL (how I'd explain it in an interview) ---
Generate all n*m candidate pairs once, each as (distance, workerIndex, bikeIndex). Because the
tie-break is exactly distance, then worker, then bike, push them into a min-heap with that ordering
(or bucket-sort by distance since distance is bounded by ~2000). Pop pairs in order; assign a pair
only if both the worker is still unassigned and the bike is still free, marking them used. Each pair
is processed once, so it's O(n*m log(n*m)) with a heap, or O(n*m) with buckets — well within limits.
*/

import java.util.PriorityQueue;

class CampusBikes {
    public int[] assignBikes(int[][] workers, int[][] bikes) {
        int n = workers.length, m = bikes.length;
        // Heap ordered by (distance, workerIdx, bikeIdx) — matches the exact tie-break rules.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> {
            if (a[0] != b[0]) return a[0] - b[0];    // smaller Manhattan distance first
            if (a[1] != b[1]) return a[1] - b[1];    // then smaller worker index
            return a[2] - b[2];                      // then smaller bike index
        });

        // Build all worker-bike pairs once.
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                int dist = Math.abs(workers[i][0] - bikes[j][0])
                         + Math.abs(workers[i][1] - bikes[j][1]);
                pq.offer(new int[]{dist, i, j});
            }
        }

        int[] answer = new int[n];
        java.util.Arrays.fill(answer, -1);           // -1 means worker not yet assigned
        boolean[] bikeUsed = new boolean[m];
        int assigned = 0;

        // Pop best pairs; take one only if both worker and bike are still available.
        while (assigned < n) {
            int[] cur = pq.poll();
            int w = cur[1], b = cur[2];
            if (answer[w] == -1 && !bikeUsed[b]) {   // valid greedy assignment
                answer[w] = b;
                bikeUsed[b] = true;
                assigned++;
            }
        }
        return answer;
    }

    public static void main(String[] args) {
        CampusBikes sol = new CampusBikes();
        // Expected [1, 0]
        System.out.println(java.util.Arrays.toString(
            sol.assignBikes(new int[][]{{0,0},{2,1}}, new int[][]{{1,2},{3,3}})));
        // Expected [0, 2, 1]
        System.out.println(java.util.Arrays.toString(
            sol.assignBikes(new int[][]{{0,0},{1,1},{2,0}}, new int[][]{{1,0},{2,2},{2,1}})));
    }
}

/* COMPLEXITY: Time O(n*m log(n*m)), Space O(n*m) for the heap.
   TIPS/GOTCHAS: The heap comparator must mirror the tie-break (dist, worker, bike) exactly. Skip
   popped pairs whose worker or bike is already taken. Bucket sort by distance (bounded ~2000) gives
   an O(n*m) alternative. */
