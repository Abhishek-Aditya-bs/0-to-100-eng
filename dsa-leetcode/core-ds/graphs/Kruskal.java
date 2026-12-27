/*
 * PROBLEM:
 *   Build a Minimum Spanning Tree (MST) of a connected, undirected, weighted
 *   graph by greedily selecting the cheapest edges that don't form a cycle.
 *
 * APPROACH:
 *   - Sort all edges by ascending weight.
 *   - Use a Union-Find (Disjoint Set Union) to track connected components.
 *   - Scan edges; add an edge to the MST only if its endpoints are in
 *     different components (otherwise it would create a cycle).
 *   - Union the two components after accepting an edge.
 *   - Stop once V-1 edges have been chosen.
 *
 * COMPLEXITY:
 *   Time:  O(E log E) — dominated by sorting the edges.
 *   Space: O(V) for the union-find parent/rank arrays.
 */
import java.util.Arrays;

public class Kruskal {

    // Inline Union-Find with path compression + union by rank.
    static class UnionFind {
        int[] parent, rank;

        UnionFind(int n) {
            parent = new int[n];
            rank = new int[n];
            for (int i = 0; i < n; i++) parent[i] = i;
        }

        int find(int x) {
            if (parent[x] != x) parent[x] = find(parent[x]); // path compression
            return parent[x];
        }

        boolean union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return false; // already connected -> cycle
            if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; }
            parent[rb] = ra;
            if (rank[ra] == rank[rb]) rank[ra]++;
            return true;
        }
    }

    public static void main(String[] args) {
        int n = 5;
        // edges: {u, v, weight}
        int[][] edges = {
            {0, 1, 2},
            {0, 3, 6},
            {1, 2, 3},
            {1, 3, 8},
            {1, 4, 5},
            {2, 4, 7},
            {3, 4, 9}
        };

        Arrays.sort(edges, (a, b) -> a[2] - b[2]);

        UnionFind uf = new UnionFind(n);
        int totalWeight = 0;
        int chosen = 0;

        System.out.println("MST edges:");
        for (int[] e : edges) {
            if (chosen == n - 1) break;
            if (uf.union(e[0], e[1])) {
                totalWeight += e[2];
                chosen++;
                System.out.println("  " + e[0] + " - " + e[1] + " (w=" + e[2] + ")");
            }
        }
        System.out.println("MST total weight: " + totalWeight); // expect 16
    }
}
