/*
Problem 13: Diameter of N-Ary Tree  [Trees | Medium]
LeetCode: 1522 - https://leetcode.com/problems/diameter-of-n-ary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a root of an N-ary tree, compute the length of the diameter of the tree.
The diameter is the length (number of EDGES) of the longest path between any two nodes.
This path may or may not pass through the root.

Constraints:
  - Depth of the N-ary tree is <= 1000.
  - Total number of nodes is in [1, 10^4].

Example:
  Input:  root = [1, null, 3, 2, 4, null, 5, 6]  (1->[3,2,4], 3->[5,6])
  Output: 3
  Explanation: longest path is 5 -> 3 -> 1 -> 2 (or 5->3->1->4), which has 3 edges.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every node, compute the height of each of its children's subtrees independently, then the
longest path "through" that node is the sum of its two tallest child-heights (+2 edges, or +1
per child branch). Recomputing heights from scratch at each node leads to repeated work and is
roughly O(n^2) time in the worst case, with O(h) stack space.

--- OPTIMAL (how I'd explain it in an interview) ---
Do a single post-order DFS that returns each node's height (longest downward edge-path to a
leaf). At each node, track the two largest child heights; the candidate diameter through this
node is (top1 + top2) where each child height already counts the edge from node to that child.
Keep a global max of all such candidates. Return that node's own height (1 + best child height)
to its parent. This visits each node once: O(n) time, O(h) recursion-stack space.
*/

import java.util.ArrayList;
import java.util.List;

class DiameterOfNAryTree {

    static class Node {
        public int val;
        public List<Node> children;
        public Node() { children = new ArrayList<>(); }
        public Node(int val) { this.val = val; children = new ArrayList<>(); }
        public Node(int val, List<Node> children) { this.val = val; this.children = children; }
    }

    private int diameter = 0; // global best (in edges)

    public int diameter(Node root) {
        diameter = 0;
        height(root);
        return diameter;
    }

    // Returns the height of the subtree at 'node' measured in EDGES (a single node has height 0).
    private int height(Node node) {
        int top1 = 0, top2 = 0; // two largest child path-lengths counting the connecting edge
        for (Node child : node.children) {
            int childPath = height(child) + 1; // +1 for the edge node->child
            if (childPath > top1) {            // bubble into top1/top2
                top2 = top1;
                top1 = childPath;
            } else if (childPath > top2) {
                top2 = childPath;
            }
        }
        // Path through this node uses its two best branches.
        diameter = Math.max(diameter, top1 + top2);
        return top1; // longest single downward path from this node
    }

    public static void main(String[] args) {
        DiameterOfNAryTree sol = new DiameterOfNAryTree();

        // 1 -> [3, 2, 4]; 3 -> [5, 6]
        Node n5 = new Node(5), n6 = new Node(6);
        Node n3 = new Node(3, new ArrayList<>(List.of(n5, n6)));
        Node n2 = new Node(2), n4 = new Node(4);
        Node root = new Node(1, new ArrayList<>(List.of(n3, n2, n4)));

        System.out.println("Diameter: " + sol.diameter(root)); // 3

        // Single chain: 1 -> 2 -> 3 -> 4 (3 edges)
        Node c4 = new Node(4);
        Node c3 = new Node(3, new ArrayList<>(List.of(c4)));
        Node c2 = new Node(2, new ArrayList<>(List.of(c3)));
        Node c1 = new Node(1, new ArrayList<>(List.of(c2)));
        System.out.println("Chain diameter: " + sol.diameter(c1)); // 3
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack.
   TIPS/GOTCHAS: Diameter counts EDGES, not nodes. Track the TWO best child branches (not just
   the max) because the longest path can bend through a node. Update the global max BEFORE returning. */
