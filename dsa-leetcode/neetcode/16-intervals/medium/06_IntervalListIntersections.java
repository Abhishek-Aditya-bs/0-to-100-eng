/*
Problem 06: Interval List Intersections  [Intervals | Medium]
LeetCode: 986 - https://leetcode.com/problems/interval-list-intersections/

--- PROBLEM STATEMENT ---
You are given two lists of CLOSED intervals, `firstList` and `secondList`, each
sorted by start and pairwise disjoint within its own list. Return the
intersection of these two interval lists. A closed interval [a,b] (a <= b)
intersects [c,d] when they share at least one point; the intersection is
[max(a,c), min(b,d)] when that is a valid interval.

Constraints:
- 0 <= firstList.length, secondList.length <= 1000
- firstList.length + secondList.length >= 1
- Each list is sorted by start; intervals within a list are disjoint.

Example:
  Input:  firstList = [[0,2],[5,10],[13,23],[24,25]],
          secondList = [[1,5],[8,12],[15,24],[25,26]]
  Output: [[1,2],[5,5],[8,10],[15,23],[24,24],[25,25]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compare every interval in the first list with every interval in the second list;
for each pair compute [max(starts), min(ends)] and keep it if start <= end.
That is O(m*n) pairs. It ignores the sortedness and does lots of useless
comparisons between intervals that can never meet.

--- OPTIMAL (how I'd explain it in an interview) ---
Two-pointer merge. Keep pointers i and j into the two sorted lists. For the
current pair compute lo = max of the two starts and hi = min of the two ends.
If lo <= hi they intersect, so emit [lo,hi]. Then advance the pointer of
whichever interval ENDS first (smaller end), because that interval can't
intersect anything further in the other list. This sweeps both lists once in
O(m+n).
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class IntervalListIntersections {

    public int[][] intervalIntersection(int[][] firstList, int[][] secondList) {
        List<int[]> res = new ArrayList<>();
        int i = 0, j = 0;

        while (i < firstList.length && j < secondList.length) {
            // Overlap is the intersection of the two current intervals.
            int lo = Math.max(firstList[i][0], secondList[j][0]);
            int hi = Math.min(firstList[i][1], secondList[j][1]);
            if (lo <= hi) res.add(new int[]{lo, hi}); // valid intersection

            // Advance the interval that ends first; it cannot match anything later.
            if (firstList[i][1] < secondList[j][1]) i++;
            else j++;
        }
        return res.toArray(new int[res.size()][]);
    }

    public static void main(String[] args) {
        IntervalListIntersections s = new IntervalListIntersections();
        System.out.println(Arrays.deepToString(s.intervalIntersection(
                new int[][]{{0, 2}, {5, 10}, {13, 23}, {24, 25}},
                new int[][]{{1, 5}, {8, 12}, {15, 24}, {25, 26}})));
        // [[1,2],[5,5],[8,10],[15,23],[24,24],[25,25]]
    }
}

/* COMPLEXITY: Time O(m + n), Space O(m + n) for output.
   TIPS/GOTCHAS: Intervals are CLOSED, so single-point overlaps like [5,5] count
   (use lo <= hi). Advance the pointer with the SMALLER end, not the smaller start. */
