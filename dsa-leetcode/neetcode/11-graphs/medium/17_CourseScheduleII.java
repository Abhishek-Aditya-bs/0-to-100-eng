/*
Problem 17: Course Schedule II  [Graphs | Medium]
LeetCode: 210 - https://leetcode.com/problems/course-schedule-ii/

--- PROBLEM STATEMENT ---
There are `numCourses` courses labeled 0..numCourses-1. `prerequisites[i] = [a, b]` means
you must take b before a. Return any valid ordering of courses to finish them all. If it
is impossible (a cycle exists), return an empty array.
Constraints: 1 <= numCourses <= 2000; 0 <= prerequisites.length <= numCourses*(numCourses-1);
pairs are unique.

Example:
Input:  numCourses = 4, prerequisites = [[1,0],[2,0],[3,1],[3,2]]
Output: [0,1,2,3]  (or [0,2,1,3]) — 0 first, then 1 & 2, then 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Like Course Schedule I, I could repeatedly hunt for any course whose prerequisites are all
satisfied, append it to the order, and remove it, rescanning each round. After processing,
if the order contains all courses it's valid; otherwise a cycle blocked us and I return
empty. Naive rescans cost about O(V*E).

--- OPTIMAL (how I'd explain it in an interview) ---
This is a topological sort. With Kahn's algorithm I track indegrees, push every indegree-0
course into a queue, and pop them into the output order while decrementing neighbors'
indegrees and enqueuing any that hit zero. The order I dequeue them in IS a valid topological
ordering. If the output size is less than numCourses, a cycle exists, so I return an empty
array. Linear time O(V+E).
*/

import java.util.*;

class CourseScheduleII {

    public int[] findOrder(int numCourses, int[][] prerequisites) {
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < numCourses; i++) adj.add(new ArrayList<>());
        int[] indegree = new int[numCourses];

        // b -> a edge: must finish b before a.
        for (int[] p : prerequisites) {
            adj.get(p[1]).add(p[0]);
            indegree[p[0]]++;
        }

        Deque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < numCourses; i++) if (indegree[i] == 0) queue.add(i);

        int[] order = new int[numCourses];
        int idx = 0;
        while (!queue.isEmpty()) {
            int course = queue.poll();
            order[idx++] = course; // append to topological order
            for (int next : adj.get(course)) {
                if (--indegree[next] == 0) queue.add(next);
            }
        }

        // If not all courses were placed, there is a cycle -> impossible.
        return idx == numCourses ? order : new int[0];
    }

    public static void main(String[] args) {
        CourseScheduleII s = new CourseScheduleII();
        System.out.println(Arrays.toString(
                s.findOrder(4, new int[][]{{1,0},{2,0},{3,1},{3,2}}))); // e.g. [0,1,2,3]
        System.out.println(Arrays.toString(
                s.findOrder(2, new int[][]{{0,1},{1,0}})));             // []
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V + E).
   TIPS/GOTCHAS: The dequeue order is a valid topo order. Any cycle => fewer than numCourses
   placed => return empty array, not a partial order. */
