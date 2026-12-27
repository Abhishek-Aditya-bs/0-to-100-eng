# 09. Counting Paths

> **CSES 1136** · [Task page](https://cses.fi/problemset/task/1136)
> **Difficulty** ★★★★☆ · **Pattern** Tree difference array plus LCA
> **LeetCode cousin** Minimize the Total Price Sum of Trips (LC 2646) —
> the same "count how often each node is walked over" subproblem
> **Harness** FastIO required

---

## 1. The problem

You are given a tree of `n` nodes and `m` paths, each path given by its
two endpoints. For every node, report how many of the `m` paths pass
through it. Endpoints count as passing through.

**Input.** First line: `n` and `m`. Then `n − 1` lines, each an edge
`a b`. Then `m` lines, each a path `a b`. **Output.** `n` integers:
for each node `1…n`, the number of paths containing it.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 3
1 2
1 3
3 4
3 5
1 3
2 5
1 4

Output
3 1 3 1 1
```

The paths are `1—3`, `2—1—3—5`, and `1—3—4`. Node `1` is on all three
and node `3` is on all three; nodes `2`, `4`, `5` are each an endpoint
of exactly one.

---

## 2. What is really being asked

**This is a range-add / point-query problem in a tree costume.** On an
array you add `+1` to `[l, r]` by bumping a difference array at `l` and
`r+1`, then taking a prefix sum. Here the "range" is a path and the
"prefix sum" is a subtree sum — same trick: **defer the work, settle
every path at once in one linear sweep.**

**A path is not one range, it is two.** Split `a → b` at `L = lca(a,b)`
into the legs `a → L` and `b → L`. Each leg is a node-to-ancestor
chain, and that is exactly what the subtree sum of one `+1` marker
covers.

**Nothing heavier is needed.** Small-to-large merging, centroid
decomposition and heavy-light are all over-engineering here: no
updates are interleaved with queries, so all `m` paths can be marked
first and resolved in one bottom-up pass. *Offline* beats *online*.

---

## 3. Brute force

**The honest first idea.** For each of the `m` paths, walk it node by
node from `a` up to `L` and from `b` up to `L`, incrementing a counter
at every node you touch.

**Cost.** Time `O(m·n)`, space `O(n)`. The killer is a path-shaped
tree with every query spanning it end to end:

```
path length    ≈ n = 2 × 10⁵ nodes
paths          = m = 2 × 10⁵
total          = 4 × 10¹⁰ increments
Java ≈ 10⁸/s   ⇒ ~400 s  ⇒ TLE (limit 1.00 s)
```

**Read it as:** the answer is only `n` numbers, but the naive method
writes `4·10¹⁰` of them — it recomputes the same overlaps once per
path instead of once in total. The fix: touch **`O(1)` nodes per
path**, then pay one `O(n)` sweep at the end.

---

## 4. Optimal approach

Mark four nodes per path, then sweep:

```
   diff[a]  += 1        ← the a-leg starts here
   diff[b]  += 1        ← the b-leg starts here
   diff[L]  -= 1        ← L was counted twice, keep one
   diff[p]  -= 1        ← p = parent(L): stop both legs here
```

**Read it as:** each `+1` floods upward through every ancestor when you
take subtree sums, so two `+1`s flood both legs all the way to the
root; the two `−1`s cancel that flood everywhere strictly above `L`,
and cancel one of the two copies at `L` itself.

- `L` — `lca(a, b)`; if `L` is the root there is no `p`, so skip it
- `diff[v]` — the marker array; `answer[v] = Σ diff[w]` over the whole
  subtree of `v`

Check the four cases — this is the whole proof:

```
 v strictly below L, on a's leg : +1            = 1 ✓
 v = L                          : +1 +1 −1      = 1 ✓
 v strictly above L             : +1 +1 −1 −1   = 0 ✓
 v off the path                 : 0             = 0 ✓
```

**Read it as:** the marked subtree sum is `1` exactly on the path and
`0` everywhere else — the definition of "this path passes through
`v`" — so adding all `m` paths gives the answer directly.

The solution is **two passes over one BFS order**:

```
  pass 1  (top-down, BFS from root)
  ┌───────────────────────────────┐
  │ (1)  →  (2)(3)  →  (4)(5)     │  fills par[], dep[],
  └───────────────────────────────┘  and order[0..n-1]
             order = 1 2 3 4 5

  pass 2  (bottom-up, the SAME array read backwards)
  ┌───────────────────────────────┐
  │ (5)(4)  →  (3)(2)  →  (1)     │  diff[par[u]] += diff[u]
  └───────────────────────────────┘  every child settled first
             order reversed
```

**Read it as:** BFS puts every parent before its children, so reading
`order` backwards finalises every child before its parent needs it —
a bottom-up subtree accumulation with no stack and no recursion.

**Invariant of pass 2.** When index `i` is processed, `diff[order[i]]`
already equals the full subtree sum at `order[i]`, because every node
of its subtree sits at an index `> i`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int LOG = 18;       // 2^18 > 2*10^5
    static int[][] up;
    static int[] dep;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int ec = Math.max(2 * (n - 1), 1);
        int[] head = new int[n + 1];
        int[] nxt = new int[ec], to = new int[ec];
        Arrays.fill(head, -1);
        for (int i = 0, e = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[e] = b; nxt[e] = head[a]; head[a] = e++;
            to[e] = a; nxt[e] = head[b]; head[b] = e++;
        }
        up = new int[LOG][n + 1];
        dep = new int[n + 1];
        int[] order = new int[n];    // pass 1: BFS, no recursion
        int qh = 0, qt = 0;
        order[qt++] = 1;
        up[0][1] = 1;                // root is its own parent
        while (qh < qt) {
            int u = order[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (v == up[0][u]) continue;
                up[0][v] = u;
                dep[v] = dep[u] + 1;
                order[qt++] = v;
            }
        }
        for (int k = 1; k < LOG; k++) {
            int[] lo = up[k - 1], hi = up[k];
            for (int v = 1; v <= n; v++) hi[v] = lo[lo[v]];
        }
        int[] diff = new int[n + 1];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            int l = lca(a, b);
            diff[a]++;
            diff[b]++;
            diff[l]--;
            if (l != 1) diff[up[0][l]]--;   // root: no parent slot
        }
        for (int i = n - 1; i >= 1; i--) {  // pass 2: bottom-up
            int u = order[i];
            diff[up[0][u]] += diff[u];
        }
        for (int v = 1; v <= n; v++) {
            io.print(diff[v]);
            io.print(v == n ? '\n' : ' ');
        }
        io.flush();                  // MANDATORY
    }

    static int lca(int a, int b) {
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; d != 0; k++, d >>= 1) {
            if ((d & 1) == 1) a = up[k][a];
        }
        if (a == b) return a;
        for (int k = LOG - 1; k >= 0; k--) {
            if (up[k][a] == up[k][b]) continue;
            a = up[k][a];
            b = up[k][b];
        }
        return up[0][a];
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();
        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(int x)  { sb.append(x); }   // no boxing
        void print(char c) { sb.append(c); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Walk each path | `O(n·m)` | `O(n)` | `4·10¹⁰` ops — TLE |
| Diff + LCA + sweep | `O((n+m) log n)` | `O(n log n)` | `~7·10⁶` — AC |

The `log n` is entirely LCA lookups; marking and sweeping are linear.

---

## 7. Gotchas

- **The root has no parent — handle it explicitly.** `up[0][1] = 1`
  keeps the LCA lifting clean, but it makes `diff[parent(1)]--`
  decrement the root itself, silently zeroing every path whose LCA is
  the root. Guard with `if (l != 1)`.
- **Subtract at `L` once, not twice.** `diff[L] -= 1` (not `-= 2`)
  keeps exactly one of the two `+1`s alive at the meeting point, which
  is correct because `L` *is* on the path.
- **Pass 2 must stop before index 0.** `for (i = n-1; i >= 1; i--)`
  excludes the root; going to `i = 0` would execute
  `diff[up[0][1]] += diff[1]`, i.e. `diff[1] += diff[1]`, doubling it.
- **No recursion anywhere.** Both passes read one flat `int[] order`.
  A recursive post-order DFS is the natural way to write pass 2 and it
  dies with `StackOverflowError` on a `2·10⁵`-node path at the default
  ~512 kB stack. The reversed BFS array is the same thing for free.
- **`int` is enough here, but only just.** A node can lie on all `m`
  paths, so the cap is `2·10⁵` and intermediate `diff` values stay
  under `4·10⁵`. Problems 10 and 11 need `long`; this one does not.

---

## 8. Interview angle

- **The probe is whether you say "difference array" before "tree".**
  They want the 1-D version first, then the lift: "on an array I mark
  `l` and `r+1`; on a tree I mark `a`, `b` and cancel at `L` and
  `parent(L)`."
- **The follow-up is edge counts instead of node counts.** Change
  `diff[L] -= 1` to `diff[L] -= 2`, then read each node's value as the
  count for the edge to its parent. Re-deriving that live is the test.
- **The next follow-up is "what if paths arrive online?"** The offline
  sweep is gone; you need Euler tour plus a BIT (problems 10 and 11)
  or heavy-light decomposition.
- **Transfers to:** LC 2646, LC 1094 (Car Pooling — the 1-D difference
  array), and LC 370 (Range Addition), which is this exact trick with
  the tree flattened to a line.
