/*
Problem 19: Moving Average from Data Stream  [Arrays & Hashing | Easy]
LeetCode: 346 - https://leetcode.com/problems/moving-average-from-data-stream/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a data structure that calculates the moving average of all integers in a
sliding window of a given size as values are streamed in one at a time.

Implement the MovingAverage class:
  - MovingAverage(int size)  initializes the object with the window size.
  - double next(int val)     adds val to the stream and returns the moving average
                             of the last `size` values (or fewer if not enough yet).

Constraints:
  - 1 <= size <= 1000
  - -10^5 <= val <= 10^5
  - At most 10^4 calls to next.

Example:
  Input:  ["MovingAverage","next","next","next","next"]  [[3],[1],[10],[3],[5]]
  Output: [null, 1.0, 5.5, 4.66667, 6.0]
  Explanation:
    next(1)  -> window [1]        -> 1/1     = 1.0
    next(10) -> window [1,10]     -> 11/2    = 5.5
    next(3)  -> window [1,10,3]   -> 14/3    = 4.66667
    next(5)  -> window [10,3,5]   -> 18/3    = 6.0  (1 evicted, window full)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I'd store every value ever seen in a list. On each next() call, I'd take the last
`size` elements (or all of them if fewer exist), loop over them summing as I go,
then divide by the count. This re-scans up to `size` elements on every call, so each
next() is O(size) time and storing the full stream is O(n) space, which is wasteful
because we recompute a sum we mostly already knew.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that we only need the last `size` values and a running sum. I keep
a fixed-capacity queue and a running sum. On next(), I add the new value to the sum and
enqueue it; if the queue now exceeds `size`, I dequeue the oldest value and subtract it
from the sum. The answer is simply sum / current-queue-size. This makes each next() an
O(1) amortized operation with O(size) space, since each element is enqueued and dequeued
at most once.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class MovingAverageFromDataStream {

    private final Deque<Integer> window; // holds the last `size` values in arrival order
    private final int size;              // max number of values kept in the window
    private double sum;                  // running sum of values currently in the window

    // Initialize with the sliding-window size.
    public MovingAverageFromDataStream(int size) {
        this.window = new ArrayDeque<>();
        this.size = size;
        this.sum = 0.0;
    }

    public double next(int val) {
        window.addLast(val); // push the newest value to the back of the window
        sum += val;          // keep the running sum in sync with the window

        // If we exceeded the window capacity, evict the oldest value (front).
        if (window.size() > size) {
            sum -= window.removeFirst(); // subtract the evicted value from the sum
        }

        // Average over however many values are actually in the window right now.
        return sum / window.size();
    }

    public static void main(String[] args) {
        MovingAverageFromDataStream m = new MovingAverageFromDataStream(3);
        System.out.println(m.next(1));  // 1.0
        System.out.println(m.next(10)); // 5.5
        System.out.println(m.next(3));  // 4.666666666666667
        System.out.println(m.next(5));  // 6.0
    }
}

/* COMPLEXITY: Time O(1) per next() call, Space O(size).  TIPS/GOTCHAS: Keep a running
   sum instead of re-summing; cast to double (or use a double sum) so integer division
   doesn't truncate the average. */
