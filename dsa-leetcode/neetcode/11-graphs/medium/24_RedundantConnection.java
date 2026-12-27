/*
Problem 24: Redundant Connection  [Graphs | Medium]
LeetCode: 684 - https://leetcode.com/problems/redundant-connection/

--- PROBLEM STATEMENT ---
A tree is an undirected graph that is connected and acyclic. You are given a graph that
started as a tree with n nodes labeled 1..n, with one extra edge added. The added edge has
two different vertices and is not already present. The resulting graph is given as a 2D array
edges of length n where edges[i] = [a, b]. Return the edge that can be removed so that the
result is a tree of n nodes. If multiple answers exist, return the one that occurs LAST in
the input.
Constraints: n == edges.length, 3 <= n <= 1000, 1 <= a < b <= n, no repeated edges, the
graph is connected.

Example:
  Input: edges = [[1,2],[1,3],[2,3]]
  Output: [2,3]
  (Removing [2,3] leaves a valid tree.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each edge (tried from last to first), remove it and check whether the remaining n-1
edges still form a connected acyclic graph (a tree) via DFS/BFS. The first edge whose
removal yields a tree is the answer. Each connectivity check is O(n), and we may try up to
n edges, so this is O(n^2) time with O(n) space. It re-traverses the whole graph repeatedly,
which is unnecessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Use Union-Find and process edges in input order. For each edge, try to union its endpoints:
if they are already in the same set, this edge closes a cycle and is exactly the redundant
edge to return. Because the graph is a tree plus one edge, the FIRST edge that fails to
merge (endpoints already connected) is the last one completing a cycle, satisfying the
"return the last occurring" rule. With path compression this is ~O(n) time, O(n) space.
*/

class RedundantConnection {
    private int[] parent;

    public int[] findRedundantConnection(int[][] edges) {
        int n = edges.length;
        parent = new int[n + 1]; // nodes are 1-indexed
        for (int i = 1; i <= n; i++) parent[i] = i;

        for (int[] e : edges) {
            // if both endpoints already share a root, this edge forms a cycle -> redundant
            if (find(e[0]) == find(e[1])) return e;
            union(e[0], e[1]);
        }
        return new int[0]; // problem guarantees an answer
    }

    private int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]]; // path compression
            x = parent[x];
        }
        return x;
    }

    private void union(int a, int b) {
        parent[find(a)] = find(b);
    }

    public static void main(String[] args) {
        RedundantConnection sol = new RedundantConnection();
        int[] r1 = sol.findRedundantConnection(new int[][]{{1,2},{1,3},{2,3}});
        System.out.println(r1[0] + "," + r1[1]); // expected 2,3
        int[] r2 = sol.findRedundantConnection(new int[][]{{1,2},{2,3},{3,4},{1,4},{1,5}});
        System.out.println(r2[0] + "," + r2[1]); // expected 1,4
    }
}

/* COMPLEXITY: Time ~O(n * alpha(n)), Space O(n).
   TIPS/GOTCHAS: Nodes are 1-indexed (size n+1 array). Process edges in given order so the
   first cycle-closing edge is naturally the "last occurring" valid answer. */
