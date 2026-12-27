/*
Problem 42: Minimum Height Trees  [Graphs | Medium]
LeetCode: 310 - https://leetcode.com/problems/minimum-height-trees/

--- PROBLEM STATEMENT ---
A tree is an undirected graph with n nodes (labeled 0..n-1) and n-1 edges that is connected
and acyclic. Given such a tree as edges[i] = [ai, bi], you may pick any node as the root.
The "height" of a rooted tree is the number of edges on the longest downward path from the
root to a leaf. A node that yields minimum possible height is a Minimum Height Tree (MHT) root.
Return a list of ALL such roots (in any order).
Constraints: 1 <= n <= 2*10^4; edges.length == n-1; the input is guaranteed to be a tree.

Example:
Input: n = 4, edges = [[1,0],[1,2],[1,3]]
Output: [1]
Explanation: Rooting at node 1 gives height 1, the minimum. No other root beats it.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every node, treat it as the root and run a BFS/DFS to compute the tree height, then keep
the node(s) achieving the minimum height. Each traversal is O(n), and we do it for all n nodes,
giving O(n^2) time and O(n) space. That is far too slow when n is up to 20000.

--- OPTIMAL (how I'd explain it in an interview) ---
The MHT roots are the "center(s)" of the tree, and any tree has at most TWO centers. The trick
is to peel leaves layer by layer (topological-sort style on an undirected tree): repeatedly
remove all current leaves (degree 1) until 1 or 2 nodes remain — those survivors are the centers.
Build an adjacency set with degree counts, queue all leaves, and in each round remove them and
decrement neighbor degrees, queuing any neighbor that becomes a leaf. Stop when remaining <= 2.
This is O(n) time and space.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

class MinimumHeightTrees {

    public List<Integer> findMinHeightTrees(int n, int[][] edges) {
        // edge cases: single node has height 0 and is its own center
        if (n == 1) return List.of(0);
        if (n == 2) return Arrays.asList(0, 1);

        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
        int[] degree = new int[n];
        for (int[] e : edges) {           // undirected: add both directions
            adj.get(e[0]).add(e[1]);
            adj.get(e[1]).add(e[0]);
            degree[e[0]]++;
            degree[e[1]]++;
        }

        // start with all leaves (degree == 1)
        Queue<Integer> leaves = new ArrayDeque<>();
        for (int i = 0; i < n; i++) if (degree[i] == 1) leaves.add(i);

        int remaining = n;
        // peel leaves layer by layer until 1 or 2 centers remain
        while (remaining > 2) {
            int size = leaves.size();
            remaining -= size;
            for (int i = 0; i < size; i++) {
                int leaf = leaves.poll();
                for (int nb : adj.get(leaf)) {
                    if (--degree[nb] == 1) leaves.add(nb); // neighbor became a new leaf
                }
            }
        }

        // whatever survives in the queue are the center(s) = MHT roots
        return new ArrayList<>(leaves);
    }

    public static void main(String[] args) {
        MinimumHeightTrees s = new MinimumHeightTrees();
        System.out.println(s.findMinHeightTrees(4, new int[][]{{1, 0}, {1, 2}, {1, 3}})); // [1]
        System.out.println(s.findMinHeightTrees(6,
                new int[][]{{3, 0}, {3, 1}, {3, 2}, {3, 4}, {5, 4}})); // [3, 4]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: A tree has 1 or 2 centers — never more. Handle n==1 and n==2 separately so the
   peeling loop's "remaining > 2" guard behaves. Peel by full layers, not one node at a time. */
