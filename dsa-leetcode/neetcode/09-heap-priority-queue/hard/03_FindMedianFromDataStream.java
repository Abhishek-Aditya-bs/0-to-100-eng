/*
Problem 03: Find Median From Data Stream  [Heap / Priority Queue | Hard]
LeetCode: 295 - https://leetcode.com/problems/find-median-from-data-stream/

--- PROBLEM STATEMENT ---
The median is the middle value in an ordered integer list. If the list size is even,
the median is the mean of the two middle values.
Implement the MedianFinder class:
  - MedianFinder() initializes the object.
  - void addNum(int num) adds the integer num from the data stream.
  - double findMedian() returns the median of all elements so far.

Key constraints:
  - -10^5 <= num <= 10^5.
  - There will be at least one element before findMedian is called.
  - Up to 5 * 10^4 calls to addNum and findMedian.

Worked example:
  addNum(1); addNum(2); findMedian() -> 1.5; addNum(3); findMedian() -> 2.0

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep all numbers in a list. On addNum just append O(1); on findMedian sort the list
and read the middle element(s), which is O(n log n) per query. Alternatively keep
the list sorted via insertion (O(n) shift per add) and read the middle in O(1).
Either way one of the two operations is linear or worse, too slow for many queries.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain two heaps splitting the data at the median: a max-heap "lo" for the smaller
half and a min-heap "hi" for the larger half. Keep them balanced so their sizes differ
by at most one (lo holds the extra when total is odd). To add: push to lo, move lo's
top to hi, then rebalance by moving hi's top back to lo if hi got bigger. The median
is lo's top when sizes are unequal, otherwise the average of both tops. addNum is
O(log n), findMedian is O(1).
*/

import java.util.Collections;
import java.util.PriorityQueue;

class FindMedianFromDataStream {

    // lo = max-heap holding the smaller half (its top is the largest of that half).
    private final PriorityQueue<Integer> lo = new PriorityQueue<>(Collections.reverseOrder());
    // hi = min-heap holding the larger half (its top is the smallest of that half).
    private final PriorityQueue<Integer> hi = new PriorityQueue<>();

    public FindMedianFromDataStream() { }

    public void addNum(int num) {
        lo.offer(num);          // tentatively add to the lower half
        hi.offer(lo.poll());    // funnel its max into the upper half (keeps order)
        if (hi.size() > lo.size()) {
            lo.offer(hi.poll()); // rebalance so lo holds the extra element when odd
        }
    }

    public double findMedian() {
        if (lo.size() > hi.size()) {
            return lo.peek();                       // odd count: middle sits in lo
        }
        return (lo.peek() + hi.peek()) / 2.0;       // even count: average of tops
    }

    public static void main(String[] args) {
        FindMedianFromDataStream mf = new FindMedianFromDataStream();
        mf.addNum(1);
        mf.addNum(2);
        System.out.println(mf.findMedian()); // 1.5
        mf.addNum(3);
        System.out.println(mf.findMedian()); // 2.0
        mf.addNum(4);
        System.out.println(mf.findMedian()); // 2.5
    }
}

/* COMPLEXITY: Time addNum O(log n), findMedian O(1). Space O(n).
   TIPS/GOTCHAS: The two-poll dance (push to lo, move lo->hi, maybe move hi->lo)
   keeps both balance AND ordering invariants in one shot. Use /2.0 not /2 to avoid
   integer division when averaging. */
