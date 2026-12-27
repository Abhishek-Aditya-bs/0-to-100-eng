/*
Problem 02: Minimum Interval to Include Each Query  [Intervals | Hard]
LeetCode: 1851 - https://leetcode.com/problems/minimum-interval-to-include-each-query/

--- PROBLEM STATEMENT ---
Given a 2D array intervals where intervals[i] = [left_i, right_i] (inclusive), the SIZE
of an interval is right_i - left_i + 1. Given an array queries, the answer to query[j]
is the size of the SMALLEST interval such that left_i <= queries[j] <= right_i. If no
interval contains the query, the answer is -1. Return answers in query order.

Constraints: 1 <= intervals.length, queries.length <= 1e5; 1 <= left_i <= right_i <= 1e7;
1 <= queries[j] <= 1e7.

Example:
  Input:  intervals = [[1,4],[2,4],[3,6],[4,4]], queries = [2,3,4,5]
  Output: [3,3,1,4]
  (q=2 -> [2,4] size 3; q=3 -> [2,4] size 3; q=4 -> [4,4] size 1; q=5 -> [3,6] size 4)

--- BRUTE FORCE (approach only, NO code) ---
For each query, scan every interval; if left <= query <= right, track the minimum size
seen, else -1. This is O(m * n) with m queries and n intervals -> up to 1e10 operations,
far too slow for the constraints. Space is O(1) beyond the output. Simple to state but
times out.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort intervals by left ascending and sort queries ascending (remembering original
indices). Sweep queries left to right; for each query, push every interval whose left
<= query into a min-heap keyed by interval size, storing (size, right). Before reading
the answer, pop all heap entries whose right < query (they no longer cover it). The heap
top, if any, is the smallest covering interval; record its size, else -1. Each interval
is pushed/popped once, giving near-linearithmic time.
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class MinimumIntervalToIncludeEachQuery {

    public int[] minInterval(int[][] intervals, int[] queries) {
        int m = queries.length;
        // Sort intervals by left endpoint ascending.
        Arrays.sort(intervals, (a, b) -> Integer.compare(a[0], b[0]));

        // Pair each query with its original index, then sort by query value.
        Integer[] order = new Integer[m];
        for (int i = 0; i < m; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Integer.compare(queries[a], queries[b]));

        int[] ans = new int[m];
        // Min-heap keyed by interval size; entry = {size, right}.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> Integer.compare(a[0], b[0]));

        int idx = 0; // pointer into sorted intervals
        for (int qi : order) {
            int q = queries[qi];
            // Add all intervals that start at or before this query.
            while (idx < intervals.length && intervals[idx][0] <= q) {
                int left = intervals[idx][0], right = intervals[idx][1];
                pq.add(new int[]{right - left + 1, right});
                idx++;
            }
            // Discard intervals whose right end is before the query (no longer cover it).
            while (!pq.isEmpty() && pq.peek()[1] < q) {
                pq.poll();
            }
            // Smallest covering interval is the heap top, else -1.
            ans[qi] = pq.isEmpty() ? -1 : pq.peek()[0];
        }
        return ans;
    }

    public static void main(String[] args) {
        MinimumIntervalToIncludeEachQuery s = new MinimumIntervalToIncludeEachQuery();
        System.out.println(Arrays.toString(
                s.minInterval(new int[][]{{1,4},{2,4},{3,6},{4,4}}, new int[]{2,3,4,5}))); // [3,3,1,4]
        System.out.println(Arrays.toString(
                s.minInterval(new int[][]{{2,3},{2,5},{1,8},{20,25}}, new int[]{2,19,5,22}))); // [2,-1,4,6]
    }
}

/* COMPLEXITY: Time O(n log n + m log m + (n+m) log n), Space O(n + m).
   TIPS/GOTCHAS: Process queries in sorted order but write answers back to original
   indices. Because we sweep with increasing query values, an interval popped for being
   too small (right < q) will never become valid again, so popping is safe. */
