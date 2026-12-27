/*
Problem 01: Kth Largest Element In a Stream  [Heap / Priority Queue | Easy]
LeetCode: 703 - https://leetcode.com/problems/kth-largest-element-in-a-stream/

--- PROBLEM STATEMENT ---
Design a class to find the kth largest element in a stream. Note it is the kth
largest element in the SORTED ORDER, not the kth distinct element.

Implement KthLargest:
  - KthLargest(int k, int[] nums): initializes the object with the integer k and
    the stream of integers nums.
  - int add(int val): appends val to the stream and returns the element
    representing the kth largest element in the stream.

Constraints:
  - 1 <= k <= 10^4
  - 0 <= nums.length <= 10^4
  - -10^4 <= nums[i] <= 10^4
  - -10^4 <= val <= 10^4
  - At most 10^4 calls to add. It is guaranteed that there will be at least k
    elements in the array when you search for the kth element.

Example:
  Input:  ["KthLargest","add","add","add","add","add"]
          [[3,[4,5,8,2]],[3],[5],[10],[9],[4]]
  Output: [null, 4, 5, 5, 8, 8]
  (k=3, so we always return the 3rd largest seen so far.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach keeps every number in a list. On each add() I append the value,
sort the whole collection in descending order, and index into position k-1 to read
the kth largest. Sorting on every call costs O(n log n), so m add calls cost
O(m * n log n) overall, which is wasteful because we re-sort everything each time
just to inspect one position. Space is O(n) to hold the stream.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that I never need the full sorted order, only the kth largest.
A min-heap of fixed size k does exactly this: its root (smallest of the k) IS the
kth largest of the whole stream. On add() I push the value, and if the heap exceeds
size k I pop the smallest. After that the heap holds the k largest elements and the
root is the answer. Each add is O(log k), and space is O(k).
*/

import java.util.PriorityQueue;

class KthLargestElementInAStream {

    // Inner class implements the required API; kept separate so main can demo it.
    static class KthLargest {
        private final int k;
        private final PriorityQueue<Integer> minHeap; // holds the k largest seen

        public KthLargest(int k, int[] nums) {
            this.k = k;
            this.minHeap = new PriorityQueue<>(); // natural order = min-heap
            for (int n : nums) add(n);            // reuse add() to build initial state
        }

        public int add(int val) {
            minHeap.offer(val);                   // insert new value: O(log size)
            if (minHeap.size() > k) {
                minHeap.poll();                   // drop smallest so only k remain
            }
            return minHeap.peek();                // root = kth largest of the stream
        }
    }

    public static void main(String[] args) {
        KthLargest kl = new KthLargest(3, new int[]{4, 5, 8, 2});
        System.out.println(kl.add(3));   // 4
        System.out.println(kl.add(5));   // 5
        System.out.println(kl.add(10));  // 5
        System.out.println(kl.add(9));   // 8
        System.out.println(kl.add(4));   // 8
    }
}

/* COMPLEXITY: Time O(log k) per add (O(n log k) to build), Space O(k).
   TIPS/GOTCHAS: kth LARGEST -> use a MIN-heap capped at size k (root is the answer);
   beware duplicates count separately (not distinct), and build via add() to dedupe logic. */
