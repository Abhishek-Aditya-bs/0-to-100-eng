/*
Problem 19: Course Schedule IV  [Graphs | Medium]
LeetCode: 1462 - https://leetcode.com/problems/course-schedule-iv/

--- PROBLEM STATEMENT ---
There are numCourses courses labeled 0..numCourses-1. `prerequisites[i] = [a, b]` means a
must be taken before b (a is a direct prerequisite of b). Prerequisites are transitive.
Given `queries[j] = [u, v]`, return a boolean list answering, for each query, whether
course u is a prerequisite (direct or indirect) of course v.
Constraints: 2 <= numCourses <= 100; prerequisites form a DAG; 1 <= queries.length <= 10^4.

Example:
Input:  numCourses = 3, prerequisites = [[1,2],[1,0],[2,0]],
        queries = [[1,0],[1,2]]
Output: [true, true]   (1 -> 2 -> 0, so 1 is a prereq of 0; and 1 is a direct prereq of 2)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each query (u, v) I could run a fresh BFS/DFS from u to see if v is reachable. With Q
queries and a graph of V nodes / E edges this costs O(Q*(V+E)), and since Q can be 10^4 it
repeats reachability work over and over for the same source nodes. Correct but redundant.

--- OPTIMAL (how I'd explain it in an interview) ---
Precompute the full transitive reachability once, then answer each query in O(1). Because
V <= 100, I can afford the Floyd-Warshall-style transitive closure: a boolean reachable[i][j]
matrix where reachable[i][j] is true if i is a prerequisite of j. Initialize it from direct
edges, then for each intermediate k, i, j set reachable[i][j] |= reachable[i][k] &&
reachable[k][j]. That's O(V^3) preprocessing, then each query is a single lookup. (A topo
order + propagating reachable-sets also works in O(V*E + Q).)
*/

import java.util.*;

class CourseScheduleIV {

    public List<Boolean> checkIfPrerequisite(int numCourses, int[][] prerequisites, int[][] queries) {
        boolean[][] reachable = new boolean[numCourses][numCourses];

        // Seed with direct prerequisites: a -> b.
        for (int[] p : prerequisites) reachable[p[0]][p[1]] = true;

        // Floyd-Warshall transitive closure: i can reach j via intermediate k.
        for (int k = 0; k < numCourses; k++) {
            for (int i = 0; i < numCourses; i++) {
                if (!reachable[i][k]) continue; // small prune
                for (int j = 0; j < numCourses; j++) {
                    if (reachable[k][j]) reachable[i][j] = true;
                }
            }
        }

        // O(1) per query lookup.
        List<Boolean> ans = new ArrayList<>(queries.length);
        for (int[] q : queries) ans.add(reachable[q[0]][q[1]]);
        return ans;
    }

    public static void main(String[] args) {
        CourseScheduleIV s = new CourseScheduleIV();
        System.out.println(s.checkIfPrerequisite(3,
                new int[][]{{1,2},{1,0},{2,0}},
                new int[][]{{1,0},{1,2}}));            // [true, true]
        System.out.println(s.checkIfPrerequisite(2,
                new int[][]{},
                new int[][]{{1,0},{0,1}}));            // [false, false]
    }
}

/* COMPLEXITY: Time O(V^3 + Q), Space O(V^2).
   TIPS/GOTCHAS: Precompute transitive closure once (V<=100 makes O(V^3) cheap) so each of the
   up to 10^4 queries is an O(1) matrix lookup. Edge direction: [a,b] => a is prereq of b. */
