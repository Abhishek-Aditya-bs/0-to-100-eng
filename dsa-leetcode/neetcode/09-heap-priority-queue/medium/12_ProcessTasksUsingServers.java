/*
Problem 12: Process Tasks Using Servers  [Heap / Priority Queue | Medium]
LeetCode: 1882 - https://leetcode.com/problems/process-tasks-using-servers/

--- PROBLEM STATEMENT ---
You are given two 0-indexed integer arrays servers and tasks of lengths n and m.
servers[i] is the weight of the i-th server; tasks[j] is the time (in seconds) to run the j-th task.
Tasks must be assigned in order: at second j, task j becomes available. At any free moment, if a
free server exists, assign the available task to the free server with the smallest weight; ties
broken by smallest index. A task assigned at second t to a server occupies it for tasks[j] seconds
(server frees at t + tasks[j]). If no server is free when a task arrives, the task waits in queue and
is assigned (in arrival order) as soon as a server frees up, preferring smallest weight then index.
Return ans where ans[j] is the index of the server that task j is assigned to.
Constraints: 1 <= servers.length, tasks.length <= 2e5; 1 <= servers[i], tasks[j] <= 2e5.

Example:
  Input:  servers = [3,3,2], tasks = [1,2,3,2,1,2]
  Output: [2,2,0,2,1,2]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
At each second, scan all servers to find which are free and pick the smallest weight/index, then
assign the next queued task. Repeatedly stepping second-by-second and scanning all n servers per
step gives roughly O((m + maxTime) * n) which is far too slow for 2e5 servers and tasks. The naive
linear scan to find the best free server is the bottleneck.

--- OPTIMAL (how I'd explain it in an interview) ---
Use two heaps. A "free" min-heap ordered by (weight, index) gives the best available server in
O(log n). A "busy" min-heap ordered by (freeTime, weight, index) tells us when the next server
frees. Walk a clock t from 0; at each task j, advance t to max(t, j). Move all servers whose
freeTime <= t from busy to free. If free is empty, jump t forward to the earliest busy freeTime and
release those servers. Assign the task to the top of the free heap, then push it onto busy with
freeTime = t + tasks[j]. Each task triggers O(log n) heap ops, total O((n + m) log n).
*/

import java.util.Arrays;
import java.util.PriorityQueue;

class ProcessTasksUsingServers {

    public int[] assignTasks(int[] servers, int[] tasks) {
        int n = servers.length, m = tasks.length;
        int[] ans = new int[m];

        // free: [weight, index] -> smallest weight, then smallest index.
        PriorityQueue<int[]> free = new PriorityQueue<>(
                (a, b) -> a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]);
        // busy: [freeTime, weight, index] -> earliest free time, then weight, then index.
        PriorityQueue<long[]> busy = new PriorityQueue<>(
                (a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0])
                        : a[1] != b[1] ? Long.compare(a[1], b[1])
                        : Long.compare(a[2], b[2]));

        // Initially every server is free.
        for (int i = 0; i < n; i++) free.offer(new int[]{servers[i], i});

        long t = 0; // simulation clock
        for (int j = 0; j < m; j++) {
            t = Math.max(t, j); // task j becomes available at second j

            // Release every server that has finished by time t.
            while (!busy.isEmpty() && busy.peek()[0] <= t) {
                long[] s = busy.poll();
                free.offer(new int[]{(int) s[1], (int) s[2]});
            }

            // If nobody is free, fast-forward to the next server release time.
            if (free.isEmpty()) {
                t = busy.peek()[0];
                while (!busy.isEmpty() && busy.peek()[0] == t) {
                    long[] s = busy.poll();
                    free.offer(new int[]{(int) s[1], (int) s[2]});
                }
            }

            // Assign to the best free server and mark it busy until t + tasks[j].
            int[] chosen = free.poll();
            ans[j] = chosen[1];
            busy.offer(new long[]{t + tasks[j], chosen[0], chosen[1]});
        }
        return ans;
    }

    public static void main(String[] args) {
        ProcessTasksUsingServers s = new ProcessTasksUsingServers();
        System.out.println(Arrays.toString(
                s.assignTasks(new int[]{3, 3, 2}, new int[]{1, 2, 3, 2, 1, 2}))); // [2,2,0,2,1,2]
        System.out.println(Arrays.toString(
                s.assignTasks(new int[]{5, 1, 4, 3, 2}, new int[]{2, 1, 2, 4, 5, 2, 1}))); // [1,4,1,4,1,3,2]
    }
}

/* COMPLEXITY: Time O((n + m) log n), Space O(n) for the two heaps.
   TIPS/GOTCHAS: Use a single clock and advance it lazily; when no server is free, jump t to the
   earliest busy freeTime instead of stepping second by second. freeTime can exceed int range when
   summed, so store busy times as long. Tie-break free servers by (weight, index). */
