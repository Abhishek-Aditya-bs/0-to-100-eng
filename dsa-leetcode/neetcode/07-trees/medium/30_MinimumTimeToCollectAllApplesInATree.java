/*
Problem 30: Minimum Time to Collect All Apples in a Tree  [Trees | Medium]
LeetCode: 1443 - https://leetcode.com/problems/minimum-time-to-collect-all-apples-in-a-tree/

--- PROBLEM STATEMENT ---
Given an undirected tree of n vertices numbered 0..n-1, you spend 1 second to walk over
any edge. Starting at vertex 0, return the minimum seconds needed to collect all apples
and return to vertex 0. The edges are given as edges[i] = [ai, bi], and a boolean array
hasApple where hasApple[i] is true if vertex i has an apple.
Constraints: 1 <= n <= 10^5; edges.length == n-1; edges form a valid tree;
hasApple.length == n.
Example:
  Input: n = 7, edges = [[0,1],[0,2],[1,4],[1,5],[2,3],[2,6]], hasApple =
         [false,false,true,false,true,true,false]
  Output: 8   (collect apples at 2,4,5; the traversed edges cost 2*4 = 8 seconds)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea: for every vertex that has an apple, compute the path distance from the root
(via BFS/DFS) and sum twice those distances (go and return). The problem is overlapping
paths — two apples deep in the same branch share edges near the root, and this approach
double-counts those shared edges. Without dedup it's both wrong and O(n * apples) in time.

--- OPTIMAL (how I'd explain it in an interview) ---
An edge must be traversed (twice: down and back up) if and only if its subtree contains
at least one apple. So build an adjacency list, then DFS from vertex 0 tracking a visited
set (the graph is undirected, so guard against revisiting the parent). For each child, if
the recursive call reports that the child's subtree has any apple, add 2 to the answer
(the edge to that child must be walked both ways) and propagate "has apple" upward. The
root contributes no edge cost. This is a single O(n) DFS.
*/

import java.util.*;

class MinimumTimeToCollectAllApplesInATree {

    public int minTime(int n, int[][] edges, List<Boolean> hasApple) {
        // Build undirected adjacency list
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) {
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }
        return dfs(0, -1, adj, hasApple); // start at root 0, no parent
    }

    // Returns the total edge cost (in seconds) needed within the subtree rooted at `node`
    private int dfs(int node, int parent, List<List<Integer>> adj, List<Boolean> hasApple) {
        int cost = 0;
        for (int child : adj.get(node)) {
            if (child == parent) continue;        // don't walk back to parent
            int childCost = dfs(child, node, adj, hasApple);
            // Include the edge to child only if its subtree has apples OR the child itself has one
            if (childCost > 0 || hasApple.get(child)) {
                cost += childCost + 2;            // +2 for going down and coming back
            }
        }
        return cost;
    }

    public static void main(String[] args) {
        MinimumTimeToCollectAllApplesInATree sol = new MinimumTimeToCollectAllApplesInATree();

        int n = 7;
        int[][] edges = {{0,1},{0,2},{1,4},{1,5},{2,3},{2,6}};
        List<Boolean> hasApple = Arrays.asList(false, false, true, false, true, true, false);
        System.out.println(sol.minTime(n, edges, hasApple)); // 8

        // No apples anywhere => 0 seconds
        List<Boolean> none = Arrays.asList(false, false, false, false, false, false, false);
        System.out.println(sol.minTime(n, edges, none)); // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for adjacency list + recursion stack.
   TIPS/GOTCHAS: Edge counts twice (down+up) only if its subtree contains an apple. Pass
   the parent id to avoid cycling back in the undirected graph. Root adds no edge cost. */
