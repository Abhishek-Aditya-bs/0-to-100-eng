/*
Problem 05: Maximum Number of K-Divisible Components  [Graphs | Hard]
LeetCode: 2872 - https://leetcode.com/problems/maximum-number-of-k-divisible-components/

--- PROBLEM STATEMENT ---
There is an undirected tree with n nodes labeled 0..n-1, given by edges (length
n-1) where edges[i] = [a,b] is an edge. You are given a 0-indexed array values of
length n (values[i] is node i's value) and an integer k. A valid split removes any
set of edges (possibly none) so that every resulting connected component has a
value sum divisible by k. Return the maximum number of components in any valid
split. It is guaranteed the total sum of values is divisible by k.

Constraints: 1 <= n <= 3*10^4; edges forms a valid tree; 0 <= values[i] <= 10^9;
1 <= k <= 10^9.

Example:
  Input:  n = 5, edges = [[0,2],[1,2],[1,3],[2,4]], values = [1,8,1,4,4], k = 6
  Output: 2
  Remove edge (1,2): component {1,3} sums to 12 and {0,2,4} sums to 6, both
  divisible by 6.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Conceptually you could try every subset of edges to cut and check whether all
resulting components sum to a multiple of k, maximizing the count. With n-1 edges
that's 2^(n-1) subsets, each needing an O(n) component check, which is
astronomically expensive for n up to 30000. Space is O(n) for the adjacency list.

--- OPTIMAL (how I'd explain it in an interview) ---
Root the tree anywhere and DFS post-order. For each node compute the sum of its
subtree modulo k. If a subtree's sum is divisible by k, we can cut the edge to its
parent, creating one more valid component, so we count it and pass 0 up to the
parent; otherwise we pass the (subtree-sum mod k) up so the parent absorbs it.
Because the whole tree's sum is divisible by k, this greedy bottom-up cutting is
optimal and always leaves the root component valid. This is a single O(n) DFS.
*/

import java.util.ArrayList;
import java.util.List;

class MaximumNumberOfKDivisibleComponents {
    private List<List<Integer>> adj;
    private int[] values;
    private long k;
    private int components;

    public int maxKDivisibleComponents(int n, int[][] edges, int[] values, int k) {
        this.values = values;
        this.k = k;
        this.components = 0;
        adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        for (int[] e : edges) { // undirected tree
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
        }
        if (n == 1) return 1; // single node: whole tree (sum divisible by k)
        dfs(0, -1); // root at node 0
        return components;
    }

    // Returns subtree sum (mod k) that still needs to be carried to the parent.
    private long dfs(int node, int parent) {
        long sum = values[node] % k;
        for (int next : adj.get(node)) {
            if (next == parent) continue;
            sum = (sum + dfs(next, node)) % k; // accumulate child remainders
        }
        if (sum % k == 0) { // this subtree is self-contained -> cut it off
            components++;
            return 0; // pass nothing up
        }
        return sum; // parent must absorb the leftover remainder
    }

    public static void main(String[] args) {
        MaximumNumberOfKDivisibleComponents sol = new MaximumNumberOfKDivisibleComponents();
        int[][] edges = {{0, 2}, {1, 2}, {1, 3}, {2, 4}};
        System.out.println(sol.maxKDivisibleComponents(5, edges, new int[]{1, 8, 1, 4, 4}, 6)); // 2

        int[][] edges2 = {{0, 1}, {0, 2}, {1, 3}, {1, 4}, {2, 5}, {2, 6}};
        System.out.println(sol.maxKDivisibleComponents(7, edges2, new int[]{3, 0, 6, 1, 5, 2, 1}, 3)); // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for adjacency list + recursion stack.
   TIPS/GOTCHAS: Use long and mod by k while summing to avoid overflow (values up
   to 1e9); the guarantee that total sum % k == 0 is what makes greedy cutting
   correct, so the final root component is always valid. */
