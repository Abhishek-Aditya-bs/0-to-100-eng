/*
Problem 03: K Closest Points to Origin  [Heap / Priority Queue | Medium]
LeetCode: 973 - https://leetcode.com/problems/k-closest-points-to-origin/

--- PROBLEM STATEMENT ---
Given an array points where points[i] = [xi, yi] and an integer k, return the k points closest to
the origin (0, 0). The distance is the standard Euclidean distance sqrt(x^2 + y^2). The answer may
be returned in any order; it is guaranteed to be unique except for the order.
Constraints: 1 <= k <= points.length <= 10^4; -10^4 <= xi, yi <= 10^4.
Example:
  Input:  points = [[1,3],[-2,2]], k = 1
  Output: [[-2,2]]
  Explanation: dist of [1,3] is sqrt(10) ~ 3.16, dist of [-2,2] is sqrt(8) ~ 2.83. The closer is
  [-2,2], so return it.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compute each point's distance to the origin, sort all n points by that distance, and take the first
k. Sorting dominates at O(n log n) time and O(n) space. It's simple and correct, but we sort the
whole array even though we only need the k smallest, doing more work than necessary when k << n.

--- OPTIMAL (how I'd explain it in an interview) ---
Keep a MAX-heap of size k keyed on squared distance (no sqrt needed since it's monotonic — saves
floating point). Push points one by one; whenever the heap exceeds size k, pop the farthest. After
processing all points, the heap holds exactly the k closest. This is O(n log k) time and O(k) space,
better than full sorting when k is small. (Quickselect gives an average O(n) alternative.)
*/

import java.util.PriorityQueue;

class KClosestPointsToOrigin {
    public int[][] kClosest(int[][] points, int k) {
        // Max-heap by squared distance: the current FARTHEST kept point sits on top to be evicted.
        PriorityQueue<int[]> maxHeap = new PriorityQueue<>(
            (a, b) -> (b[0]*b[0] + b[1]*b[1]) - (a[0]*a[0] + a[1]*a[1]));

        for (int[] p : points) {
            maxHeap.offer(p);                        // add candidate
            if (maxHeap.size() > k) maxHeap.poll();  // drop the farthest, keep best k
        }

        // Heap now contains exactly the k closest points.
        int[][] result = new int[k][2];
        for (int i = 0; i < k; i++) result[i] = maxHeap.poll();
        return result;
    }

    public static void main(String[] args) {
        KClosestPointsToOrigin sol = new KClosestPointsToOrigin();
        int[][] r1 = sol.kClosest(new int[][]{{1,3},{-2,2}}, 1);          // [[-2,2]]
        System.out.println(java.util.Arrays.deepToString(r1));
        int[][] r2 = sol.kClosest(new int[][]{{3,3},{5,-1},{-2,4}}, 2);   // [[3,3],[-2,4]] (any order)
        System.out.println(java.util.Arrays.deepToString(r2));
    }
}

/* COMPLEXITY: Time O(n log k), Space O(k).
   TIPS/GOTCHAS: Compare by SQUARED distance to avoid sqrt and float error. Use a MAX-heap of size k
   (counter-intuitive) so you can evict the worst. x^2+y^2 fits in int here (max 2*10^8). */
