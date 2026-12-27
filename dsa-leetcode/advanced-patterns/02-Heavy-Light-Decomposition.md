# Pattern 02: Heavy-Light Decomposition (HLD)

**Heavy-Light Decomposition (HLD)** is a technique to partition the vertices of any arbitrary tree of size $N$ into a set of disjoint paths (called **heavy chains**). By assigning depth-first search (DFS) traversal indices along these chains, any tree path between nodes $u$ and $v$ can be broken into at most **$O(\log N)$ contiguous 1D subsegments**.

This allows combining tree path updates and path queries with data structures like **Segment Trees** or **Binary Indexed Trees (BIT)** in **$O(\log^2 N)$** time, and subtree queries in **$O(\log N)$** time.

---

## 1. First-Principles Intuition

### The Bottleneck with Trees
On a 1D array, a Segment Tree gives $O(\log N)$ range queries and updates.
On a general tree, paths between arbitrary nodes $u$ and $v$ are non-linear and fork across branches. 

| Method | Path Aggregation (Sum/Max) | Path Modification (Range Add) | Subtree Query / Update |
|---|---|---|---|
| **Simple DFS / BFS** | $O(N)$ | $O(N)$ | $O(N)$ |
| **Binary Lifting (LCA)** | $O(\log N)$ (Static only) | $O(N)$ (Cannot do range updates) | $O(N)$ |
| **Euler Tour + Fenwick** | $O(\log N)$ (Subtree only) | $O(\log N)$ (Point updates only) | $O(\log N)$ |
| **Heavy-Light Decomposition (HLD)** | **$O(\log^2 N)$** | **$O(\log^2 N)$** | **$O(\log N)$** |

---

## 2. Heavy vs. Light Edges: The Core Invariant

For each node $u$ with children $v \in \text{children}(u)$:
1. Let $\text{size}(v)$ be the number of nodes in the subtree rooted at $v$.
2. **Heavy Edge**: The edge from $u$ to child $v_{\text{heavy}}$ where $\text{size}(v_{\text{heavy}})$ is **strictly maximized** among all children of $u$. (If tied, pick any one).
3. **Light Edge**: All other edges from $u$ to its other children.
4. **Heavy Chain**: A maximal path of contiguous heavy edges.
5. **Chain Head**: The top-most ancestor in a heavy chain.

```
                         [1]  (sz=8)
                        /   \
              (Light)  /     \ (Heavy: sz=6)
                      v       v
             (sz=1)  [2]     [3] (sz=6)
                            /   \
                  (Heavy)  /     \ (Light)
                          v       v
                 (sz=4)  [4]     [5] (sz=1)
                        /   \
              (Light)  /     \ (Heavy: sz=2)
                      v       v
             (sz=1)  [6]     [7] (sz=2)
                              |
                     (Heavy)  | (sz=1)
                              v
                             [8] (sz=1)

Heavy Chains:
Chain 1: 1 -> 3 -> 4 -> 7 -> 8   (Head: 1)
Chain 2: 2                      (Head: 2)
Chain 3: 5                      (Head: 5)
Chain 4: 6                      (Head: 6)
```

### The $O(\log N)$ Chain Crossing Theorem
> **Theorem**: Any simple path from any node $u$ to the root contains at most **$\lfloor \log_2 N \rfloor$ light edges** and at most **$\lfloor \log_2 N \rfloor + 1$ heavy chains**.

#### Proof:
When moving upward from a node $v$ to its parent $u$ via a **light edge**:
- Because the edge $(u, v)$ is light, $u$ has another heavy child $w$ with $\text{size}(w) \ge \text{size}(v)$.
- Therefore, $\text{size}(u) \ge \text{size}(v) + \text{size}(w) + 1 > 2 \cdot \text{size}(v)$.
- Each transition along a light edge **more than doubles** the subtree size.
- Since total nodes $\le N$, you can cross at most $\log_2 N$ light edges before reaching the root.
- Between two light edges, there is at most one heavy chain. Thus, you traverse at most $O(\log N)$ heavy chains.

---

## 3. The Two-Pass DFS Algorithm

### Pass 1: `dfs_sz(u, p, d)`
Computes:
- `parent[u]`: Immediate parent of $u$.
- `depth[u]`: Depth of $u$ from root.
- `size[u]`: Subtree size of $u$.
- `heavy[u]`: Child with largest subtree size (`-1` for leaf).

### Pass 2: `dfs_hld(u, h)`
Assigns:
- `head[u]`: The head node of the heavy chain containing $u$.
- `pos[u]`: 1D index of $u$ in the Segment Tree.
- **Key Invariant**: In `dfs_hld`, **always visit `heavy[u]` first**.
  This guarantees that all nodes along any heavy chain are assigned **strictly contiguous** indices in `pos[]`.

```
                    DFS 2 Timestamp Layout (pos[] array)
-----------------------------------------------------------------------
Segment Tree index:  [1]   [2]   [3]   [4]   [5]   [6]   [7]   [8]
Tree Node:           (1)   (3)   (4)   (7)   (8)   (2)   (5)   (6)
                     |-------------------------|   ---   ---   ---
                      Heavy Chain 1 (Head: 1)      Ch 2  Ch 3  Ch 4
-----------------------------------------------------------------------
```

### Subtree Invariant
For any node $u$:
- All nodes in subtree $u$ occupy the contiguous segment:
  $$[\text{pos}[u], \;\; \text{pos}[u] + \text{size}[u] - 1]$$
- Thus, any **Subtree Query/Update** is a single Segment Tree operation: $O(\log N)$!

---

## 4. Path Query & Update Climbing Algorithm

To query or update the path between nodes $u$ and $v$:
1. Check if `head[u] == head[v]` (both nodes belong to the same heavy chain).
2. If `head[u] != head[v]`:
   - Pick the node whose chain head has **greater depth** (say $u$, so `depth[head[u]] >= depth[head[v]]`).
   - The path segment from `head[u]` to $u$ is contiguous in the Segment Tree: $[\text{pos}[\text{head}[u]], \text{pos}[u]]$.
   - Execute the Segment Tree operation on range $[\text{pos}[\text{head}[u]], \text{pos}[u]]$.
   - Jump $u$ to the parent of its chain head: `u = parent[head[u]]`.
   - Repeat.
3. When `head[u] == head[v]` (same chain):
   - Without loss of generality, let $\text{depth}[u] \le \text{depth}[v]$.
   - The remaining path is simply the range $[\text{pos}[u], \text{pos}[v]]$.
   - Execute Segment Tree operation on $[\text{pos}[u], \text{pos}[v]]$.
   - Done!

```
[Climbing Workflow for Path(8, 2)]
1. head[8] = 1, head[2] = 2.
   depth[head[2]] = depth[2] = 1.
   depth[head[8]] = depth[1] = 0.
   --> depth[head[2]] > depth[head[8]].
   --> Process range [pos[2], pos[2]] in SegTree.
   --> Jump 2 to parent[head[2]] = parent[2] = 1.

2. Now u = 8, v = 1.
   head[8] = 1, head[1] = 1 (Same Chain!).
   --> Process range [pos[1], pos[8]] in SegTree.
   --> Finished in 2 jumps!
```

---

## 5. Complete Production-Grade Java Implementation

```java
package patterns.hld;

import java.util.*;

/**
 * Production-Grade Heavy-Light Decomposition (HLD) with Lazy Segment Tree.
 * Supports:
 * - Arbitrary Tree Path Updates: addPath(u, v, val) in O(log^2 N)
 * - Arbitrary Tree Path Queries: queryPath(u, v) in O(log^2 N)
 * - Subtree Updates: addSubtree(u, val) in O(log N)
 * - Subtree Queries: querySubtree(u) in O(log N)
 * - Lowest Common Ancestor (LCA): getLCA(u, v) in O(log N)
 */
public class HeavyLightDecomposition {

    private final int n;
    private final List<Integer>[] adj;

    // Tree metadata
    private final int[] parent;
    private final int[] depth;
    private final int[] size;
    private final int[] heavy;
    private final int[] head;
    private final int[] pos;
    private int timer;

    // Segment tree values mapped to pos[]
    private final long[] segTree;
    private final long[] segLazy;

    @SuppressWarnings("unchecked")
    public HeavyLightDecomposition(int n) {
        this.n = n;
        this.adj = new ArrayList[n + 1];
        for (int i = 1; i <= n; i++) adj[i] = new ArrayList<>();

        this.parent = new int[n + 1];
        this.depth = new int[n + 1];
        this.size = new int[n + 1];
        this.heavy = new int[n + 1];
        this.head = new int[n + 1];
        this.pos = new int[n + 1];
        Arrays.fill(heavy, -1);

        this.segTree = new long[4 * (n + 1)];
        this.segLazy = new long[4 * (n + 1)];
        this.timer = 0;
    }

    public void addEdge(int u, int v) {
        adj[u].add(v);
        adj[v].add(u);
    }

    /**
     * Builds the HLD tree rooted at 'root'.
     */
    public void build(int root, long[] initialValues) {
        dfsSz(root, 0, 0);
        dfsHld(root, root);

        if (initialValues != null) {
            long[] mappedValues = new long[n + 1];
            for (int i = 1; i <= n; i++) {
                mappedValues[pos[i]] = initialValues[i];
            }
            buildSegTree(1, 1, n, mappedValues);
        }
    }

    // --- Pass 1: Subtree sizes, Depths, and Heavy children ---
    private void dfsSz(int u, int p, int d) {
        parent[u] = p;
        depth[u] = d;
        size[u] = 1;
        int maxChildSize = 0;

        for (int v : adj[u]) {
            if (v == p) continue;
            dfsSz(v, u, d + 1);
            size[u] += size[v];
            if (size[v] > maxChildSize) {
                maxChildSize = size[v];
                heavy[u] = v;
            }
        }
    }

    // --- Pass 2: Heavy chains and DFS ordering ---
    private void dfsHld(int u, int h) {
        head[u] = h;
        pos[u] = ++timer;

        // Invariant: Visit heavy child FIRST to keep chain indices contiguous
        if (heavy[u] != -1) {
            dfsHld(heavy[u], h);
        }

        for (int v : adj[u]) {
            if (v != parent[u] && v != heavy[u]) {
                // Light child starts a new heavy chain
                dfsHld(v, v);
            }
        }
    }

    // --- Path Operations ---

    public void addPath(int u, int v, long delta) {
        while (head[u] != head[v]) {
            if (depth[head[u]] < depth[head[v]]) {
                int temp = u; u = v; v = temp;
            }
            updateSegTree(1, 1, n, pos[head[u]], pos[u], delta);
            u = parent[head[u]];
        }
        if (depth[u] > depth[v]) {
            int temp = u; u = v; v = temp;
        }
        updateSegTree(1, 1, n, pos[u], pos[v], delta);
    }

    public long queryPath(int u, int v) {
        long totalSum = 0;
        while (head[u] != head[v]) {
            if (depth[head[u]] < depth[head[v]]) {
                int temp = u; u = v; v = temp;
            }
            totalSum += querySegTree(1, 1, n, pos[head[u]], pos[u]);
            u = parent[head[u]];
        }
        if (depth[u] > depth[v]) {
            int temp = u; u = v; v = temp;
        }
        totalSum += querySegTree(1, 1, n, pos[u], pos[v]);
        return totalSum;
    }

    // --- Subtree Operations ---

    public void addSubtree(int u, long delta) {
        updateSegTree(1, 1, n, pos[u], pos[u] + size[u] - 1, delta);
    }

    public long querySubtree(int u) {
        return querySegTree(1, 1, n, pos[u], pos[u] + size[u] - 1);
    }

    // --- Lowest Common Ancestor (LCA) via HLD ---

    public int getLCA(int u, int v) {
        while (head[u] != head[v]) {
            if (depth[head[u]] < depth[head[v]]) {
                int temp = u; u = v; v = temp;
            }
            u = parent[head[u]];
        }
        return depth[u] < depth[v] ? u : v;
    }

    // --- Internal Segment Tree Logic with Lazy Propagation ---

    private void pushUp(int node) {
        segTree[node] = segTree[node << 1] + segTree[(node << 1) | 1];
    }

    private void pushDown(int node, int start, int end) {
        if (segLazy[node] == 0) return;
        int mid = start + (end - start) / 2;
        long tag = segLazy[node];

        segTree[node << 1] += tag * (mid - start + 1);
        segLazy[node << 1] += tag;

        segTree[(node << 1) | 1] += tag * (end - mid);
        segLazy[(node << 1) | 1] += tag;

        segLazy[node] = 0;
    }

    private void buildSegTree(int node, int start, int end, long[] mapped) {
        if (start == end) {
            segTree[node] = mapped[start];
            return;
        }
        int mid = start + (end - start) / 2;
        buildSegTree(node << 1, start, mid, mapped);
        buildSegTree((node << 1) | 1, mid + 1, end, mapped);
        pushUp(node);
    }

    private void updateSegTree(int node, int start, int end, int l, int r, long delta) {
        if (l <= start && end <= r) {
            segTree[node] += delta * (end - start + 1);
            segLazy[node] += delta;
            return;
        }
        pushDown(node, start, end);
        int mid = start + (end - start) / 2;
        if (l <= mid) updateSegTree(node << 1, start, mid, l, r, delta);
        if (r > mid) updateSegTree((node << 1) | 1, mid + 1, end, l, r, delta);
        pushUp(node);
    }

    private long querySegTree(int node, int start, int end, int l, int r) {
        if (l <= start && end <= r) return segTree[node];
        pushDown(node, start, end);
        int mid = start + (end - start) / 2;
        long sum = 0;
        if (l <= mid) sum += querySegTree(node << 1, start, mid, l, r);
        if (r > mid) sum += querySegTree((node << 1) | 1, mid + 1, end, l, r);
        return sum;
    }
}
```

---

## 6. Edge-Weight HLD Pattern (Vertex-to-Edge Mapping)

When edge weights are updated instead of vertex values:
1. Each non-root vertex $u$ has exactly **one incoming edge** from `parent[u]`.
2. Map the weight of edge $(u, \text{parent}[u])$ to vertex $u$.
3. When querying path $(u, v)$ where $\text{LCA} = w$:
   - The path consists of edges between $u \rightarrow w$ and $v \rightarrow w$.
   - **Crucial adjustment**: Exclude vertex $w$ from the range aggregation, because $w$'s mapped edge points to $\text{parent}[w]$, which is outside the path!
   - Base condition when `head[u] == head[v]`: query range $[\text{pos}[w] + 1, \max(\text{pos}[u], \text{pos}[v])]$.
