/*
Problem 09: Find Building Where Alice and Bob Can Meet  [Heap / Priority Queue | Hard]
LeetCode: 2940 - https://leetcode.com/problems/find-building-where-alice-and-bob-can-meet/

--- PROBLEM STATEMENT ---
You are given a 0-indexed array heights of positive integers, where heights[i] is the
height of the ith building. A person in building i can move to building j iff i < j
and heights[i] < heights[j]. You are given queries where queries[i] = [a_i, b_i];
Alice is in building a_i and Bob is in building b_i. Return an array ans where ans[i]
is the index of the LEFTMOST building where Alice and Bob can meet on query i, or -1
if they cannot meet.

Key constraints:
  - 1 <= heights.length <= 5 * 10^4, 1 <= heights[i] <= 10^9.
  - 1 <= queries.length <= 5 * 10^4, 0 <= a_i, b_i <= heights.length - 1.

Worked example:
  Input:  heights = [6,4,8,5,2,7], queries = [[0,1],[0,3],[2,4],[3,4],[2,2]]
  Output: [2,5,-1,5,2]
  Explanation (query [0,3]): need leftmost j>3 with heights[j] > max(6,5)=6 ->
  building 5 (height 7).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each query, let l=min(a,b), r=max(a,b). If l==r or heights[l]<heights[r] the
answer is r. Otherwise scan from r+1 to the end looking for the first index j with
heights[j] > heights[l]. Worst case each scan is O(n), so all queries cost O(q*n) ~
2.5*10^9, which is too slow for the upper limits.

--- OPTIMAL (how I'd explain it in an interview) ---
Handle the hard queries OFFLINE with a min-heap. For a query reducing to "find the
leftmost j > r with heights[j] > h" (h = heights[l]), bucket the query under index r.
Sweep buildings from right boundary leftward... but more cleanly: sweep i from 0 to
n-1; before processing position i, any pending query whose required threshold is now
exceeded by heights[i] can be answered. Concretely, store pending queries in a
min-heap keyed by their height threshold; group queries by their right index r, and
as i passes r+1, r+2, ..., pop every heap entry whose threshold < heights[i] and
assign answer = i (leftmost wins because we sweep left to right). O((n+q) log q).
*/

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

class FindBuildingWhereAliceAndBobCanMeet {

    public int[] leftmostBuildingQueries(int[] heights, int[][] queries) {
        int n = heights.length, q = queries.length;
        int[] ans = new int[q];

        // Bucket hard queries by the index just AFTER which we must start searching.
        // pending[r] holds queries that need the first j > r with heights[j] > threshold.
        List<List<int[]>> pending = new ArrayList<>();
        for (int i = 0; i < n; i++) pending.add(new ArrayList<>());

        for (int i = 0; i < q; i++) {
            int a = queries[i][0], b = queries[i][1];
            int l = Math.min(a, b), r = Math.max(a, b);

            if (l == r || heights[l] < heights[r]) {
                // Same building, or Alice's spot is shorter -> they meet at r directly.
                ans[i] = r;
            } else {
                // Need leftmost j > r with heights[j] > heights[l]. Defer it.
                // Store {requiredThreshold, queryIndex}; activated when sweep passes r.
                ans[i] = -1; // default if never satisfied
                pending.get(r).add(new int[]{heights[l], i});
            }
        }

        // Min-heap keyed by required height threshold; a query is answerable as soon
        // as we reach a building taller than its threshold.
        PriorityQueue<int[]> minHeap = new PriorityQueue<>((x, y) -> x[0] - y[0]);

        // Sweep left to right; building i can answer any active query whose threshold
        // it exceeds, and because i increases, the FIRST such i is the leftmost.
        for (int i = 0; i < n; i++) {
            // Resolve every pending query whose threshold is beaten by heights[i].
            while (!minHeap.isEmpty() && minHeap.peek()[0] < heights[i]) {
                int[] qq = minHeap.poll();
                ans[qq[1]] = i; // leftmost valid building
            }
            // Activate queries anchored at r = i: they may be answered from i+1 onward.
            for (int[] qq : pending.get(i)) {
                minHeap.offer(qq);
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        FindBuildingWhereAliceAndBobCanMeet sol = new FindBuildingWhereAliceAndBobCanMeet();
        int[] h1 = {6, 4, 8, 5, 2, 7};
        int[][] q1 = {{0, 1}, {0, 3}, {2, 4}, {3, 4}, {2, 2}};
        System.out.println(java.util.Arrays.toString(sol.leftmostBuildingQueries(h1, q1)));
        // [2, 5, -1, 5, 2]

        int[] h2 = {5, 3, 8, 2, 6, 1, 4, 6};
        int[][] q2 = {{0, 7}, {3, 5}, {5, 2}, {3, 0}, {1, 6}};
        System.out.println(java.util.Arrays.toString(sol.leftmostBuildingQueries(h2, q2)));
        // [7, 6, -1, 4, 6]
    }
}

/* COMPLEXITY: Time O((n + q) log q), Space O(n + q).
   TIPS/GOTCHAS: Normalize each query to l=min,r=max. Easy case (l==r or shorter Alice)
   answers r immediately. For hard cases, anchor the deferred query at index r and only
   begin matching from i = r+1, so the first taller building found is the LEFTMOST. */
