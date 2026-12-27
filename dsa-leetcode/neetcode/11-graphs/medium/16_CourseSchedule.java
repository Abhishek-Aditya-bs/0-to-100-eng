/*
Problem 16: Course Schedule  [Graphs | Medium]
LeetCode: 207 - https://leetcode.com/problems/course-schedule/

--- PROBLEM STATEMENT ---
There are `numCourses` courses labeled 0..numCourses-1. `prerequisites[i] = [a, b]` means
you must take course b before course a. Return true if you can finish all courses, false
otherwise. (You can finish iff the prerequisite graph has no cycle.)
Constraints: 1 <= numCourses <= 2000; 0 <= prerequisites.length <= 5000; pairs are unique.

Example:
Input:  numCourses = 2, prerequisites = [[1,0]]
Output: true   (take 0, then 1)
Counter: numCourses = 2, prerequisites = [[1,0],[0,1]] -> false (cyclic dependency)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could repeatedly scan for a course whose prerequisites are all already taken, take it,
and remove it, looping until no progress. If I finish all courses, it's feasible; if I
stall with courses remaining, there's a cycle. Implemented naively (rescanning everything
each round) this is about O(V*E). It works but is slower than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
This is cycle detection in a directed graph; courses are finishable iff the graph is a DAG.
Two clean ways: (1) Kahn's topological sort using indegrees — repeatedly pop nodes with
indegree 0, decrement neighbors; if we pop all numCourses nodes, no cycle. (2) DFS with
3-color marking; a back edge to a gray node signals a cycle. Both run in O(V+E). I'll use
Kahn's BFS here since the indegree count directly tells us whether everything was scheduled.
*/

import java.util.*;

class CourseSchedule {

    public boolean canFinish(int numCourses, int[][] prerequisites) {
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < numCourses; i++) adj.add(new ArrayList<>());
        int[] indegree = new int[numCourses];

        // Edge b -> a (take b before a); a depends on b.
        for (int[] p : prerequisites) {
            int a = p[0], b = p[1];
            adj.get(b).add(a);
            indegree[a]++;
        }

        // Start with all courses having no remaining prerequisites.
        Deque<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < numCourses; i++) if (indegree[i] == 0) queue.add(i);

        int taken = 0;
        while (!queue.isEmpty()) {
            int course = queue.poll();
            taken++; // schedule this course
            for (int next : adj.get(course)) {
                if (--indegree[next] == 0) queue.add(next); // freed up
            }
        }
        // If we scheduled every course, the graph was acyclic.
        return taken == numCourses;
    }

    public static void main(String[] args) {
        CourseSchedule s = new CourseSchedule();
        System.out.println(s.canFinish(2, new int[][]{{1,0}}));        // true
        System.out.println(s.canFinish(2, new int[][]{{1,0},{0,1}}));  // false
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V + E).
   TIPS/GOTCHAS: Feasible <=> acyclic. Get edge direction right: [a,b] means b->a. If fewer
   than numCourses nodes get dequeued, a cycle remains. */
