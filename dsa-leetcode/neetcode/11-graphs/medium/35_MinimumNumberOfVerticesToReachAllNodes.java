/*
Problem 35: Minimum Number of Vertices to Reach all Nodes  [Graphs | Medium]
LeetCode: 1557 - https://leetcode.com/problems/minimum-number-of-vertices-to-reach-all-nodes/

--- PROBLEM STATEMENT ---
Given a Directed Acyclic Graph (DAG) with n nodes labeled 0..n-1 and a list of
directed edges edges[i] = [from, to], find the smallest set of vertices from
which all nodes in the graph are reachable. It is guaranteed a unique minimal
solution exists; return it in any order.

Constraints:
- 2 <= n <= 10^5
- 1 <= edges.length <= min(10^5, n*(n-1)/2)
- edges[i] = [from_i, to_i], no duplicate edges.

Example:
Input: n = 6, edges = [[0,1],[0,2],[2,5],[3,4],[4,2]]
Output: [0,3]
(0 reaches 1,2,5; 3 reaches 4 then 2,5. Nodes 0 and 3 have no incoming edges.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could try every subset of vertices and BFS from them to check full coverage,
which is exponential and hopeless. A slightly better naive approach: from each
vertex run a reachability traversal and then solve a set-cover, but set-cover is
NP-hard in general. For this DAG-specific problem these heavy approaches are both
unnecessary and far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: a node with at least one incoming edge can always be reached from
some other node, so it never NEEDS to be in our starting set. Conversely, a node
with zero incoming edges (in-degree 0) cannot be reached from anywhere else, so
it MUST be included. Since the graph is a DAG, picking exactly all in-degree-0
nodes is both necessary and sufficient to reach everything. So I just count
in-degrees and return every node whose in-degree is 0. This is O(V+E) time.
*/

import java.util.*;

class MinimumNumberOfVerticesToReachAllNodes {

    public static List<Integer> findSmallestSetOfVertices(int n, List<List<Integer>> edges) {
        boolean[] hasIncoming = new boolean[n]; // marks any node that is a destination

        // Any node appearing as a 'to' has an incoming edge.
        for (List<Integer> e : edges) {
            hasIncoming[e.get(1)] = true;
        }

        // Nodes with no incoming edge are exactly the required sources.
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!hasIncoming[i]) result.add(i);
        }
        return result;
    }

    public static void main(String[] args) {
        List<List<Integer>> edges = Arrays.asList(
            Arrays.asList(0,1), Arrays.asList(0,2), Arrays.asList(2,5),
            Arrays.asList(3,4), Arrays.asList(4,2)
        );
        System.out.println("Sources: " + findSmallestSetOfVertices(6, edges)); // [0, 3]

        List<List<Integer>> edges2 = Arrays.asList(
            Arrays.asList(0,1), Arrays.asList(2,1), Arrays.asList(3,1),
            Arrays.asList(1,4), Arrays.asList(2,4)
        );
        System.out.println("Sources: " + findSmallestSetOfVertices(5, edges2)); // [0, 2, 3]
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V).
   TIPS/GOTCHAS: The DAG guarantee is what makes "all in-degree-0 nodes" correct;
   with cycles a strongly-connected component could have no entry point and you'd
   need to handle it differently. You only need a boolean, not a full in-degree count. */
