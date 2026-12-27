/*
Problem 02: Find Champion II  [Graphs | Medium]
LeetCode: 2924 - https://leetcode.com/problems/find-champion-ii/

--- PROBLEM STATEMENT ---
There are n teams numbered 0..n-1 in a tournament, modeled as a DIRECTED ACYCLIC GRAPH (DAG)
with n nodes and m edges. You are given n and a 2D array edges where edges[i] = [u, v]
means team u is STRONGER than team v (there is a directed edge u -> v). Team a is the
"champion" if there is NO team b that is stronger than a (i.e., a has in-degree 0).
Return the unique champion's number, or -1 if there is no unique champion (zero or more
than one team with in-degree 0).
Constraints: 1 <= n <= 100, 0 <= m <= n*(n-1)/2, edges[i].length == 2, graph is a DAG.

Example:
  Input: n = 3, edges = [[0,1],[1,2]]
  Output: 0
  (Team 0 beats 1, team 1 beats 2. Only team 0 has nobody stronger -> in-degree 0.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate team a, scan all edges to verify no edge points INTO a (no [b, a]).
The first team that survives this check could be the champion, but to confirm uniqueness
you must check every team, costing O(n*m). It also needlessly re-walks the edge list once
per node. Space is O(1).

--- OPTIMAL (how I'd explain it in an interview) ---
The champion is the team with in-degree 0, and it's valid only if exactly one such team
exists. Compute the in-degree of every node in a single pass over the edges. Then count
how many nodes have in-degree 0: if exactly one, return it; otherwise return -1. This is
O(n + m) time and O(n) space.
*/

class FindChampionII {
    public int findChampion(int n, int[][] edges) {
        int[] indegree = new int[n];        // number of teams stronger than each team
        for (int[] e : edges) indegree[e[1]]++; // edge u->v means v has an incoming edge

        int champion = -1, zeroCount = 0;
        for (int i = 0; i < n; i++) {
            if (indegree[i] == 0) {         // nobody is stronger than team i
                zeroCount++;
                champion = i;
            }
        }
        // Unique champion only when exactly one team has in-degree 0
        return zeroCount == 1 ? champion : -1;
    }

    public static void main(String[] args) {
        FindChampionII sol = new FindChampionII();
        System.out.println(sol.findChampion(3, new int[][]{{0,1},{1,2}})); // expected 0
        System.out.println(sol.findChampion(4, new int[][]{{0,2},{1,3},{1,2}})); // expected -1 (0 and 1 both in-deg 0)
    }
}

/* COMPLEXITY: Time O(n + m), Space O(n).
   TIPS/GOTCHAS: Edge [u,v] points u->v, so v gains in-degree. Return -1 unless EXACTLY
   one node has in-degree 0 (zero or multiple -> no unique champion). */
