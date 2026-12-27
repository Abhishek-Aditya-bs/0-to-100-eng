/*
Problem 04: Kth Largest Element In An Array  [Heap / Priority Queue | Medium]
LeetCode: 215 - https://leetcode.com/problems/kth-largest-element-in-an-array/

--- PROBLEM STATEMENT ---
Given an integer array nums and an integer k, return the kth largest element in the array. Note this
is the kth largest in sorted ORDER, not the kth distinct element (duplicates count). You should aim
to solve it without fully sorting.
Constraints: 1 <= k <= nums.length <= 10^5; -10^4 <= nums[i] <= 10^4.
Example:
  Input:  nums = [3,2,1,5,6,4], k = 2
  Output: 5
  Explanation: sorted descending is [6,5,4,3,2,1]; the 2nd largest is 5.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort the array in descending order and return the element at index k-1. That's O(n log n) time and
O(1)/O(n) space depending on the sort. Correct and trivial, but it orders the entire array when we
only need a single positional element, which is more work than required.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a MIN-heap of size k holding the k largest elements seen so far. Push each number; whenever
the heap exceeds k, pop the smallest. After the pass, the heap's root (the minimum of the k largest)
IS the kth largest element. This is O(n log k) time and O(k) space. Quickselect (Hoare partition) is
an even better average O(n) approach but degrades to O(n^2) worst case; the heap is the safe pick.
*/

import java.util.PriorityQueue;

class KthLargestElementInAnArray {
    public int findKthLargest(int[] nums, int k) {
        // Min-heap of size k: holds the k largest values; root = smallest of those = kth largest.
        PriorityQueue<Integer> minHeap = new PriorityQueue<>();
        for (int num : nums) {
            minHeap.offer(num);                      // consider this value
            if (minHeap.size() > k) minHeap.poll();  // evict smallest, keep top-k largest
        }
        return minHeap.peek();                       // kth largest overall
    }

    public static void main(String[] args) {
        KthLargestElementInAnArray sol = new KthLargestElementInAnArray();
        System.out.println(sol.findKthLargest(new int[]{3,2,1,5,6,4}, 2));        // 5
        System.out.println(sol.findKthLargest(new int[]{3,2,3,1,2,4,5,5,6}, 4));  // 4
    }
}

/* COMPLEXITY: Time O(n log k), Space O(k).
   TIPS/GOTCHAS: kth LARGEST -> use a MIN-heap of size k (the small/large flip trips people up).
   Duplicates count as separate elements. Quickselect averages O(n) but isn't worst-case safe. */
