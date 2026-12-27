/*
Problem 02: Serialize and Deserialize N-ary Tree  [Trees | Hard]
LeetCode: 428 - https://leetcode.com/problems/serialize-and-deserialize-n-ary-tree/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Serialization is converting a data structure into a string so it can be stored or
transmitted and later reconstructed. Design an algorithm to serialize and
deserialize an N-ary tree (a rooted tree where each node has 0 or more children).
There is no restriction on how the algorithm should work; you only need to ensure
that an N-ary tree can be serialized to a string and this string can be
deserialized back to the original tree structure.

Constraints:
- The number of nodes is in the range [0, 10^4].
- 0 <= Node.val <= 10^4.
- The height of the n-ary tree is less than or equal to 1000.
- Do not use class member/global/static variables to store state (stateless codec).

Example:
  Input:  root = [1 [3[5 6] 2 4]]   (root 1 with children 3,2,4; 3 has children 5,6)
  Output: the same tree after serialize -> deserialize round-trips identically.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would store, for every node, its value plus an explicit list of
child values and then try to rebuild by searching for matching values. The trouble
is values may repeat, so matching by value is ambiguous; you would need extra
bookkeeping like unique ids per node and an adjacency map, then a second pass to
wire children to parents. That works but is clunky, roughly O(n) time with O(n)
space, and easy to get wrong with duplicate values.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: encode the child count alongside each value so deserialization knows
exactly how many children to read for each node. I do a pre-order DFS emitting
"val childCount" for every node; because the count tells the reader where each
node's children end, the structure is fully recoverable without ids. Deserialize
reads tokens in the same pre-order using a shared index/queue: read a value and a
count, then recursively build exactly that many children. This is O(n) time and
O(h) recursion space and handles duplicate values cleanly.
*/

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

class SerializeAndDeserializeNaryTree {

    // N-ary tree node definition (as given by LeetCode).
    static class Node {
        public int val;
        public List<Node> children;
        public Node() { children = new ArrayList<>(); }
        public Node(int v) { val = v; children = new ArrayList<>(); }
        public Node(int v, List<Node> c) { val = v; children = c; }
    }

    static class Codec {
        // Encodes a tree to a single string: pre-order with "val,childCount," per node.
        public String serialize(Node root) {
            StringBuilder sb = new StringBuilder();
            dfsSerialize(root, sb);
            return sb.toString();
        }

        private void dfsSerialize(Node node, StringBuilder sb) {
            if (node == null) return;
            // Emit value then how many children follow, so the reader knows the arity.
            sb.append(node.val).append(',').append(node.children.size()).append(',');
            for (Node child : node.children) {
                dfsSerialize(child, sb);
            }
        }

        // Decodes the encoded string back to a tree.
        public Node deserialize(String data) {
            if (data == null || data.isEmpty()) return null;
            // Tokens alternate as value, count, value, count, ... in pre-order.
            Queue<String> tokens = new LinkedList<>();
            for (String t : data.split(",")) tokens.offer(t);
            return dfsDeserialize(tokens);
        }

        private Node dfsDeserialize(Queue<String> tokens) {
            if (tokens.isEmpty()) return null;
            int val = Integer.parseInt(tokens.poll());      // node value
            int childCount = Integer.parseInt(tokens.poll()); // exact child count
            Node node = new Node(val);
            for (int i = 0; i < childCount; i++) {
                // Each child consumes its own value+count+subtree from the queue.
                node.children.add(dfsDeserialize(tokens));
            }
            return node;
        }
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
        String s = codec.serialize(root);
        System.out.println("Serialized: " + s);           // 1,3,3,2,5,0,6,0,2,0,4,0,
        Node rebuilt = codec.deserialize(s);
        System.out.println("Round-trip serialize: " + codec.serialize(rebuilt));
        System.out.println("Match: " + s.equals(codec.serialize(rebuilt))); // true
    }
}

/* COMPLEXITY: Time O(n) for both serialize and deserialize, Space O(n) for the string + O(h) recursion.
   TIPS/GOTCHAS: Storing child COUNT per node is what removes ambiguity (duplicate values are fine);
   keep the codec stateless (use a shared queue/index, not static fields). */
