/*
Problem 10: Single Threaded CPU  [Heap / Priority Queue | Medium]
LeetCode: 1834 - https://leetcode.com/problems/single-threaded-cpu/

--- PROBLEM STATEMENT ---
You have n tasks where tasks[i] = [enqueueTime_i, processingTime_i]: task i becomes available at
enqueueTime_i and needs processingTime_i units of CPU time. The single-threaded CPU follows these rules:
  - If the CPU is idle and no task is available, it stays idle.
  - If the CPU is idle and tasks are available, it picks the one with the SMALLEST processing time;
    ties are broken by the SMALLEST task index.
  - Once started, a task runs to completion (non-preemptive).
Return the order in which the CPU processes the tasks (array of original indices).
Constraints: 1 <= tasks.length <= 10^5; 1 <= enqueueTime_i, processingTime_i <= 10^9.
Example:
  Input:  tasks = [[1,2],[2,4],[3,2],[4,1]]
  Output: [0,2,3,1]
  Explanation: at t=1 only task 0 is ready -> run it (ends t=3). At t=3 tasks 1,2 ready (and 3 at t=4);
  among ready, task 2 (proc 2) beats task 1 (proc 4). Continue picking shortest-proc available.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Advance simulated time tick by tick (or task by task); at each decision point scan ALL not-yet-done
tasks, filter those already enqueued, and linearly find the one with the smallest processing time then
index. Each pick is an O(n) scan and there are n picks, giving O(n^2) — too slow for 10^5 tasks. The
repeated full scan to find the "best ready task" is the bottleneck.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort tasks by enqueueTime (remembering original indices) so we can release them into a ready pool in
time order. Maintain a MIN-heap of available tasks keyed on (processingTime, originalIndex) — exactly
the selection rule. Keep a current clock: push all tasks whose enqueueTime <= clock into the heap; if
the heap is empty, jump the clock forward to the next task's enqueueTime (skip idle gaps). Pop the best
ready task, append its index to the answer, and advance the clock by its processing time. O(n log n).
*/

import java.util.*;

class SingleThreadedCPU {
    public int[] getOrder(int[][] tasks) {
        int n = tasks.length;
        // Augment each task with its original index, then sort by enqueueTime ascending.
        int[][] withIdx = new int[n][3];
        for (int i = 0; i < n; i++)
            withIdx[i] = new int[]{tasks[i][0], tasks[i][1], i}; // [enqueue, processing, origIdx]
        Arrays.sort(withIdx, (a, b) -> Integer.compare(a[0], b[0]));

        // Ready pool: min-heap on (processingTime, originalIndex) — the exact tie-break rule.
        PriorityQueue<int[]> ready = new PriorityQueue<>((a, b) ->
            a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]);          // [processing, origIdx]

        int[] order = new int[n];
        int oi = 0;          // write pointer for the output order
        int i = 0;           // pointer into the enqueue-sorted task list
        long time = 0;       // current CPU clock (long: enqueue/proc up to 10^9 sum overflows int)

        while (oi < n) {
            // Release every task that has become available by the current time.
            while (i < n && withIdx[i][0] <= time) {
                ready.offer(new int[]{withIdx[i][1], withIdx[i][2]});
                i++;
            }
            if (ready.isEmpty()) {
                // CPU idle: fast-forward to the next task's enqueue time instead of ticking.
                time = withIdx[i][0];
                continue;
            }
            // Run the shortest-processing (then smallest-index) available task to completion.
            int[] task = ready.poll();
            order[oi++] = task[1];                              // record original index
            time += task[0];                                   // advance clock by its processing time
        }
        return order;
    }

    public static void main(String[] args) {
        SingleThreadedCPU sol = new SingleThreadedCPU();
        System.out.println(Arrays.toString(
            sol.getOrder(new int[][]{{1,2},{2,4},{3,2},{4,1}})));            // [0,2,3,1]
        System.out.println(Arrays.toString(
            sol.getOrder(new int[][]{{7,10},{7,12},{7,5},{7,4},{7,2}})));    // [4,3,2,0,1]
    }
}

/* COMPLEXITY: Time O(n log n), Space O(n).
   TIPS/GOTCHAS: Use a LONG clock — enqueue + processing sums overflow int (both up to 10^9). When the
   ready heap is empty, JUMP the clock to the next enqueue time instead of busy-waiting. Heap key is
   (processingTime, originalIndex), and the output is original indices, not sorted positions. */
