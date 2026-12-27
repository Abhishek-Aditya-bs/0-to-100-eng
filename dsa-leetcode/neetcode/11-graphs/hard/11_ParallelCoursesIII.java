/*
Problem 11: Parallel Courses III  [Graphs | Hard]
LeetCode: 2050 - https://leetcode.com/problems/parallel-courses-iii/

--- PROBLEM STATEMENT ---
There are n courses labeled 1..n. A 2D array relations[j] = [prev, next] means course
`prev` must finish before course `next` may start. A 0-indexed array time[i] gives how many
months course (i+1) takes. You may start any course as soon as all its prerequisites are
done, and any number of courses can run in parallel. Return the minimum number of months
needed to finish ALL courses. The graph is guaranteed to be a DAG.

Constraints:
- 1 <= n <= 5*10^4
- 0 <= relations.length <= min(n*(n-1)/2, 5*10^4)
- 1 <= prev, next <= n, prev != next, all pairs unique
- time.length == n, 1 <= time[i] <= 10^4

Example:
  Input:  n = 5, relations = [[1,5],[2,5],[3,5],[3,4],[4,5]], time = [1,2,3,4,5]
  Output: 12
  (Courses 1,2,3 start at month 0 -> finish at 1,2,3. Course 4 needs 3, starts at 3,
   finishes 3+4=7. Course 5 needs 1,2,3,4 -> starts at max(1,2,3,7)=7, finishes 7+5=12.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive recursive approach computes finishTime(course) = time[course] + max over all
prerequisites of finishTime(prereq), exploring the prerequisite tree each time. Without
memoization this re-walks shared ancestors exponentially, giving exponential time in the
worst case. The answer is the max finishTime across all courses. It's correct but blows up
because diamond-shaped dependency graphs cause repeated recomputation.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a longest-path-in-a-DAG problem solved with topological sort (Kahn's BFS). I track
indegree per course and the earliest finish time `finish[v]`. Start every course with no
prerequisites at month 0, so finish[v] = time[v]. When I pop a course u, I relax each
successor v: finish[v] = max(finish[v], finish[u] + time[v]); decrement v's indegree and
enqueue it once indegree hits 0. Because nodes are processed in topological order, every
prerequisite's finish is final before a course starts. The answer is the maximum finish time.
Time O(n + E), space O(n + E).
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

class ParallelCoursesIII {

    public int minimumTime(int n, int[][] relations, int[] time) {
        // adjacency list (1-indexed courses) + indegree array
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i <= n; i++) adj.add(new ArrayList<>());
        int[] indeg = new int[n + 1];

        for (int[] r : relations) {
            adj.get(r[0]).add(r[1]); // prev -> next edge
            indeg[r[1]]++;           // next gains a prerequisite
        }

        // finish[v] = earliest month course v can be completed
        int[] finish = new int[n + 1];
        Queue<Integer> q = new ArrayDeque<>();

        // courses with no prerequisites start at month 0 -> finish at their own time
        for (int v = 1; v <= n; v++) {
            if (indeg[v] == 0) {
                finish[v] = time[v - 1]; // time is 0-indexed
                q.add(v);
            }
        }

        int ans = 0;
        while (!q.isEmpty()) {
            int u = q.poll();
            ans = Math.max(ans, finish[u]); // track global max finish

            for (int v : adj.get(u)) {
                // v can't start until u is done; relax its earliest finish
                finish[v] = Math.max(finish[v], finish[u] + time[v - 1]);
                if (--indeg[v] == 0) q.add(v); // all prereqs settled -> process v
            }
        }
        return ans;
    }

    public static void main(String[] args) {
        ParallelCoursesIII s = new ParallelCoursesIII();

        // Example 1: expected 12
        System.out.println(s.minimumTime(
                5,
                new int[][]{{1, 5}, {2, 5}, {3, 5}, {3, 4}, {4, 5}},
                new int[]{1, 2, 3, 4, 5})); // 12

        // Example 2: 3 courses, chain 1->2->3, expected 6
        System.out.println(s.minimumTime(
                3,
                new int[][]{{1, 2}, {2, 3}},
                new int[]{1, 2, 3})); // 6
    }
}

/* COMPLEXITY: Time O(n + E), Space O(n + E).
   TIPS/GOTCHAS: time[] is 0-indexed but courses are 1-indexed (use time[v-1]). Seed start
   courses (indegree 0) with their own time, not 0; answer is the max finish, not finish[n]. */
