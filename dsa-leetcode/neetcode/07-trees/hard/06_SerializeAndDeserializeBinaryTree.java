/*
Problem 06: Serialize And Deserialize Binary Tree  [Trees | Hard]
LeetCode: 297 - https://leetcode.com/problems/serialize-and-deserialize-binary-tree/

--- PROBLEM STATEMENT ---
Serialization is the process of converting a data structure into a sequence of bits
so it can be stored or transmitted and reconstructed later. Design an algorithm to
serialize and deserialize a binary tree. There is no restriction on how your
serialization/deserialization algorithm should work; you just need to ensure that a
binary tree can be serialized to a string and this string can be deserialized to the
original tree structure.

Constraints:
- The number of nodes is in the range [0, 10^4].
- -1000 <= Node.val <= 1000.

Example:
  Input:  root = [1,2,3,null,null,4,5]
  Output: [1,2,3,null,null,4,5]   (after serialize -> deserialize, identical tree)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A common naive idea is to store only the in-order and pre-order (or level-order)
traversals as two lists and reconstruct from the pair. That works only when node
values are unique, and combining two traversals to rebuild is fiddly and O(n) but
error-prone with duplicates. Another naive variant stores values without any null
markers, which is ambiguous because you cannot tell tree shape apart, so it fails to
round-trip correctly.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a single pre-order DFS that explicitly records null markers fully
encodes both values and structure unambiguously, even with duplicate values. Serialize
emits the node value (or a sentinel like "#") followed by recursive left then right,
joined by a delimiter. Deserialize reads tokens in the same pre-order using a shared
queue/index: a "#" returns null, otherwise create the node, then recursively build
left then right from the remaining tokens. Both directions are O(n) time and O(n)
space; the null markers are what make the encoding reversible.
*/

import java.util.LinkedList;
import java.util.Queue;

class SerializeAndDeserializeBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    static class Codec {
        private static final String NULL = "#";
        private static final String SEP = ",";

        // Encodes a tree to a single string via pre-order DFS with null markers.
        public String serialize(TreeNode root) {
            StringBuilder sb = new StringBuilder();
            buildString(root, sb);
            return sb.toString();
        }

        private void buildString(TreeNode node, StringBuilder sb) {
            if (node == null) {
                sb.append(NULL).append(SEP); // explicit null marker preserves shape
                return;
            }
            sb.append(node.val).append(SEP);
            buildString(node.left, sb);   // pre-order: left subtree
            buildString(node.right, sb);  // then right subtree
        }

        // Decodes the string back to a tree.
        public TreeNode deserialize(String data) {
            Queue<String> tokens = new LinkedList<>();
            for (String t : data.split(SEP)) tokens.offer(t);
            return buildTree(tokens);
        }

        private TreeNode buildTree(Queue<String> tokens) {
            String t = tokens.poll();
            if (NULL.equals(t)) return null;  // null marker -> no node here
            TreeNode node = new TreeNode(Integer.parseInt(t));
            node.left = buildTree(tokens);    // rebuild in same pre-order
            node.right = buildTree(tokens);
            return node;
        }
    }

    public static void main(String[] args) {
        // Tree:    1
        //         / \
        //        2   3
        //           / \
        //          4   5
        TreeNode root = new TreeNode(1);
        root.left = new TreeNode(2);
        root.right = new TreeNode(3);
        root.right.left = new TreeNode(4);
        root.right.right = new TreeNode(5);

        Codec codec = new Codec();
        String s = codec.serialize(root);
        System.out.println("Serialized: " + s);   // 1,2,#,#,3,4,#,#,5,#,#,
        TreeNode rebuilt = codec.deserialize(s);
        System.out.println("Round-trip: " + codec.serialize(rebuilt));
        System.out.println("Match: " + s.equals(codec.serialize(rebuilt))); // true

        // Empty tree edge case.
        System.out.println("Empty: " + codec.serialize(codec.deserialize(codec.serialize(null))));
    }
}

/* COMPLEXITY: Time O(n) serialize + O(n) deserialize, Space O(n) for the string + O(h) recursion.
   TIPS/GOTCHAS: Null markers ("#") are mandatory to make pre-order reversible; serialize/deserialize
   must use the SAME traversal order, and a shared queue keeps the codec consistent across recursion. */
