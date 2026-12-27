/*
Problem 07: Least Number of Unique Integers after K Removal  [Heap / Priority Queue | Medium]
LeetCode: 1481 - https://leetcode.com/problems/least-number-of-unique-integers-after-k-removals/

--- PROBLEM STATEMENT ---
Given an integer array arr and an integer k, remove EXACTLY k elements from arr. Return the LEAST
number of distinct integers remaining after the removals.
Constraints: 1 <= arr.length <= 10^5; 1 <= arr[i] <= 10^9; 0 <= k <= arr.length.
Example:
  Input:  arr = [4,3,1,1,3,3,2], k = 3
  Output: 2
  Explanation: counts are {1:2, 2:1, 3:3, 4:1}. Remove the value 2 (1 occurrence) and value 4
  (1 occurrence) and one occurrence of 1 -> wait, better: remove 2(1) and 4(1) and 1(but 1 has 2).
  Removing the value 2 and value 4 fully (cost 2) plus removing one more leaves {1,3}. Actually
  remove 4(1) + 2(1) + one 1 leaves 1(x1),3(x3) = 2 distinct. So 2 distinct integers remain.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Count occurrences of each value, then try all subsets of values to remove whose total occurrences are
<= k, and minimize the count of remaining distinct values. Enumerating subsets is exponential in the
number of distinct values — clearly infeasible. We only need the right greedy order, not every subset.

--- OPTIMAL (how I'd explain it in an interview) ---
To remove the MOST distinct integers with a budget of k removals, eliminate the values with the
SMALLEST frequency first — each cheap value wiped out drops the distinct count by one for minimal cost.
Count frequencies, push them into a MIN-heap, and repeatedly pop the smallest frequency: if k covers it,
spend k and remove that value entirely; otherwise stop. The heap size at the end is the answer. This is
O(n log d) where d is the number of distinct values.
*/

import java.util.*;

class LeastNumberOfUniqueIntegersAfterKRemoval {
    public int findLeastNumOfUniqueInts(int[] arr, int k) {
        // Tally frequency of each distinct value.
        Map<Integer, Integer> freq = new HashMap<>();
        for (int x : arr) freq.merge(x, 1, Integer::sum);

        // Min-heap of frequencies: cheapest-to-eliminate values come out first.
        PriorityQueue<Integer> minHeap = new PriorityQueue<>(freq.values());

        // Greedily remove whole low-frequency values while budget allows.
        while (!minHeap.isEmpty() && k >= minHeap.peek()) {
            k -= minHeap.poll();                     // spend removals to wipe out this value entirely
        }
        // Remaining heap entries are distinct values we couldn't fully remove.
        return minHeap.size();
    }

    public static void main(String[] args) {
        LeastNumberOfUniqueIntegersAfterKRemoval sol = new LeastNumberOfUniqueIntegersAfterKRemoval();
        System.out.println(sol.findLeastNumOfUniqueInts(new int[]{5,5,4}, 1));            // 1
        System.out.println(sol.findLeastNumOfUniqueInts(new int[]{4,3,1,1,3,3,2}, 3));    // 2
    }
}

/* COMPLEXITY: Time O(n log d) (d = distinct values), Space O(d).
   TIPS/GOTCHAS: Greedy on SMALLEST frequency first maximizes distinct values removed. Only remove a
   value if k fully covers its count; a partial removal of a value still leaves that value present. */
