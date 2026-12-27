# 25. Network Renovation

> **CSES 1704** · [Task page](https://cses.fi/problemset/task/1704)
> **Difficulty** ★★★★☆ · **Pattern** Bridge tree + leaf pairing
> **LeetCode cousin** none — pure CP. LC 1192 *Critical Connections*
> finds the bridges this problem is paid to destroy
> **Harness** BufferedReader is fine (the code below ships FastIO)

---

## 1. The problem

A company network is a **tree**: `n` computers, `n−1` links, so every
single link is a single point of failure. Add the fewest new links so
that the network stays connected after **any one** link fails — that
is, make the graph **2-edge-connected**.

**Input.** First line `n`; then `n−1` lines `a b`, one link each.
**Output.** First `k`, the minimum number of new links, then `k` lines
`a b`. Any valid answer is accepted — CSES runs a special checker.

| Quantity | Bound |
|---|---|
| `n` computers | `3 ≤ n ≤ 10⁵` |
| endpoints | `1 ≤ a, b ≤ n` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5            2
1 2          2 4
1 3          4 5
3 4
3 5
```

The tree is `2—1—3` with `4` and `5` hanging off `3`. Its leaves are
`2, 4, 5`; three leaves need `⌈3/2⌉ = 2` new links, and after adding
`2—4` and `4—5` every original link lies on a cycle.

---

## 2. What is really being asked

**Every edge of a tree is a bridge**, so "survive any one failure"
means "leave no bridge behind". The general version of this task —
same question on an arbitrary connected graph — starts by compressing
each 2-edge-connected component to a single node, which turns the
graph into its **bridge tree**. Here the input already *is* that tree,
so the compression step is free and only the second idea does work.

**One new edge covers exactly one path.** A tree edge `e` splits the
tree into two sides; that is the **cut** `e` defines. A new link
`u—v` destroys `e` if and only if `u` and `v` sit on opposite sides —
equivalently, `e` lies on the tree path `u … v`. So the task is: pick
the fewest `u—v` pairs whose paths together cover all `n−1` edges.

**Leaves are the whole story.** The pendant edge at a leaf `ℓ` cuts
`{ℓ}` from everything else, so the only links that cover it are links
with an endpoint *at* `ℓ`. Every one of the `L` leaves therefore needs
its own new incident link, and each link has two ends:

```
k ≥ ⌈L / 2⌉ ,  L = number of leaves
```

**Read it as:** `L` leaves each demand at least one new incident edge,
one edge satisfies two demands, so you cannot do better than half of
`L`, rounded up. The rest of the page is a construction that hits it.

---

## 3. Brute force

**The honest first idea: patch bridges one at a time.** Find any
bridge with a DFS, pick a leaf on each side of it, connect them,
recompute the bridges, repeat until none is left.

**Cost.** Each round is a full `O(n)` bridge scan and kills at least
one bridge, so worst case `O(n²)`.

```
n = 10⁵  ⇒  n² = 10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**And it is not even minimal.** Patching greedily can spend two links
on leaves that one link could have paired — on a star with `L` leaves
it happily uses `L−1` links where `⌈L/2⌉` suffice. The fix is not a
faster bridge finder; it is to stop thinking about bridges and start
thinking about leaves.

---

## 4. Optimal approach

```
        1                leaves in DFS order:
       / \                  l0  l1  l2  l3  l4  l5  l6     (L = 7)
      2   3               k = ⌈7/2⌉ = 4
         / \              shift pairs :  l0—l4  l1—l5  l2—l6
        4   5             odd leftover:  l3—l0

  a subtree is a CONTIGUOUS block of that list, e.g. [l2 l3 l4]
      l2—l6 :  l2 inside, l6 outside   ⇒  block is crossed
```

**Read it as:** run one DFS, write the leaves down in visit order, and
join each leaf to the leaf `⌈L/2⌉ positions later`. Every subtree is a
contiguous run of that list, and a shift by half the length always
straddles a run.

1. Root the tree at a **non-leaf** node (with `n ≥ 3` one exists).
2. Run an **iterative** DFS — `n = 10⁵` would blow a recursive stack —
   and record the leaves in visit order as `l₀ … l_{L-1}`.
3. Let `k = ⌈L/2⌉`. Emit `(lᵢ , l_{i+k})` for every `i` with `i+k < L`.
4. If `L` is odd, emit one more link, `(l_{k-1}, l₀)`.

That is `(L − k) + [L odd] = ⌈L/2⌉` links, which matches the lower
bound, so it is optimal.

**Invariant.** The leaves of any subtree form a contiguous block of
`l₀ … l_{L-1}`, and that block is always a *proper* subset — the root
has at least two children, so no single subtree owns every leaf.

**Why every cut is crossed.** Let a tree edge sit above child `c`, and
let its leaves be the block `[x, y]` of size `s ≤ L−1`.

- **Short block, `s ≤ k`.** Index `x` is paired with `x+k`, which is
  past `y` and therefore outside. (If `x ≥ k`, then `x` is instead the
  *right* end of the pair `(x−k, x)`, and `x−k < x` is outside too.)
- **Long block, `s > k`.** Look just outside on the right, at `y+1`.
  It is the right end of the pair `(y+1−k, y+1)`, and `y+1−k ≥ x`
  precisely because `s > k`, so that pair straddles the block. If the
  block ends at `L−1` instead, the mirror argument uses `x−1`.
- **The leftover, `L` odd.** Index `k−1` is the single index the shift
  misses; the extra link `(l_{k-1}, l₀)` covers it, and `0 < k−1` for
  every odd `L ≥ 3`, so that link really does leave the block `{k−1}`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] ea = new int[n], eb = new int[n];
        int[] st = new int[n + 2];
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            st[a + 1]++; st[b + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) st[v] += st[v - 1];
        int[] adj = new int[2 * (n - 1)];
        int[] cur = new int[n + 2];
        System.arraycopy(st, 0, cur, 0, n + 2);
        for (int i = 0; i < n - 1; i++) {
            adj[cur[ea[i]]++] = eb[i];
            adj[cur[eb[i]]++] = ea[i];
        }
        int root = 1;                      // must not be a leaf
        for (int v = 1; v <= n; v++)
            if (st[v + 1] - st[v] >= 2) { root = v; break; }

        boolean[] vis = new boolean[n + 1];
        int[] stk = new int[2 * n];
        int[] leaf = new int[n];
        int top = 0, L = 0;
        stk[top++] = root;
        while (top > 0) {                  // iterative DFS pre-order
            int u = stk[--top];
            if (vis[u]) continue;
            vis[u] = true;
            if (st[u + 1] - st[u] == 1) leaf[L++] = u;
            for (int e = st[u]; e < st[u + 1]; e++)
                if (!vis[adj[e]]) stk[top++] = adj[e];
        }

        int k = (L + 1) / 2;               // ceil(L / 2)
        io.println(k);
        for (int i = 0; i + k < L; i++)
            io.println(leaf[i], leaf[i + k]);
        if ((L & 1) == 1) io.println(leaf[k - 1], leaf[0]);
        io.flush();
    }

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

        void println(Object o) { sb.append(o).append('\n'); }

        void println(int a, int b) {
            sb.append(a).append(' ').append(b).append('\n');
        }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Patch bridges one by one | `O(n²)` | `O(n)` | `10¹⁰` — TLE, not minimal |
| DFS + leaf pairing | `O(n)` | `O(n)` | `2·10⁵` ops — 0.09 s |

---

## 7. Gotchas

- **Pair leaves at distance `⌈L/2⌉`, never adjacent ones.** Pairing
  `l₀—l₁`, `l₂—l₃`, … also spends `⌈L/2⌉` links and still leaves
  bridges: on a two-branch tree it cycles each branch to itself and
  never crosses the middle.
- **The DFS order is load-bearing.** Sort the leaves by index, or
  collect them by a BFS, and contiguity dies with it — the shift then
  pairs leaves that live on the same side of some cut.
- **Root at a non-leaf** so the "no subtree owns every leaf" line is
  one sentence. (A leaf root happens to work too, since every subtree
  then misses the root itself, but do not lean on that under pressure.)
- **`n = 10⁵` on a path is `10⁵` frames of recursion.** The stack dies
  at roughly `10⁴`; use the explicit `int[]` stack as below, or the
  `1 << 26` thread from 00-Java-Toolkit §4.3.
- **`L` is at least 2** for any tree with `n ≥ 2`, so `k ≥ 1` and the
  answer is never `0`. A tree is never already 2-edge-connected.
- **Do not print a link twice.** With `n ≥ 3` no two leaves are
  adjacent, so no emitted link duplicates a tree link, and the shift
  pairs are distinct by construction.

---

## 8. Interview angle

- The probe is the **lower bound**. Anyone can add edges until the
  bridges vanish; the interview is won by saying "each leaf needs an
  incident new edge, each new edge pays for two leaves, so `⌈L/2⌉`" —
  and then producing a construction that meets it.
- **Expected follow-up: "the input is now an arbitrary connected
  graph."** Answer: run Tarjan's low-link, compress each
  2-edge-connected component into one node to get the bridge tree, and
  run exactly this leaf pairing on it. The answer is `⌈L/2⌉` over the
  bridge tree's leaves, and `0` when the bridge tree is a single node.
- **Second follow-up: "make it 2-*vertex*-connected instead."** That
  is a different, much harder augmentation problem over the block-cut
  tree — see problem 26 in this folder for the structure it needs.
- Transfers to **LC 1192 Critical Connections** (find the bridges) and
  to any "minimum edges to make the graph strongly connected" question
  — problem 28 here is the directed twin of this one, `max(sources,
  sinks)` instead of `⌈leaves/2⌉`.
