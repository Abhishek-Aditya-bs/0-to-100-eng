/*
Problem 12: Find Root of N-Ary Tree  [Trees | Medium]
LeetCode: 1506 - https://leetcode.com/problems/find-root-of-n-ary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given all the nodes of an N-ary tree as an array of Node objects, where each node has
a unique value. Return the root of the N-ary tree (the one node that is no other node's child).
The nodes are given in arbitrary order (shuffled).

Follow-up: Could you do this in O(n) time and O(1) extra space (besides the input array)?

Constraints:
  - The total number of nodes is between [1, 5*10^4].
  - Each node has a unique value.

Example:
  Input:  tree = [1, null, 3, 2, 4, null, 5, 6]  (serialized; given to us as the list of Node objects)
  Output: the Node whose val == 1 (the root).

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Collect every node that appears as somebody's child into a HashSet, then scan all nodes and
return the one not in that set — that node is the root. This is correct and O(n) time, but it
uses O(n) extra space for the set, which fails the follow-up's O(1)-space requirement.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a value-sum trick. Every node value appears exactly once as a "node" we iterate over, and
every non-root value appears exactly once as a "child". XOR (or sum) all node values, then XOR
(or sum) all child values; the root is the only value that does not cancel out. So accumulate
sum(all node.val) - sum(all child.val) — the leftover equals the root's value. Then find and
return the node with that value. This is O(n) time and O(1) extra space.
*/

import java.util.ArrayList;
import java.util.List;

class FindRootOfNAryTree {

    static class Node {
        public int val;
        public List<Node> children;
        public Node() { children = new ArrayList<>(); }
        public Node(int val) { this.val = val; children = new ArrayList<>(); }
        public Node(int val, List<Node> children) { this.val = val; this.children = children; }
    }

    public Node findRoot(List<Node> tree) {
        long sum = 0;                       // running signed accumulator
        for (Node node : tree) {
            sum += node.val;                // add every node's value once
            for (Node child : node.children) {
                sum -= child.val;           // subtract each value when seen as a child
            }
        }
        // Only the root's value is added but never subtracted -> sum == root.val
        for (Node node : tree) {
            if (node.val == sum) return node;
        }
        return null; // unreachable for a valid tree
    }

    public static void main(String[] args) {
        FindRootOfNAryTree sol = new FindRootOfNAryTree();

        // Build: 1 -> [3, 2, 4]; 3 -> [5, 6]; root value is 1
        Node n5 = new Node(5), n6 = new Node(6);
        Node n3 = new Node(3, new ArrayList<>(List.of(n5, n6)));
        Node n2 = new Node(2), n4 = new Node(4);
        Node root = new Node(1, new ArrayList<>(List.of(n3, n2, n4)));

        // Shuffled list of all nodes (root is NOT first).
        List<Node> tree = new ArrayList<>(List.of(n5, n2, root, n6, n4, n3));

        Node found = sol.findRoot(tree);
        System.out.println("Found root val: " + found.val);             // 1
        System.out.println("Is original root object: " + (found == root)); // true
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra.
   TIPS/GOTCHAS: The sum/XOR trick relies on each non-root value being counted exactly twice
   (once as node, once as child) and cancelling. Use long (or XOR) to avoid overflow on large inputs. */
