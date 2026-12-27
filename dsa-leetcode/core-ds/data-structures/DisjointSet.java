/*
 * PROBLEM:
 *   A disjoint-set (union-find) tracks elements partitioned into groups and
 *   answers "are x and y connected?" while supporting fast merges of groups.
 *
 * APPROACH:
 *   - parent[] points each element toward its set representative; rank[] bounds tree height.
 *   - find follows parents to the root, applying path compression so future lookups are flatter.
 *   - union finds both roots and attaches the lower-rank tree under the higher (union by rank).
 *   - connected compares roots; count tracks the number of distinct sets.
 *
 * COMPLEXITY:
 *   find/union/connected: near O(1) amortized (inverse Ackermann). Space: O(n).
 */
public class DisjointSet {
    private final int[] parent;
    private final int[] rank;
    private int count;

    public DisjointSet(int n) {
        parent = new int[n];
        rank = new int[n];
        count = n;
        for (int i = 0; i < n; i++) parent[i] = i;
    }

    public int find(int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]]; // path compression (halving)
            x = parent[x];
        }
        return x;
    }

    public void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra == rb) return;
        if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; }
        parent[rb] = ra;
        if (rank[ra] == rank[rb]) rank[ra]++;
        count--;
    }

    public boolean connected(int a, int b) { return find(a) == find(b); }

    public int count() { return count; }

    public static void main(String[] args) {
        DisjointSet ds = new DisjointSet(6); // elements 0..5
        ds.union(0, 1);
        ds.union(1, 2);
        ds.union(3, 4);
        System.out.println("connected(0,2): " + ds.connected(0, 2));
        System.out.println("connected(0,3): " + ds.connected(0, 3));
        System.out.println("connected(3,4): " + ds.connected(3, 4));
        System.out.println("set count: " + ds.count()); // {0,1,2} {3,4} {5} -> 3
        ds.union(2, 4);
        System.out.println("after union(2,4) connected(0,3): " + ds.connected(0, 3));
        System.out.println("set count: " + ds.count()); // {0,1,2,3,4} {5} -> 2
    }
}
