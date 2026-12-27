/*
Problem 06: Find the Minimum and Maximum Number of Nodes Between Critical Points  [Linked List | Medium]
LeetCode: 2058 - https://leetcode.com/problems/find-the-minimum-and-maximum-number-of-nodes-between-critical-points/

--- PROBLEM STATEMENT ---
A critical point in a linked list is defined as either a local maxima or a local minima.
A node is a local maxima if its value is strictly greater than BOTH its previous and next
node. A node is a local minima if its value is strictly less than BOTH neighbors. Note a
node can only be a critical point if it has both a previous and a next node. Given the head
of a linked list, return [minDistance, maxDistance] where minDistance is the minimum distance
between ANY two distinct critical points and maxDistance is the maximum distance between any
two distinct critical points. If there are fewer than two critical points, return [-1, -1].

Constraints:
- The number of nodes is in [2, 10^5].
- 1 <= Node.val <= 10^5

Example:
Input:  head = [5,3,1,2,5,1,2]
Output: [1,3]
Explanation: critical points at indices 1 (minima), 4 (maxima), 5 (minima).
min adjacent distance = 5-4 = 1; max = 5-... -> between first(1) and last(5) = 4. (per example = 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach makes a first pass to collect the indices of all critical points into
a list, then does a nested double loop over that list comparing every pair to find the
minimum and maximum distance. Collecting is O(n) but the pairwise comparison is O(k^2)
in the number of critical points, which is wasteful since distances are along a line.

--- OPTIMAL (how I'd explain it in an interview) ---
Maximum distance is always between the FIRST and LAST critical points (they bound the
range). Minimum distance is always between two ADJACENT critical points. So in one pass,
track the previous node's value, the index of the first critical point, the index of the
previous critical point, and the running min of consecutive-gap distances. At the end
maxDistance = lastCritical - firstCritical. O(n) time, O(1) space.
*/

class FindTheMinimumAndMaximumNumberOfNodesBetweenCriticalPoints {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public int[] nodesBetweenCriticalPoints(ListNode head) {
        int firstIdx = -1;   // index of the first critical point seen
        int prevIdx = -1;    // index of the most recent critical point seen
        int minDist = Integer.MAX_VALUE;

        int idx = 1;                 // current node index of `cur` (start at 1: head is index 0)
        ListNode prev = head;        // node before cur
        ListNode cur = head.next;    // candidate critical point (needs prev and next)

        while (cur != null && cur.next != null) {
            boolean isMax = cur.val > prev.val && cur.val > cur.next.val;
            boolean isMin = cur.val < prev.val && cur.val < cur.next.val;

            if (isMax || isMin) {
                if (firstIdx == -1) {
                    firstIdx = idx;          // remember the very first critical point
                } else {
                    // distance to the previous critical point is a candidate for the minimum
                    minDist = Math.min(minDist, idx - prevIdx);
                }
                prevIdx = idx;               // update last-seen critical point
            }
            prev = cur;
            cur = cur.next;
            idx++;
        }

        // Need at least two critical points
        if (firstIdx == prevIdx || firstIdx == -1) {
            return new int[]{-1, -1};
        }
        // max distance spans the first and last critical points
        return new int[]{minDist, prevIdx - firstIdx};
    }

    static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), cur = dummy;
        for (int v : vals) { cur.next = new ListNode(v); cur = cur.next; }
        return dummy.next;
    }

    public static void main(String[] args) {
        FindTheMinimumAndMaximumNumberOfNodesBetweenCriticalPoints sol =
            new FindTheMinimumAndMaximumNumberOfNodesBetweenCriticalPoints();

        int[] r1 = sol.nodesBetweenCriticalPoints(build(new int[]{5, 3, 1, 2, 5, 1, 2}));
        System.out.println("[" + r1[0] + ", " + r1[1] + "]"); // expected [1, 3]

        int[] r2 = sol.nodesBetweenCriticalPoints(build(new int[]{1, 1}));
        System.out.println("[" + r2[0] + ", " + r2[1] + "]"); // expected [-1, -1]
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Comparisons must be STRICT. Max distance is first-to-last critical point,
   min distance is between adjacent critical points - never needs an O(k^2) pairwise scan. */
