/*
 * PROBLEM:
 *   Compute the shortest path distance from a single source to all other
 *   vertices in a weighted graph with non-negative edge weights.
 *
 * APPROACH:
 *   - Maintain a dist[] array initialized to infinity, dist[source] = 0.
 *   - Use a min priority queue ordered by current known distance.
 *   - Repeatedly pop the closest unsettled vertex and relax its outgoing edges.
 *   - Relaxation: if dist[u] + weight < dist[v], update dist[v] and push v.
 *   - Skip stale PQ entries whose stored distance exceeds the current dist[].
 *
 * COMPLEXITY:
 *   Time:  O((V + E) log V) with a binary-heap priority queue.
 *   Space: O(V + E) for the adjacency list, dist array, and the PQ.
 */
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

public class Dijkstra {

    // edge: {neighbor, weight}
    static int[] dijkstra(List<List<int[]>> adj, int source) {
        int n = adj.size();
        int[] dist = new int[n];
        Arrays.fill(dist, Integer.MAX_VALUE);
        dist[source] = 0;

        // PQ holds {vertex, distance}, ordered by distance.
        PriorityQueue<int[]> pq = new PriorityQueue<>((a, b) -> a[1] - b[1]);
        pq.add(new int[]{source, 0});

        while (!pq.isEmpty()) {
            int[] cur = pq.poll();
            int u = cur[0], d = cur[1];
            if (d > dist[u]) continue; // stale entry

            for (int[] e : adj.get(u)) {
                int v = e[0], w = e[1];
                if (dist[u] != Integer.MAX_VALUE && dist[u] + w < dist[v]) {
                    dist[v] = dist[u] + w;
                    pq.add(new int[]{v, dist[v]});
                }
            }
        }
        return dist;
    }

    static void addEdge(List<List<int[]>> adj, int u, int v, int w) {
        adj.get(u).add(new int[]{v, w});
        adj.get(v).add(new int[]{u, w}); // undirected
    }

    public static void main(String[] args) {
        int n = 5;
        List<List<int[]>> adj = new ArrayList<>();
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());

        addEdge(adj, 0, 1, 4);
        addEdge(adj, 0, 2, 1);
        addEdge(adj, 2, 1, 2);
        addEdge(adj, 1, 3, 1);
        addEdge(adj, 2, 3, 5);
        addEdge(adj, 3, 4, 3);

        int[] dist = dijkstra(adj, 0);
        System.out.println("Shortest distances from source 0:");
        for (int i = 0; i < n; i++) {
            System.out.println("  to " + i + " = " + dist[i]);
        }
        // expected: 0->0=0, 0->1=3, 0->2=1, 0->3=4, 0->4=7
    }
}
