/*
 * PROBLEM:
 *   Produce a topological ordering of a Directed Acyclic Graph (DAG): a linear
 *   order of vertices such that every edge u -> v has u appearing before v.
 *
 * APPROACH (Kahn's algorithm, BFS):
 *   - Compute the in-degree (incoming edge count) of every vertex.
 *   - Seed a queue with all vertices having in-degree 0 (no prerequisites).
 *   - Repeatedly pop a vertex, append it to the order, and decrement the
 *     in-degree of each neighbor; enqueue any neighbor that drops to 0.
 *   - If the produced order covers all vertices, it's valid; otherwise a cycle
 *     exists and no topological order is possible.
 *   - DFS variant: post-order finish times reversed also yields a valid order.
 *
 * COMPLEXITY:
 *   Time:  O(V + E) — each vertex and edge processed once.
 *   Space: O(V + E) for the adjacency list, in-degree array, and queue.
 */
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

public class TopologicalSort {

    static List<Integer> topoSort(int n, List<List<Integer>> adj) {
        int[] inDegree = new int[n];
        for (int u = 0; u < n; u++) {
            for (int v : adj.get(u)) inDegree[v]++;
        }

        Queue<Integer> queue = new ArrayDeque<>();
        for (int i = 0; i < n; i++) {
            if (inDegree[i] == 0) queue.add(i);
        }

        List<Integer> order = new ArrayList<>();
        while (!queue.isEmpty()) {
            int u = queue.poll();
            order.add(u);
            for (int v : adj.get(u)) {
                if (--inDegree[v] == 0) queue.add(v);
            }
        }

        if (order.size() != n) {
            throw new IllegalStateException("Graph has a cycle; no topological order exists.");
        }
        return order;
    }

    static void addEdge(List<List<Integer>> adj, int u, int v) {
        adj.get(u).add(v); // directed edge u -> v
    }

    public static void main(String[] args) {
        int n = 6;
        List<List<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());

        // 5 -> 2, 5 -> 0, 4 -> 0, 4 -> 1, 2 -> 3, 3 -> 1
        addEdge(adj, 5, 2);
        addEdge(adj, 5, 0);
        addEdge(adj, 4, 0);
        addEdge(adj, 4, 1);
        addEdge(adj, 2, 3);
        addEdge(adj, 3, 1);

        List<Integer> order = topoSort(n, adj);
        System.out.println("Topological order: " + order);
        // one valid order: [4, 5, 2, 0, 3, 1]
    }
}
