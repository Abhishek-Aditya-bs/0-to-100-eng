/*
Problem 04: Employee Free Time  [Intervals | Hard]
LeetCode: 759 - https://leetcode.com/problems/employee-free-time/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
We are given a list schedule of employees, where each employee is a list of non-overlapping
Intervals, sorted by start. Each Interval has a start and end (integers). Return the list
of finite, non-zero-length COMMON FREE TIME intervals for ALL employees, also sorted by
start. (Free time is the gaps where every employee is free.) Intervals like [5,5] (zero
length) are not included. The intervals of each employee are non-overlapping and sorted.

Constraints: 1 <= schedule.length, schedule[i].length <= 50; 0 <= start < end <= 1e8.

Example:
  Input:  schedule = [[[1,2],[5,6]],[[1,3]],[[4,10]]]
  Output: [[3,4]]
  (All employees are busy somewhere across [1,3] and [4,10]; the only common free gap is
   [3,4]. There is no free time before 1 or after 10 since those are infinite/unbounded.)

--- BRUTE FORCE (approach only, NO code) ---
Build a boolean/time-coverage structure over the whole range and mark every minute (or
unit) covered by any employee's interval, then scan for uncovered gaps between the global
min start and max end. With coordinates up to 1e8 this is infeasible to mark per unit;
even compressing, the naive "flatten then check each gap against all intervals" is
O(N^2) where N is the total number of intervals. Space proportional to the coverage range.

--- OPTIMAL (how I'd explain it in an interview) ---
Flatten all employees' intervals into one list and sort by start. Then do a standard
interval merge: track the running maximum end seen so far; whenever the next interval's
start is strictly greater than that running end, the gap (runningEnd, nextStart) is a
common free interval, so record it. Update runningEnd to max(runningEnd, nextEnd) and
continue. This treats the union of everyone's busy time as merged busy blocks; the gaps
between consecutive merged blocks are exactly the common free times. O(N log N) by sort.
*/

import java.util.ArrayList;
import java.util.List;

class EmployeeFreeTime {

    // Minimal Interval definition (LeetCode provides this for the Premium problem).
    static class Interval {
        int start, end;
        Interval() {}
        Interval(int start, int end) { this.start = start; this.end = end; }
        public String toString() { return "[" + start + "," + end + "]"; }
    }

    public List<Interval> employeeFreeTime(List<List<Interval>> schedule) {
        // Flatten every employee's intervals into one list.
        List<Interval> all = new ArrayList<>();
        for (List<Interval> emp : schedule) all.addAll(emp);

        // Sort the combined busy intervals by start time.
        all.sort((a, b) -> Integer.compare(a.start, b.start));

        List<Interval> free = new ArrayList<>();
        int prevEnd = all.get(0).end; // running max end of merged busy blocks

        for (int i = 1; i < all.size(); i++) {
            Interval cur = all.get(i);
            if (cur.start > prevEnd) {
                // Gap between merged busy blocks -> everyone is free here.
                free.add(new Interval(prevEnd, cur.start));
                prevEnd = cur.end;            // start a new busy block
            } else {
                // Overlapping/adjacent: extend current busy block's end.
                prevEnd = Math.max(prevEnd, cur.end);
            }
        }
        return free;
    }

    public static void main(String[] args) {
        EmployeeFreeTime s = new EmployeeFreeTime();

        // schedule = [[[1,2],[5,6]],[[1,3]],[[4,10]]] -> [[3,4]]
        List<List<Interval>> sched1 = new ArrayList<>();
        sched1.add(List.of(new Interval(1,2), new Interval(5,6)));
        sched1.add(List.of(new Interval(1,3)));
        sched1.add(List.of(new Interval(4,10)));
        System.out.println(s.employeeFreeTime(sched1)); // [[3,4]]

        // schedule = [[[1,3],[6,7]],[[2,4]],[[2,5],[9,12]]] -> [[5,6],[7,9]]
        List<List<Interval>> sched2 = new ArrayList<>();
        sched2.add(List.of(new Interval(1,3), new Interval(6,7)));
        sched2.add(List.of(new Interval(2,4)));
        sched2.add(List.of(new Interval(2,5), new Interval(9,12)));
        System.out.println(s.employeeFreeTime(sched2)); // [[5,6],[7,9]]
    }
}

/* COMPLEXITY: Time O(N log N) for N total intervals (sort dominates), Space O(N).
   TIPS/GOTCHAS: Only emit a gap when next.start is STRICTLY greater than the running end
   (touching intervals like ...,3],[3,... leave no free time). No free time is reported
   before the first or after the last busy block since those edges are unbounded. */
