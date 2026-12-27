/*
Problem 50: Parallel Courses  [Graphs | Medium]
LeetCode: 1136 - https://leetcode.com/problems/parallel-courses/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There are n courses labeled 1..n. You are given relations where relations[i] = [prevCourse, nextCourse]
meaning prevCourse must be taken BEFORE nextCourse. In one semester you may take any number of
courses as long as ALL of their prerequisites were taken in PREVIOUS semesters. Return the minimum
number of semesters needed to finish all courses, or -1 if it's impossible (a prerequisite cycle).
Constraints: 1 <= n <= 5000; 1 <= relations.length <= 5000; relations[i] = [prev, next] with
prev != next; no duplicate relations.

Example:
Input: n = 3, relations = [[1,3],[2,3]]
Output: 2
Explanation: Semester 1: take courses 1 and 2 (no prereqs). Semester 2: take course 3.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try simulating semester by semester: each round scan all courses, take any whose
prerequisites are all already done, mark them, and increment the semester count; stop when none
can be taken. If courses remain but nothing is takeable, there's a cycle -> -1. Re-scanning all
courses every semester is O(n * semesters) plus edge checks, which is acceptable but clumsier than
maintaining indegrees. Conceptually it's the same level-by-level idea.

--- OPTIMAL (how I'd explain it in an interview) ---
This is topological sort by LEVELS (Kahn's BFS). Build an adjacency list prev -> next and an
indegree array. Initialize a queue with every course of indegree 0 — those are semester-1 courses.
Process the queue one LEVEL (semester) at a time: pop all current zero-indegree courses, decrement
their successors' indegrees, and any successor hitting indegree 0 belongs to the NEXT semester.
Increment the semester counter per level. If we manage to take all n courses, return the level
count; if some remain unprocessed (a cycle blocks them), return -1. O(n + E) time and space.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

class ParallelCourses {

    public int minimumSemesters(int n, int[][] relations) {
        // courses are 1..n; use 1-indexed arrays of size n+1
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i <= n; i++) adj.add(new ArrayList<>());
        int[] indegree = new int[n + 1];
        for (int[] r : relations) {
            adj.get(r[0]).add(r[1]);     // prereq r[0] -> r[1]
            indegree[r[1]]++;
        }

        // start with all courses having no prerequisites
        Queue<Integer> queue = new ArrayDeque<>();
        for (int c = 1; c <= n; c++) if (indegree[c] == 0) queue.add(c);

        int semesters = 0, taken = 0;
        while (!queue.isEmpty()) {
            int size = queue.size();     // everything currently in queue = this semester's courses
            semesters++;
            for (int i = 0; i < size; i++) {
                int course = queue.poll();
                taken++;
                for (int next : adj.get(course)) {
                    if (--indegree[next] == 0) queue.add(next); // unlocked for NEXT semester
                }
            }
        }

        // if we couldn't take every course, a cycle exists
        return taken == n ? semesters : -1;
    }

    public static void main(String[] args) {
        ParallelCourses s = new ParallelCourses();
        System.out.println(s.minimumSemesters(3, new int[][]{{1, 3}, {2, 3}}));       // 2
        System.out.println(s.minimumSemesters(3, new int[][]{{1, 2}, {2, 3}, {3, 1}})); // -1 (cycle)
    }
}

/* COMPLEXITY: Time O(n + E), Space O(n + E).
   TIPS/GOTCHAS: Process the BFS queue one LEVEL at a time (snapshot queue.size()) — each level is
   one semester. Courses are 1-indexed. A cycle = some course never reaches indegree 0 => taken < n
   => return -1. */
