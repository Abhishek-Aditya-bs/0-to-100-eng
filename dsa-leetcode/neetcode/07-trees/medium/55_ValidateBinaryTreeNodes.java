/*
Problem 55: Validate Binary Tree Nodes  [Trees | Medium]
LeetCode: 1361 - https://leetcode.com/problems/validate-binary-tree-nodes/

--- PROBLEM STATEMENT ---
You have n binary tree nodes numbered from 0 to n-1, where node i has two children
leftChild[i] and rightChild[i]. Return true if and only if ALL the given nodes form
EXACTLY ONE valid binary tree. If node i has no left/right child, the value is -1. A
node has at most one parent. There are no cycles, and there is exactly one root.
Constraints: n == leftChild.length == rightChild.length; 1 <= n <= 1e4;
-1 <= leftChild[i], rightChild[i] <= n-1.

Example:
  Input: n = 4, leftChild = [1,-1,3,-1], rightChild = [2,-1,-1,-1]
  Output: true

  Input: n = 2, leftChild = [1,0], rightChild = [-1,-1]
  Output: false   (cycle: 0 -> 1 -> 0)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A first instinct is to just check each node has at most one parent (in-degree <= 1) and
that exactly one node has in-degree 0 (the root). But that alone is insufficient: a graph
could split into multiple disconnected valid-looking pieces or contain a cycle that still
satisfies the degree counts loosely. So a naive degree-only check can wrongly accept
disconnected forests. You really must also verify connectivity and acyclicity, which
degree counting alone does not guarantee.

--- OPTIMAL (how I'd explain it in an interview) ---
Two conditions define a single valid binary tree: (1) exactly one root (a node that no
other node points to), and (2) starting from that root, a traversal reaches all n nodes
without revisiting any (no cycles, fully connected). First compute in-degrees to find the
unique root (in-degree 0); if not exactly one such node, fail. Then BFS/DFS from the root,
counting visited nodes and rejecting any node visited twice. Valid iff visited == n.
O(n) time and space.
*/

import java.util.*;

class ValidateBinaryTreeNodes {

    public boolean validateBinaryTreeNodes(int n, int[] leftChild, int[] rightChild) {
        // Step 1: compute in-degree of every node to locate the root
        int[] indegree = new int[n];
        for (int i = 0; i < n; i++) {
            if (leftChild[i] != -1) indegree[leftChild[i]]++;
            if (rightChild[i] != -1) indegree[rightChild[i]]++;
            // a node referenced by two parents already breaks the tree
            if (leftChild[i] != -1 && indegree[leftChild[i]] > 1) return false;
            if (rightChild[i] != -1 && indegree[rightChild[i]] > 1) return false;
        }

        // Step 2: there must be exactly one root (in-degree 0)
        int root = -1;
        for (int i = 0; i < n; i++) {
            if (indegree[i] == 0) {
                if (root != -1) return false;     // more than one root -> forest
                root = i;
            }
        }
        if (root == -1) return false;             // no root -> cycle among all nodes

        // Step 3: BFS from root, ensure we reach all n nodes exactly once (connected, acyclic)
        Set<Integer> visited = new HashSet<>();
        Queue<Integer> queue = new LinkedList<>();
        queue.offer(root);
        while (!queue.isEmpty()) {
            int node = queue.poll();
            if (!visited.add(node)) return false; // revisited -> cycle
            if (leftChild[node] != -1) queue.offer(leftChild[node]);
            if (rightChild[node] != -1) queue.offer(rightChild[node]);
        }
        return visited.size() == n;               // all nodes reachable from the single root
    }

    public static void main(String[] args) {
        ValidateBinaryTreeNodes sol = new ValidateBinaryTreeNodes();
        System.out.println(sol.validateBinaryTreeNodes(
                4, new int[]{1,-1,3,-1}, new int[]{2,-1,-1,-1})); // true
        System.out.println(sol.validateBinaryTreeNodes(
                2, new int[]{1,0}, new int[]{-1,-1}));            // false (cycle)
        System.out.println(sol.validateBinaryTreeNodes(
                2, new int[]{1,-1}, new int[]{-1,-1}));           // true
    }
}

/* COMPLEXITY: Time O(n), Space O(n) for in-degrees and the visited set.
   TIPS/GOTCHAS: Degree check alone is not enough; must also confirm single root + full connectivity. */
