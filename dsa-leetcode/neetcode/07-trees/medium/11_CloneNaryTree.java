/*
Problem 11: Clone N-ary Tree  [Trees | Medium]
LeetCode: 1490 - https://leetcode.com/problems/clone-n-ary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given a root of an N-ary tree, return a deep copy (clone) of the tree.
Each node in the N-ary tree contains a val (int) and a list (List[Node]) of its children.
A deep copy means every node and the overall structure must be duplicated; the clone must
not share any node references with the original.

Constraints:
  - The depth of the n-ary tree is <= 1000.
  - The total number of nodes is between [0, 10^4].
  - Values are not necessarily unique (so you cannot key copies by value).

Example:
  Input:  root = [1, null, 3, 2, 4, null, 5, 6]   (1 has children 3,2,4; 3 has children 5,6)
  Output: a brand-new tree identical in shape and values to the input.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive temptation is to use a hash map from original node -> cloned node to handle
shared references (like clone-graph). For a TREE there are no shared nodes or cycles, so
that map is unnecessary overhead. The brute approach (map + traversal) is still O(n) time
but uses O(n) extra space for the map on top of the recursion stack.

--- OPTIMAL (how I'd explain it in an interview) ---
Because a tree has no cycles and no shared children, a plain recursive DFS suffices: create
a new node with the same value, then recurse on each child and attach the cloned children.
No visited-map is needed. Time is O(n) visiting each node once; space is O(h) recursion stack
where h is the tree height (up to O(n) for a degenerate/very deep tree).
*/

import java.util.ArrayList;
import java.util.List;

class CloneNaryTree {

    // N-ary tree node definition.
    static class Node {
        public int val;
        public List<Node> children;
        public Node() { children = new ArrayList<>(); }
        public Node(int val) { this.val = val; children = new ArrayList<>(); }
        public Node(int val, List<Node> children) { this.val = val; this.children = children; }
    }

    public Node cloneTree(Node root) {
        if (root == null) return null;              // base case: nothing to clone
        Node copy = new Node(root.val);             // new node, same value
        for (Node child : root.children) {          // recurse into each child
            copy.children.add(cloneTree(child));    // attach the cloned subtree
        }
        return copy;
    }

    public static void main(String[] args) {
        CloneNaryTree sol = new CloneNaryTree();

        // Build: 1 -> [3, 2, 4]; 3 -> [5, 6]
        Node n5 = new Node(5), n6 = new Node(6);
        Node n3 = new Node(3, new ArrayList<>(List.of(n5, n6)));
        Node n2 = new Node(2), n4 = new Node(4);
        Node root = new Node(1, new ArrayList<>(List.of(n3, n2, n4)));

        Node cloned = sol.cloneTree(root);

        // Verify deep copy: same values, but different object references.
        System.out.println("Root val equal: " + (cloned.val == root.val));            // true
        System.out.println("Root is different object: " + (cloned != root));          // true
        System.out.println("First child val: " + cloned.children.get(0).val);         // 3
        System.out.println("Grandchild val: " + cloned.children.get(0).children.get(1).val); // 6
        System.out.println("Grandchild is different object: " + (cloned.children.get(0).children.get(0) != n5)); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(h) recursion stack (O(n) worst case for a deep tree).
   TIPS/GOTCHAS: No visited map needed for a tree (no cycles/shared nodes). Don't key clones
   by value since values can repeat. Always allocate a fresh children list per cloned node. */
