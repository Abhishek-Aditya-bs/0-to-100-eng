/*
Problem 05: Smallest Range Covering Elements from K Lists  [Sliding Window | Hard]
LeetCode: 632 - https://leetcode.com/problems/smallest-range-covering-elements-from-k-lists/

--- PROBLEM STATEMENT ---
You have k lists of sorted integers in non-decreasing order. Find the smallest range [a, b]
that includes at least one number from each of the k lists. Range [a, b] is smaller than
[c, d] if b - a < d - c, or if b - a == d - c and a < c.
Constraints:
  - nums.length == k, 1 <= k <= 3500
  - 1 <= nums[i].length <= 50
  - -10^5 <= nums[i][j] <= 10^5
  - each nums[i] is sorted in non-decreasing order.
Example:
  Input:  nums = [[4,10,15,24,26],[0,9,12,20],[5,18,22,30]]
  Output: [20,24]
  ([20,24] contains 24 (list0), 20 (list1), 22 (list2) and is the smallest such range)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Merge all numbers (tagging each with its source list) and try every pair of values as a
candidate [a, b], checking whether the interval covers at least one element from each list.
With N total elements there are O(N^2) candidate ranges and each coverage check costs up to
O(N), giving O(N^3). Even the merged-and-sort-then-check variant is needlessly slow.
Space is O(N) for the merged list. This is impractical for large inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Think of it as: pick one element from each list so that max - min is minimized; that gives
the tightest covering range. Use a min-heap holding the current smallest unused element from
each list (k entries), and track the current maximum among those k. The heap's top is the
current minimum, so [min, max] is a valid covering range candidate. Record it if smaller,
then pop the minimum and push the next element from that same list, updating max. Stop when
any list is exhausted (we can no longer cover it). This is essentially a k-way merge / sliding
window over the merged order, running in O(N log k) time.
*/

import java.util.PriorityQueue;

class SmallestRangeCoveringElementsFromKLists {

    public int[] smallestRange(java.util.List<java.util.List<Integer>> nums) {
        int k = nums.size();
        // heap entry: [value, listIndex, indexWithinList]; ordered by value ascending
        PriorityQueue<int[]> minHeap = new PriorityQueue<>((x, y) -> Integer.compare(x[0], y[0]));

        int curMax = Integer.MIN_VALUE;
        // seed the heap with the first element of every list
        for (int i = 0; i < k; i++) {
            int v = nums.get(i).get(0);
            minHeap.offer(new int[]{v, i, 0});
            curMax = Math.max(curMax, v);
        }

        int bestStart = 0, bestEnd = Integer.MAX_VALUE; // smallest range found so far
        while (true) {
            int[] top = minHeap.poll();
            int curMin = top[0], listIdx = top[1], pos = top[2];

            // [curMin, curMax] currently covers one element from each list -> candidate
            if (curMax - curMin < bestEnd - bestStart) {
                bestStart = curMin;
                bestEnd = curMax;
            }

            // advance within the list that produced the minimum
            if (pos + 1 == nums.get(listIdx).size()) {
                break; // this list is exhausted; cannot keep covering it
            }
            int next = nums.get(listIdx).get(pos + 1);
            curMax = Math.max(curMax, next);          // new element may raise the max
            minHeap.offer(new int[]{next, listIdx, pos + 1});
        }

        return new int[]{bestStart, bestEnd};
    }

    public static void main(String[] args) {
        SmallestRangeCoveringElementsFromKLists sol = new SmallestRangeCoveringElementsFromKLists();
        java.util.List<java.util.List<Integer>> nums = java.util.List.of(
                java.util.List.of(4, 10, 15, 24, 26),
                java.util.List.of(0, 9, 12, 20),
                java.util.List.of(5, 18, 22, 30));
        int[] r = sol.smallestRange(nums);
        System.out.println("[" + r[0] + ", " + r[1] + "]"); // [20, 24]
    }
}

/* COMPLEXITY: Time O(N log k) where N is total elements, Space O(k) for the heap.
   TIPS/GOTCHAS: Always track the running max separately; stop the moment any list runs out
   since the range can no longer include an element from it. Tie-break favors smaller start. */
