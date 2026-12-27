/*
 * PROBLEM:
 *   Build a Minimum Spanning Tree (MST) of a connected, undirected, weighted
 *   graph — a subset of edges connecting all vertices with minimum total weight.
 *
 * APPROACH:
 *   - Grow the MST one vertex at a time starting from an arbitrary vertex.
 *   - A min priority queue holds candidate edges crossing the cut (frontier).
 *   - Always pull the cheapest edge that reaches a not-yet-included vertex.
 *   - Mark that vertex as inMST, record the edge, then push its outgoing edges.
 *   - Skip edges leading to vertices already in the MST.
 *
 * COMPLEXITY:
 *   Time:  O(E log E) — each edge can be pushed/popped from the PQ.
 *   Space: O(V + E) for the adjacency list and priority queue.
 */
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

public class Prim {

    static void addEdge(List<List<int[]>> adj, int u, int v, int w) {
        adj.get(u).add(new int[]{v, w});
        adj.get(v).add(new int[]{u, w});
    }

    public static void main(String[] args) {
        int n = 5;
        List<List<int[]>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());

        addEdge(adj, 0, 1, 2);
        addEdge(adj, 0, 3, 6);
        addEdge(adj, 1, 2, 3);
        addEdge(adj, 1, 3, 8);
        addEdge(adj, 1, 4, 5);
        addEdge(adj, 2, 4, 7);
        addEdge(adj, 3, 4, 9);

        boolean[] inMST = new boolean[n];
        // PQ entry: {from, to, weight}, ordered by weight.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[2] - b[2]);

        // Start from vertex 0; from = -1 means it's the root (no parent edge).
        pq.add(new int[]{-1, 0, 0});
        int totalWeight = 0;
        List<int[]> mstEdges = new ArrayList<>();

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int from = cur[0], to = cur[1], w = cur[2];
            if (inMST[to]) continue; // already connected

            inMST[to] = true;
            totalWeight += w;
            if (from != -1) mstEdges.add(new int[]{from, to, w});

            for (int[] e : adj.get(to)) {
                int next = e[0], weight = e[1];
                if (!inMST[next]) pq.add(new int[]{to, next, weight});
            }
        }

        System.out.println("MST total weight: " + totalWeight); // expect 16
        System.out.println("MST edges:");
        for (int[] e : mstEdges) {
            System.out.println("  " + e[0] + " - " + e[1] + " (w=" + e[2] + ")");
        }
    }
}
