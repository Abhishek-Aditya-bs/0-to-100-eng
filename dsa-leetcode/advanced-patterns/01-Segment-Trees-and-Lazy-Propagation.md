# Pattern 01: Segment Trees & Lazy Propagation

A **Segment Tree** is a binary tree data structure used for storing information about intervals or segments. It allows querying which segments contain a given point or range, and modifying range segments in **$O(\log N)$** time.

---

## 1. First-Principles Intuition

### The Core Tension: Naive Array vs Prefix Sums
Suppose we have an array of length $N$ and need two operations:
1. `update(L, R, val)`: Add `val` to every element in $[L, R]$.
2. `query(L, R)`: Return $\sum_{i=L}^{R} A[i]$ (or $\min / \max / \gcd$).

| Approach | `update(L, R, val)` | `query(L, R)` | Bottleneck |
|---|---|---|---|
| **Plain Array** | $O(N)$ | $O(N)$ | Linear scan on both operations |
| **Prefix Sum Array** | $O(N)$ | $O(1)$ | Cache invalidation on updates |
| **Difference Array** | $O(1)$ | $O(N)$ | Prefix sum needed for point values |
| **Binary Indexed Tree (BIT)** | $O(\log N)$ (Point update) | $O(\log N)$ | Limited to invertible operations (Sum, XOR) |
| **Segment Tree + Lazy** | **$O(\log N)$** | **$O(\log N)$** | Works for arbitrary non-invertible monoids (Min, Max, GCD, Matrix Mul) |

### Tree Structure & Interval Halving
A Segment Tree divides the current range $[L, R]$ into two equal halves:
- Left child: $[L, M]$ where $M = \lfloor \frac{L + R}{2} \rfloor$
- Right child: $[M + 1, R]$

```
                          Node 1: [0, 7]
                           (Sum = 36)
                         /            \
             Node 2: [0, 3]          Node 3: [4, 7]
              (Sum = 10)              (Sum = 26)
             /          \            /          \
      Node 4: [0, 1]  Node 5: [2, 3] Node 6: [4, 5]  Node 7: [6, 7]
        (Sum = 3)       (Sum = 7)      (Sum = 11)      (Sum = 15)
        /      \        /      \        /      \        /      \
      [0,0]  [1,1]    [2,2]  [3,3]    [4,4]  [5,5]    [6,6]  [7,7]
     (A[0]) (A[1])   (A[2]) (A[3])   (A[4]) (A[5])   (A[6]) (A[7])
```

---

## 2. Array Representation & The $4N$ Space Bound Proof

### 1-Based Binary Heap Indexing
In an array-based implementation:
- Root node is at index `1`.
- For any node at index `p`:
  - **Left Child**: `2 * p` (Bitwise: `p << 1`)
  - **Right Child**: `2 * p + 1` (Bitwise: `(p << 1) | 1`)
  - **Parent**: `p / 2` (Bitwise: `p >> 1`)

```
Array indices:
Index:  [0]  [1]     [2]     [3]     [4]     [5]     [6]     [7]   ...
Tree:   -   [0,7]   [0,3]   [4,7]   [0,1]   [2,3]   [4,5]   [6,7]  ...
```

### Why allocate $4N$ elements?
Let $N$ be the number of leaves.
1. If $N$ is a power of 2 ($N = 2^k$), the full binary tree has:
   $$\text{Nodes} = 2^0 + 2^1 + \dots + 2^k = 2^{k+1} - 1 = 2N - 1 < 2N$$
2. If $N = 2^k + 1$, the tree depth is $\lceil \log_2 N \rceil + 1 = k + 2$. The total number of indices required by 1-based indexing can reach:
   $$\text{Max Index} < 2^{\lceil \log_2 N \rceil + 1} < 4N$$
Hence, allocating `tree[4 * N]` guarantees no index out-of-bounds without dynamic allocation.

---

## 3. Lazy Propagation: The "Procrastination Principle"

### Intuition: Why $O(N)$ without Lazy Propagation?
If we update a range $[L, R]$, updating every leaf in that interval requires visiting $O(R - L + 1) = O(N)$ nodes. 

### The Solution:
When an update range completely covers a node's interval $[n_L, n_R]$:
1. Update that node's value immediately.
2. Tag the node with a **`lazy`** value recording the deferred update for its descendants.
3. **Return immediately without traversing down into the children.**
4. When a subsequent query or update needs to visit the children, we **push down** (`pushDown`) the tag to the two direct children, clearing the parent's tag.

```
                    [Update [0, 7] with +5]
                             |
                             v
                       Node 1: [0, 7]  <-- Update sum += 8*5, set lazy = 5
                         (lazy = 5)
                         /        \
                    Node 2        Node 3   (Children NOT visited yet!)
                    [0, 3]        [4, 7]

                    [Later: Query [0, 1]]
                             |
                             v
                       Node 1: [0, 7]  <-- pushDown() clears lazy tag
                         (lazy = 0)
                         /        \
                    Node 2        Node 3   (lazy = 5 transferred to children)
                  (lazy = 5)    (lazy = 5)
                   /      \
               Node 4    Node 5
```

---

## 4. Dynamic (Implicit) Segment Tree: Handling $10^9$ Coordinates

When the coordinate space is sparse ($L, R \in [1, 10^9]$) but the number of queries $Q \le 10^5$:
- Array allocation of size $4 \times 10^9$ is impossible (OutOfMemory).
- **Dynamic Segment Tree** creates nodes **on demand** using pointers (`Node left`, `Node right`).
- Total nodes allocated per update/query is bounded by $O(\log(\text{MAX COORD})) \approx 30$.
- Total space: $O(Q \log C) \approx 10^5 \times 30 \approx 3 \times 10^6$ nodes.

```
Initial state (Root only):
          Root: [1, 10^9]

After Update([100, 200], val):
          Root: [1, 10^9]
             /
       [1, 5*10^8]
          /
     [1, 2.5*10^8]  ... Only O(log C) nodes instantiated along the path!
```

---

## 5. Complete Production-Grade Java Templates

### Template A: Array-Based Segment Tree with Lazy Propagation (Range Add & Range Sum)

```java
package patterns.segmenttree;

/**
 * Standard Array-Based Segment Tree with Lazy Propagation.
 * Supports:
 * - 1-based indexing.
 * - Range Addition: update(l, r, val) in O(log N).
 * - Range Sum Query: query(l, r) in O(log N).
 */
public class LazySegmentTree {
    private final int n;
    private final long[] tree;
    private final long[] lazy;

    public LazySegmentTree(int n) {
        this.n = n;
        this.tree = new long[4 * n];
        this.lazy = new long[4 * n];
    }

    public LazySegmentTree(long[] initial) {
        this.n = initial.length;
        this.tree = new long[4 * n];
        this.lazy = new long[4 * n];
        build(1, 1, n, initial);
    }

    private void build(int node, int start, int end, long[] initial) {
        if (start == end) {
            tree[node] = initial[start - 1];
            return;
        }
        int mid = start + (end - start) / 2;
        int leftChild = node << 1;
        int rightChild = (node << 1) | 1;

        build(leftChild, start, mid, initial);
        build(rightChild, mid + 1, end, initial);
        pushUp(node);
    }

    /**
     * Combines children results into the parent node.
     */
    private void pushUp(int node) {
        tree[node] = tree[node << 1] + tree[(node << 1) | 1];
    }

    /**
     * Pushes deferred updates from parent to its children.
     */
    private void pushDown(int node, int start, int end) {
        if (lazy[node] == 0) return;

        int mid = start + (end - start) / 2;
        int leftChild = node << 1;
        int rightChild = (node << 1) | 1;
        long tag = lazy[node];

        // Apply lazy tag to left child
        tree[leftChild] += tag * (mid - start + 1);
        lazy[leftChild] += tag;

        // Apply lazy tag to right child
        tree[rightChild] += tag * (end - mid);
        lazy[rightChild] += tag;

        // Clear parent's lazy tag
        lazy[node] = 0;
    }

    public void update(int l, int r, long delta) {
        update(1, 1, n, l, r, delta);
    }

    private void update(int node, int start, int end, int l, int r, long delta) {
        // Range fully covers node segment
        if (l <= start && end <= r) {
            tree[node] += delta * (end - start + 1);
            lazy[node] += delta;
            return;
        }

        pushDown(node, start, end);
        int mid = start + (end - start) / 2;

        if (l <= mid) {
            update(node << 1, start, mid, l, r, delta);
        }
        if (r > mid) {
            update((node << 1) | 1, mid + 1, end, l, r, delta);
        }

        pushUp(node);
    }

    public long query(int l, int r) {
        return query(1, 1, n, l, r);
    }

    private long query(int node, int start, int end, int l, int r) {
        if (l <= start && end <= r) {
            return tree[node];
        }

        pushDown(node, start, end);
        int mid = start + (end - start) / 2;
        long sum = 0;

        if (l <= mid) {
            sum += query(node << 1, start, mid, l, r);
        }
        if (r > mid) {
            sum += query((node << 1) | 1, mid + 1, end, l, r);
        }

        return sum;
    }
}
```

---

### Template B: Dynamic (Pointer-Based) Segment Tree with Range Assignment

Used for coordinates up to $10^9$ with state replacement (`tracked / untracked`).

```java
package patterns.segmenttree;

/**
 * Dynamic (Implicit) Segment Tree supporting coordinates [1, 10^9].
 * Supports Range Assignment (e.g. Set interval to 1 or 0).
 */
public class DynamicLazySegmentTree {

    public static class Node {
        public long sum;
        // lazy == -1 means no pending tag. lazy >= 0 means assign value.
        public int lazy = -1;
        public Node left;
        public Node right;
    }

    private final Node root;
    private final int minCoord;
    private final int maxCoord;

    public DynamicLazySegmentTree(int minCoord, int maxCoord) {
        this.minCoord = minCoord;
        this.maxCoord = maxCoord;
        this.root = new Node();
    }

    private void pushDown(Node node, int start, int end) {
        if (node.left == null) node.left = new Node();
        if (node.right == null) node.right = new Node();

        if (node.lazy != -1) {
            int mid = start + (end - start) / 2;

            node.left.lazy = node.lazy;
            node.left.sum = (long) node.lazy * (mid - start + 1);

            node.right.lazy = node.lazy;
            node.right.sum = (long) node.lazy * (end - mid);

            node.lazy = -1;
        }
    }

    private void pushUp(Node node) {
        node.sum = (node.left != null ? node.left.sum : 0) +
                   (node.right != null ? node.right.sum : 0);
    }

    public void update(int l, int r, int val) {
        update(root, minCoord, maxCoord, l, r, val);
    }

    private void update(Node node, int start, int end, int l, int r, int val) {
        if (l <= start && end <= r) {
            node.sum = (long) val * (end - start + 1);
            node.lazy = val;
            return;
        }

        pushDown(node, start, end);
        int mid = start + (end - start) / 2;

        if (l <= mid) {
            update(node.left, start, mid, l, r, val);
        }
        if (r > mid) {
            update(node.right, mid + 1, end, l, r, val);
        }

        pushUp(node);
    }

    public long query(int l, int r) {
        return query(root, minCoord, maxCoord, l, r);
    }

    private long query(Node node, int start, int end, int l, int r) {
        if (node == null) return 0;
        if (l <= start && end <= r) {
            return node.sum;
        }

        pushDown(node, start, end);
        int mid = start + (end - start) / 2;
        long sum = 0;

        if (l <= mid && node.left != null) {
            sum += query(node.left, start, mid, l, r);
        }
        if (r > mid && node.right != null) {
            sum += query(node.right, mid + 1, end, l, r);
        }

        return sum;
    }
}
```

---

## 6. LeetCode Problem Walk-Throughs

---

### Problem 1: LeetCode 715 – Range Module (Hard)

#### Problem Statement
Design a data structure to track ranges of numbers. A `RangeModule` tracks numbers in half-open intervals $[left, right)$. It supports:
1. `addRange(int left, int right)`: Adds range $[left, right)$ to tracked numbers.
2. `queryRange(int left, int right)`: Returns `true` iff every real number in $[left, right)$ is currently tracked.
3. `removeRange(int left, int right)`: Stops tracking numbers in $[left, right)$.

Coordinate constraints: $1 \le left < right \le 10^9$. Number of calls $\le 10^4$.

#### Interval Mapping & Discretization
Since the problem uses half-open intervals $[left, right)$, we map each interval to discrete integer endpoints $[left, right - 1]$.
- A range $[left, right)$ is fully tracked iff `query(left, right - 1) == (right - left)`.
- `addRange(left, right)` $\rightarrow$ `update(left, right - 1, 1)`
- `removeRange(left, right)` $\rightarrow$ `update(left, right - 1, 0)`

#### Java Implementation
```java
class RangeModule {
    private static class Node {
        boolean tracked;
        int lazy = 0; // 0: no tag, 1: set tracked=true, -1: set tracked=false
        Node left, right;
    }

    private final Node root;
    private static final int MAX_VAL = 1_000_000_000;

    public RangeModule() {
        this.root = new Node();
    }

    private void pushDown(Node node) {
        if (node.left == null) node.left = new Node();
        if (node.right == null) node.right = new Node();

        if (node.lazy != 0) {
            node.left.lazy = node.lazy;
            node.left.tracked = (node.lazy == 1);

            node.right.lazy = node.lazy;
            node.right.tracked = (node.lazy == 1);

            node.lazy = 0;
        }
    }

    private void pushUp(Node node) {
        node.tracked = (node.left != null && node.left.tracked) && 
                       (node.right != null && node.right.tracked);
    }

    public void addRange(int left, int right) {
        update(root, 1, MAX_VAL, left, right - 1, 1);
    }

    public boolean queryRange(int left, int right) {
        return query(root, 1, MAX_VAL, left, right - 1);
    }

    public void removeRange(int left, int right) {
        update(root, 1, MAX_VAL, left, right - 1, -1);
    }

    private void update(Node node, int start, int end, int l, int r, int state) {
        if (l <= start && end <= r) {
            node.tracked = (state == 1);
            node.lazy = state;
            return;
        }

        pushDown(node);
        int mid = start + (end - start) / 2;

        if (l <= mid) update(node.left, start, mid, l, r, state);
        if (r > mid) update(node.right, mid + 1, end, l, r, state);

        pushUp(node);
    }

    private boolean query(Node node, int start, int end, int l, int r) {
        if (node == null) return false;
        if (node.tracked) return true; // Whole subsegment is tracked
        if (l <= start && end <= r) return node.tracked;

        pushDown(node);
        int mid = start + (end - start) / 2;
        boolean result = true;

        if (l <= mid) {
            result = result && query(node.left, start, mid, l, r);
        }
        if (r > mid) {
            result = result && query(node.right, mid + 1, end, l, r);
        }

        return result;
    }
}
```

---

### Problem 2: LeetCode 699 – Falling Squares (Hard)

#### Problem Statement
Squares drop on a 1D number line. Each square has `left` and `sideLength`. When a square falls over $[left, left + sideLength)$, it lands on top of any square it overlaps with. Compute the maximum overall height of all dropped squares after each step.

#### First-Principles Insight
1. When dropping a square over range $[L, R]$ of width $W = \text{sideLength}$:
   - Current max height underneath $[L, R-1]$ is $h_{\text{max}} = \text{query}(L, R-1)$.
   - The new height across $[L, R-1]$ becomes $h_{\text{new}} = h_{\text{max}} + W$.
   - We execute a Range Assignment: `update(L, R-1, h_new)`.
2. Segment Tree maintaining **Range Maximum** with **Range Assignment Lazy Propagation**.

```java
import java.util.*;

class Solution {
    private static class Node {
        int maxVal;
        int lazy; // 0 = no lazy tag
        Node left, right;
    }

    private void pushDown(Node node) {
        if (node.left == null) node.left = new Node();
        if (node.right == null) node.right = new Node();

        if (node.lazy != 0) {
            node.left.lazy = node.lazy;
            node.left.maxVal = node.lazy;

            node.right.lazy = node.lazy;
            node.right.maxVal = node.lazy;

            node.lazy = 0;
        }
    }

    private void pushUp(Node node) {
        node.maxVal = Math.max(
            node.left != null ? node.left.maxVal : 0,
            node.right != null ? node.right.maxVal : 0
        );
    }

    private void update(Node node, int start, int end, int l, int r, int val) {
        if (l <= start && end <= r) {
            node.maxVal = val;
            node.lazy = val;
            return;
        }

        pushDown(node);
        int mid = start + (end - start) / 2;

        if (l <= mid) update(node.left, start, mid, l, r, val);
        if (r > mid) update(node.right, mid + 1, end, l, r, val);

        pushUp(node);
    }

    private int query(Node node, int start, int end, int l, int r) {
        if (node == null) return 0;
        if (l <= start && end <= r) return node.maxVal;

        pushDown(node);
        int mid = start + (end - start) / 2;
        int max = 0;

        if (l <= mid) max = Math.max(max, query(node.left, start, mid, l, r));
        if (r > mid) max = Math.max(max, query(node.right, mid + 1, end, l, r));

        return max;
    }

    public List<Integer> fallingSquares(int[][] positions) {
        List<Integer> result = new ArrayList<>();
        Node root = new Node();
        int globalMax = 0;
        final int MAX_COORD = 1_000_000_000;

        for (int[] pos : positions) {
            int left = pos[0];
            int len = pos[1];
            int right = left + len - 1;

            int currentBaseHeight = query(root, 1, MAX_COORD, left, right);
            int newHeight = currentBaseHeight + len;

            update(root, 1, MAX_COORD, left, right, newHeight);

            globalMax = Math.max(globalMax, newHeight);
            result.add(globalMax);
        }

        return result;
    }
}
```
