/*
Problem 03: Encode N-ary Tree to Binary Tree  [Trees | Hard]
LeetCode: 431 - https://leetcode.com/problems/encode-n-ary-tree-to-binary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design an algorithm to encode an N-ary tree into a binary tree and decode the
binary tree back to the original N-ary tree. An N-ary tree is a rooted tree in
which each node has no more than N children; there is no restriction on N.
You only need to guarantee that an N-ary tree can be encoded to a binary tree and
this binary tree can be decoded to the original N-ary tree structure.

Constraints:
- The number of nodes is in the range [0, 10^4].
- 0 <= Node.val <= 10^4.
- The height of the n-ary tree is less than or equal to 1000.
- Do not use class member/global/static variables (stateless codec).

Example:
  Input:  N-ary [1 [3[5 6] 2 4]]
  Output: same N-ary tree after encode -> decode round-trips identically.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive route is to serialize the N-ary tree to a string (storing child counts),
embed that string into a binary tree somehow, and reverse it. But threading a
linear string through a binary structure is awkward and loses the point of the
exercise, which is a direct structural mapping. It would still be O(n) but adds
parsing overhead and is harder to reason about than a clean structural transform.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: use the classic "left-child / right-sibling" representation. For each
N-ary node, its FIRST child becomes the LEFT child in the binary tree, and every
subsequent sibling is chained down the RIGHT pointers. So binary.left points to the
head of the children list, and binary.right points to the next sibling. Encoding is
a DFS that links the first child to .left and chains remaining children via .right;
decoding walks .left to recover the first child then follows .right to collect all
siblings back into a children list. This is a bijective O(n) transform with O(h)
recursion space and no extra serialization.
*/

import java.util.ArrayList;
import java.util.List;

class EncodeNaryTreeToBinaryTree {

    // N-ary node.
    static class Node {
        public int val;
        public List<Node> children;
        public Node() { children = new ArrayList<>(); }
        public Node(int v) { val = v; children = new ArrayList<>(); }
    }

    // Binary node.
    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    static class Codec {
        // Encodes n-ary tree to binary tree using left-child / right-sibling.
        public TreeNode encode(Node root) {
            if (root == null) return null;
            TreeNode bRoot = new TreeNode(root.val);
            if (!root.children.isEmpty()) {
                // First child becomes the LEFT child of the binary node.
                bRoot.left = encode(root.children.get(0));
            }
            // Chain remaining children as a RIGHT-sibling linked list under the first child.
            TreeNode cur = bRoot.left;
            for (int i = 1; i < root.children.size(); i++) {
                cur.right = encode(root.children.get(i));
                cur = cur.right;
            }
            return bRoot;
        }

        // Decodes binary tree back to the original n-ary tree.
        public Node decode(TreeNode root) {
            if (root == null) return null;
            Node nRoot = new Node(root.val);
            // .left is the head of the children's sibling chain.
            TreeNode cur = root.left;
            while (cur != null) {
                nRoot.children.add(decode(cur)); // recover each child
                cur = cur.right;                 // walk to next sibling
            }
            return nRoot;
        }
    }

    // Helper to stringify an n-ary tree in pre-order for comparison.
    static String show(Node node) {
        if (node == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(node.val).append('(');
        for (Node c : node.children) sb.append(show(c)).append(' ');
        sb.append(')');
        return sb.toString();
    }

    public static void main(String[] args) {
        // Build:        1
        //            / | \
        //           3  2  4
        //          / \
        //         5   6
        Node root = new Node(1);
        Node n3 = new Node(3);
        n3.children.add(new Node(5));
        n3.children.add(new Node(6));
        root.children.add(n3);
        root.children.add(new Node(2));
        root.children.add(new Node(4));

        Codec codec = new Codec();
        TreeNode binary = codec.encode(root);
        Node back = codec.decode(binary);
        System.out.println("Original : " + show(root));
        System.out.println("Decoded  : " + show(back));
        System.out.println("Match: " + show(root).equals(show(back))); // true
    }
}

/* COMPLEXITY: Time O(n) encode + O(n) decode, Space O(h) recursion (h = n-ary tree height).
   TIPS/GOTCHAS: Remember the mapping is "first child -> left, next siblings -> right chain";
   when decoding, follow .right to gather ALL children, not just the first one. */
