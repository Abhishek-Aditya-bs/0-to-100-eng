/*
Problem 05: Task Scheduler  [Heap / Priority Queue | Medium]
LeetCode: 621 - https://leetcode.com/problems/task-scheduler/

--- PROBLEM STATEMENT ---
Given a char array tasks (each task labelled A-Z) and a non-negative integer n, the CPU runs one task
per unit time. There must be at least n intervals between two executions of the SAME task; in any idle
interval the CPU does nothing. Tasks may run in any order. Return the MINIMUM number of time units the
CPU needs to finish all tasks.
Constraints: 1 <= tasks.length <= 10^4; tasks[i] is uppercase A-Z; 0 <= n <= 100.
Example:
  Input:  tasks = ['A','A','A','B','B','B'], n = 2
  Output: 8
  Explanation: A -> B -> idle -> A -> B -> idle -> A -> B takes 8 units (cooldown of 2 between same).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate the timeline unit by unit: at each tick scan all 26 task counts, pick the runnable task with
the highest remaining count whose cooldown has expired, run it (or idle if none is ready), and advance
time. Tracking last-run times and rescanning every tick costs O(total_time * 26). It works but the
per-tick linear scan and explicit idle stepping are wasteful.

--- OPTIMAL (how I'd explain it in an interview) ---
The schedule is governed by the most frequent task. With max frequency f_max, that task forms (f_max-1)
"frames" each of length (n+1), plus a final frame holding all tasks that share the max frequency. So the
answer is max(tasks.length, (f_max - 1) * (n + 1) + countOfMaxFreq). The math closed form is O(1) after
counting. A heap/greedy simulation also works: each round pop up to n+1 most-frequent tasks, decrement,
and re-add survivors — clean and intuitive — but the formula is fastest.
*/

import java.util.PriorityQueue;
import java.util.ArrayDeque;
import java.util.Queue;

class TaskScheduler {
    // Greedy heap simulation (mirrors the intuition; the O(1) formula is in the trailing note).
    public int leastInterval(char[] tasks, int n) {
        int[] freq = new int[26];
        for (char t : tasks) freq[t - 'A']++;        // count occurrences of each task

        // Max-heap of remaining counts; we always want to run the most frequent runnable task.
        PriorityQueue<Integer> maxHeap = new PriorityQueue<>((a, b) -> b - a);
        for (int f : freq) if (f > 0) maxHeap.offer(f);

        int time = 0;
        while (!maxHeap.isEmpty()) {
            // Process one cooldown window of (n+1) slots.
            int cycle = n + 1;
            // Queue holds tasks taken out this window with their decremented count, to re-add after.
            Queue<Integer> cooldown = new ArrayDeque<>();
            int taken = 0;
            while (cycle > 0 && !maxHeap.isEmpty()) {
                int count = maxHeap.poll();          // most frequent remaining task
                if (count - 1 > 0) cooldown.offer(count - 1); // still has work left after running once
                taken++;                             // we actually executed a task this slot
                cycle--;
            }
            // Re-insert tasks that still have remaining executions for future windows.
            while (!cooldown.isEmpty()) maxHeap.offer(cooldown.poll());

            // If heap is empty we only count the slots actually used; otherwise the full window
            // (including forced idles) elapses.
            time += maxHeap.isEmpty() ? taken : (n + 1);
        }
        return time;
    }

    public static void main(String[] args) {
        TaskScheduler sol = new TaskScheduler();
        System.out.println(sol.leastInterval(new char[]{'A','A','A','B','B','B'}, 2));  // 8
        System.out.println(sol.leastInterval(new char[]{'A','A','A','B','B','B'}, 0));  // 6
    }
}

/* COMPLEXITY: Time O(total_tasks) effectively (heap has <=26 items so log factor is constant),
   Space O(1) (26 counts). O(1) FORMULA: (maxFreq-1)*(n+1) + numTasksWithMaxFreq, then take max with
   tasks.length. TIPS/GOTCHAS: The final window has no trailing idles — count only used slots there. */
