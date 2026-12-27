/*
 * PROBLEM:
 *   A graph models pairwise relationships between vertices; an adjacency-list
 *   representation stores each vertex's neighbors, efficient for sparse graphs.
 *
 * APPROACH:
 *   - A Map from vertex -> set of adjacent vertices; a `directed` flag set once.
 *   - addVertex registers a vertex with an empty neighbor set.
 *   - addEdge links u->v (and v->u when undirected), auto-adding missing vertices.
 *   - removeEdge deletes the link(s); hasEdge checks membership.
 *   - neighbors returns the adjacency set for a vertex.
 *
 * COMPLEXITY:
 *   addVertex/addEdge/removeEdge/hasEdge: O(1) average (hash sets).
 *   Space: O(V + E).
 */
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class Graph<T> {
    private final Map<T, Set<T>> adj = new HashMap<>();
    private final boolean directed;

    public Graph(boolean directed) { this.directed = directed; }

    public void addVertex(T v) { adj.putIfAbsent(v, new HashSet<>()); }

    public void addEdge(T u, T v) {
        addVertex(u);
        addVertex(v);
        adj.get(u).add(v);
        if (!directed) adj.get(v).add(u);
    }

    public void removeEdge(T u, T v) {
        if (adj.containsKey(u)) adj.get(u).remove(v);
        if (!directed && adj.containsKey(v)) adj.get(v).remove(u);
    }

    public boolean hasEdge(T u, T v) {
        return adj.containsKey(u) && adj.get(u).contains(v);
    }

    public Set<T> neighbors(T v) {
        return adj.getOrDefault(v, new HashSet<>());
    }

    public static void main(String[] args) {
        Graph<String> g = new Graph<>(false); // undirected
        g.addEdge("A", "B");
        g.addEdge("A", "C");
        g.addEdge("B", "D");
        System.out.println("neighbors(A): " + g.neighbors("A"));
        System.out.println("hasEdge(A,B): " + g.hasEdge("A", "B"));
        System.out.println("hasEdge(B,A) [undirected]: " + g.hasEdge("B", "A"));
        g.removeEdge("A", "B");
        System.out.println("after removeEdge(A,B), hasEdge(A,B): " + g.hasEdge("A", "B"));

        Graph<Integer> dg = new Graph<>(true); // directed
        dg.addEdge(1, 2);
        System.out.println("directed hasEdge(1,2): " + dg.hasEdge(1, 2));
        System.out.println("directed hasEdge(2,1): " + dg.hasEdge(2, 1));
    }
}
