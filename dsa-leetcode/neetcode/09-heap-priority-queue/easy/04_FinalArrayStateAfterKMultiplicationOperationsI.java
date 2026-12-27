/*
Problem 04: Final Array State After K Multiplication Operations I  [Heap / Priority Queue | Easy]
LeetCode: 3264 - https://leetcode.com/problems/final-array-state-after-k-multiplication-operations-i/

--- PROBLEM STATEMENT ---
You are given an integer array nums, an integer k, and an integer multiplier.
You need to perform k operations on nums. In each operation:
  1. Find the minimum value x in nums.
  2. If there are multiple occurrences of the minimum, select the one that
     appears FIRST (lowest index).
  3. Replace that selected value x with x * multiplier.
Return the integer array denoting the final state of nums after all k operations.

Constraints:
  - 1 <= nums.length <= 100
  - 1 <= nums[i] <= 100
  - 1 <= k <= 10
  - 1 <= multiplier <= 5

Example:
  Input:  nums = [2,1,3,5,6], k = 5, multiplier = 2
  Output: [8,4,6,5,6]
  Explanation: [2,1,..]->op on 1 =>[2,2,3,5,6]; first 2 =>[4,2,3,5,6];
               next 2 =>[4,4,3,5,6]; 3 =>[4,4,6,5,6]; first 4 =>[8,4,6,5,6].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The straightforward approach runs k rounds; in each round I linearly scan the
array tracking both the minimum value and the smallest index where it occurs
(so ties break toward the first occurrence), then multiply that element. Each
scan is O(n) and there are k rounds, so total time is O(k * n). With n <= 100 and
k <= 10 this is trivially fast and is actually a perfectly acceptable solution
here. Space is O(1) beyond the input.

--- OPTIMAL (how I'd explain it in an interview) ---
To pick the smallest element (breaking ties by earliest index) without rescanning,
I use a min-heap of (value, index) pairs ordered by value first, then index. Each
of the k operations polls the heap root (the first minimum), multiplies its value,
and pushes the updated (value*multiplier, index) back. After k ops I read the final
values out of the heap by their stored indices. Each operation is O(log n), giving
O(n + k log n) total. The index tie-break in the comparator is the crucial detail.
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class FinalArrayStateAfterKMultiplicationOperationsI {

    public int[] getFinalState(int[] nums, int k, int multiplier) {
        int n = nums.length;
        // Min-heap of [value, index]: order by value, then by index for ties.
        PriorityQueue<int[]> heap = new PriorityQueue<>(
                (a, b) -> a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]);
        for (int i = 0; i < n; i++) heap.offer(new int[]{nums[i], i});

        // Perform k operations on the current minimum (first occurrence).
        for (int op = 0; op < k; op++) {
            int[] top = heap.poll();                       // smallest value, lowest index
            heap.offer(new int[]{top[0] * multiplier, top[1]});
        }

        // Reconstruct the array from the heap using stored indices.
        int[] result = new int[n];
        for (int[] pair : heap) result[pair[1]] = pair[0];
        return result;
    }

    public static void main(String[] args) {
        FinalArrayStateAfterKMultiplicationOperationsI sol =
                new FinalArrayStateAfterKMultiplicationOperationsI();
        System.out.println(Arrays.toString(sol.getFinalState(new int[]{2, 1, 3, 5, 6}, 5, 2))); // [8,4,6,5,6]
        System.out.println(Arrays.toString(sol.getFinalState(new int[]{1, 2}, 3, 4)));          // [16,8]
    }
}

/* COMPLEXITY: Time O(n + k log n), Space O(n) for the heap.
   TIPS/GOTCHAS: tie-break on INDEX so the FIRST minimum is chosen; store the original
   index in the heap entry so you can rebuild the array in place after the operations. */
