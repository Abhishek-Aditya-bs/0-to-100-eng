/*
Problem 06: Clone Graph  [Graphs | Medium]
LeetCode: 133 - https://leetcode.com/problems/clone-graph/

--- PROBLEM STATEMENT ---
Given a reference of a node in a connected undirected graph, return a DEEP COPY (clone) of
the graph. Each node contains an int val (1..N, unique) and a List<Node> of its neighbors.
The graph is connected and all nodes are reachable from the given node. The returned clone
must be entirely independent (new Node objects) but structurally identical.
Constraints: 0 <= number of nodes <= 100, 1 <= Node.val <= 100, no repeated edges, no
self-loops. If the input is null, return null.

Example:
  Input: adjList = [[2,4],[1,3],[2,4],[1,3]]  (node1<->2, 2<->3, 3<->4, 4<->1)
  Output: a clone whose adjacency list equals [[2,4],[1,3],[2,4],[1,3]].

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A first instinct is to copy nodes without tracking what's already cloned, but that infinitely
recurses on cycles (this is a cyclic undirected graph) and duplicates shared neighbors. To
make it terminate you must remember which originals have been cloned. So any correct approach
inherently needs an original->clone map; "brute force" without it simply does not work here.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a hash map from original Node -> its clone to guarantee each node is cloned exactly once
and to break cycles. Traverse with DFS (or BFS): create the clone for the current node, store
it in the map, then recurse on each neighbor, looking it up in the map first and cloning it if
absent, and wire the cloned neighbor into the current clone's neighbor list. Every node and
edge is visited once, giving O(V + E) time and O(V) space.
*/

import java.util.*;

class CloneGraph {
    // Definition for a graph Node (as provided by LeetCode)
    static class Node {
        public int val;
        public List<Node> neighbors;
        public Node(int val) { this.val = val; this.neighbors = new ArrayList<>(); }
    }

    private final Map<Node, Node> seen = new HashMap<>(); // original -> clone

    public Node cloneGraph(Node node) {
        if (node == null) return null;
        if (seen.containsKey(node)) return seen.get(node); // already cloned -> reuse

        Node copy = new Node(node.val); // create clone before recursing (breaks cycles)
        seen.put(node, copy);
        for (Node nei : node.neighbors)
            copy.neighbors.add(cloneGraph(nei)); // recursively clone/link each neighbor
        return copy;
    }

    public static void main(String[] args) {
        // Build square graph: 1-2-3-4-1
        Node n1 = new Node(1), n2 = new Node(2), n3 = new Node(3), n4 = new Node(4);
        n1.neighbors = new ArrayList<>(List.of(n2, n4));
        n2.neighbors = new ArrayList<>(List.of(n1, n3));
        n3.neighbors = new ArrayList<>(List.of(n2, n4));
        n4.neighbors = new ArrayList<>(List.of(n1, n3));

        Node clone = new CloneGraph().cloneGraph(n1);
        // Verify independence + structure: print clone's node1 neighbors
        System.out.print("Clone of node1, is new object: " + (clone != n1) + "; neighbors: ");
        for (Node nb : clone.neighbors) System.out.print(nb.val + " ");
        System.out.println(); // expected: true; neighbors: 2 4
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V) for the map plus recursion stack.
   TIPS/GOTCHAS: Put the clone into the map BEFORE recursing into neighbors, otherwise cycles
   cause infinite recursion. Handle null input. A shared map instance must reset per-clone if
   reused; here we create one map per CloneGraph instance. */
