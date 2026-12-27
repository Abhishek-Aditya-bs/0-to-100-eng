/*
Problem 03: Data Stream as Disjoint Intervals  [Intervals | Hard]
LeetCode: 352 - https://leetcode.com/problems/data-stream-as-disjoint-intervals/

--- PROBLEM STATEMENT ---
Given a data stream of non-negative integers a1, a2, ..., summarize the numbers seen so
far as a list of DISJOINT intervals. Implement the SummaryRanges class:
  - SummaryRanges()            initializes the object.
  - void addNum(int value)     adds the integer value to the stream.
  - int[][] getIntervals()     returns a summary of the integers seen so far as a sorted
                               list of disjoint intervals [start, end].

Constraints: 0 <= value <= 1e4; at most 3*1e4 calls total to addNum and getIntervals;
at most 1e2 calls to getIntervals if it is more than 1e4 calls to addNum (typical).

Example:
  addNum(1)  -> getIntervals() = [[1,1]]
  addNum(3)  -> getIntervals() = [[1,1],[3,3]]
  addNum(7)  -> getIntervals() = [[1,1],[3,3],[7,7]]
  addNum(2)  -> getIntervals() = [[1,3],[7,7]]   (2 merges 1 and 3)
  addNum(6)  -> getIntervals() = [[1,3],[6,7]]   (6 merges with 7)

--- BRUTE FORCE (approach only, NO code) ---
Keep a HashSet of all numbers seen. On getIntervals(), copy the set into a sorted array
and walk it, grouping consecutive integers into intervals. addNum is O(1) but
getIntervals is O(k log k) where k is the count of distinct numbers, repeated work every
call. Space O(k). Fine for few queries but recomputes intervals from scratch each time.

--- OPTIMAL (how I'd explain it in an interview) ---
Maintain a TreeMap from interval start to interval end, always keeping intervals
disjoint and merged. On addNum(v): if v is already inside an existing interval, do
nothing. Otherwise find the floor interval (start <= v) and the ceiling interval
(start >= v); decide whether v extends the left interval (v == leftEnd+1), connects to
the right interval (v == rightStart-1), bridges and merges both, or stands alone as
[v,v]. getIntervals() just iterates the TreeMap entries in sorted order. Each addNum is
O(log k) and getIntervals is O(k).
*/

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

class DataStreamAsDisjointIntervals {

    // TreeMap: interval start -> interval end. Always disjoint & sorted by start.
    private final TreeMap<Integer, Integer> intervals;

    public DataStreamAsDisjointIntervals() {
        intervals = new TreeMap<>();
    }

    public void addNum(int value) {
        // floor: greatest start <= value; ceiling: smallest start >= value.
        Integer lo = intervals.floorKey(value);
        Integer hi = intervals.ceilingKey(value);

        // Case 0: value already covered by the floor interval -> nothing to do.
        if (lo != null && intervals.get(lo) >= value) {
            return;
        }

        // Does value touch the interval on its left? (left end + 1 == value)
        boolean touchLeft = lo != null && intervals.get(lo) + 1 == value;
        // Does value touch the interval on its right? (right start - 1 == value)
        boolean touchRight = hi != null && hi - 1 == value;

        if (touchLeft && touchRight) {
            // Bridge: merge left [lo..] and right [hi..] into one interval.
            intervals.put(lo, intervals.get(hi)); // extend left's end to right's end
            intervals.remove(hi);                 // drop the now-absorbed right interval
        } else if (touchLeft) {
            // Extend the left interval's end by one to include value.
            intervals.put(lo, value);
        } else if (touchRight) {
            // Prepend value to the right interval: new start = value, same end.
            intervals.put(value, intervals.get(hi));
            intervals.remove(hi);
        } else {
            // Isolated number -> its own interval [value, value].
            intervals.put(value, value);
        }
    }

    public int[][] getIntervals() {
        List<int[]> out = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : intervals.entrySet()) {
            out.add(new int[]{e.getKey(), e.getValue()});
        }
        return out.toArray(new int[0][]);
    }

    public static void main(String[] args) {
        DataStreamAsDisjointIntervals sr = new DataStreamAsDisjointIntervals();
        sr.addNum(1); print(sr.getIntervals()); // [[1,1]]
        sr.addNum(3); print(sr.getIntervals()); // [[1,1],[3,3]]
        sr.addNum(7); print(sr.getIntervals()); // [[1,1],[3,3],[7,7]]
        sr.addNum(2); print(sr.getIntervals()); // [[1,3],[7,7]]
        sr.addNum(6); print(sr.getIntervals()); // [[1,3],[6,7]]
    }

    private static void print(int[][] iv) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < iv.length; i++) {
            sb.append("[").append(iv[i][0]).append(",").append(iv[i][1]).append("]");
            if (i < iv.length - 1) sb.append(",");
        }
        System.out.println(sb.append("]"));
    }
}

/* COMPLEXITY: addNum O(log k), getIntervals O(k), Space O(k) where k = distinct intervals.
   TIPS/GOTCHAS: Handle the four touch cases carefully; the "bridge" case (touches both
   neighbors) must merge AND delete the right interval. Always check the floor interval's
   end before anything else to skip duplicates already inside an interval. */
