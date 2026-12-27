# 22. Dynamic Connectivity

> **CSES 2133** · [Task page](https://cses.fi/problemset/task/2133)
> **Difficulty** ★★★★★ · **Pattern** Segment tree on time + DSU rollback
> **LeetCode cousin** none — pure CP. LC 1697 is the *static* cousin
> (edges only ever arrive); deletion is what makes this hard.
> **Harness** FastIO required

---

## 1. The problem

An undirected graph starts with `n` nodes and `m` edges. Then `k`
events happen: type `1 a b` adds edge `a–b`, type `2 a b` removes it.
Report the number of connected components **before** the first event
and after each event — `k + 1` numbers in all.

**Input.** Line 1: `n`, `m`, `k`. Then `m` lines `a b` (initial
edges). Then `k` lines `t a b`.

**Output.** `k + 1` integers, the component count at each moment.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 10⁵` |
| `m`, `k` | `1 ≤ m, k ≤ 10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |

**Example.**

```
Input
5 3 3
1 4
2 3
3 5
1 2 5
2 3 5
1 1 2

Output
2 2 2 1
```

Start: `{1,4}` and `{2,3,5}` → 2. Adding `2–5` is redundant → 2.
Removing `3–5` still leaves `2–3` and `2–5` → 2. Adding `1–2` welds
everything into one → 1.

---

## 2. What is really being asked

**Union-find has no `delete`.** That is the entire problem. The
online answer is Holm–de Lichtenberg–Thorup at `O(log² n)` amortised,
which nobody writes in an interview.

**So go offline and flip the axes.** You have every event up front.
Stop asking "what does the graph look like now" and ask instead
**"when does each edge exist"**. Every edge is alive on one or more
*intervals of time*, and an interval is something a segment tree eats.

**Build a segment tree over the time axis**, leaf `t` = the moment
after event `t`. An edge alive on `[l, r]` hangs on the `O(log k)`
nodes that tile that range — the same decomposition a lazy segment
tree uses for range updates, except nothing propagates.

**Then DFS it carrying a DSU you can undo.** Entering a node, apply
its edges; at a leaf, read off the component count; leaving, roll back
exactly those unions. Undo works because the DSU is **union by size
with no path compression**: one union mutates one parent pointer and
one size, so one stack entry reverses it.

---

## 3. Brute force

Maintain the edge set; after each event, run a fresh BFS or DSU over
all current edges and count components.

**Cost.** Time `O(k · (n + m))`, space `O(n + m)`.

```
k · (n + m) = 10⁵ × 2·10⁵ = 2·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

A tempting patch — keep the DSU and only rebuild on a *removal* —
dies on the test where every event is a removal. There is no
incremental fix; the structure has to change.

---

## 4. Optimal approach

Turn the sample into intervals. Time slots are `0…3` (slot 0 is
before any event):

```
slot          0     1     2     3
edge 1–4      ■─────■─────■─────■     alive [0,3]
edge 2–3      ■─────■─────■─────■     alive [0,3]
edge 3–5      ■─────■     ╳           alive [0,1]
edge 2–5            ■─────■─────■     alive [1,3]
edge 1–2                        ■     alive [3,3]
```

Now hang each interval on the segment tree over `[0,3]`:

```
                  ┌── [0..3] ──┐          1–4, 2–3
                  │            │
             [0..1]          [2..3]       3–5 │ 2–5
             /    \          /    \
           [0]    [1]      [2]    [3]          2–5 │ 1–2
```

`[1,3]` does not match one node, so it splits into `[1]` and `[2..3]`
— that split is where the `log k` factor comes from.

**The walk.** At the root union `1–4`, `2–3` (comps `5 → 3`). In
`[0..1]` union `3–5` (comps 2): leaves `[0]` and `[1]` both record
**2**; roll back. In `[2..3]` union `2–5` (comps 2): leaf `[2]`
records **2**, leaf `[3]` also unions `1–2` and records **1**. That
is `2 2 2 1`.

**The steps.**

1. Sweep the events once, keeping a stack of open start times per
   vertex pair. A type-2 event pops one and emits `[start, t-1]`;
   whatever is still open at the end gets `[start, k]`.
2. Size the tree to `sz = 2^⌈log₂(k+1)⌉`. Count how many intervals hit
   each node, prefix-sum into `start[]`, then fill one flat `int[]`.
   **Never an `ArrayList` per node** — `3·10⁶` boxed `Integer`s is
   toolkit trap 6 and costs both time and memory.
3. DSU by size, **no path compression**, with an undo stack of the
   child roots that got attached.
4. DFS, recording `comps` at every leaf `≤ k`.

**Invariant.** When the DFS is at node `v`, the DSU state is exactly
"all edges alive throughout `v`'s whole time range have been unioned,
and nothing else" — so a leaf sees precisely the edges alive at that
instant.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class Main {

    static int sz, kk, top = 0, comps;
    static int[] cnt, start, flat, ea, eb, par, siz, undo, ans;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), k = io.nextInt();
        kk = k;

        int cap = m + k + 1;
        ea = new int[cap]; eb = new int[cap];
        int[] lo = new int[cap], hi = new int[cap];
        int ni = 0;

        // an open-start stack per pair, so parallel edges work
        HashMap<Long, Integer> open = new HashMap<>();
        int[] stTime = new int[cap], stNext = new int[cap];
        int sc = 0;

        for (int t = 0; t <= k; t++) {
            int reps = t == 0 ? m : 1;
            for (int r = 0; r < reps; r++) {
                int ty = t == 0 ? 1 : io.nextInt();
                int a = io.nextInt(), b = io.nextInt();
                long key = key(a, b);
                if (ty == 1) {
                    stTime[sc] = t;
                    stNext[sc] = open.getOrDefault(key, -1);
                    open.put(key, sc++);
                } else {
                    int h = open.get(key);
                    open.put(key, stNext[h]);
                    ea[ni] = a; eb[ni] = b;
                    lo[ni] = stTime[h]; hi[ni] = t - 1; ni++;
                }
            }
        }
        for (Map.Entry<Long, Integer> e : open.entrySet()) {
            long key = e.getKey();
            int a = (int) (key >>> 20), b = (int) (key & 0xFFFFF);
            for (int x = e.getValue(); x != -1; x = stNext[x]) {
                ea[ni] = a; eb[ni] = b;
                lo[ni] = stTime[x]; hi[ni] = k; ni++;
            }
        }

        sz = 1;
        while (sz < k + 1) sz <<= 1;
        cnt = new int[2 * sz];
        for (int i = 0; i < ni; i++) mark(lo[i], hi[i], i, false);
        start = new int[2 * sz + 1];
        for (int v = 0; v < 2 * sz; v++)
            start[v + 1] = start[v] + cnt[v];
        flat = new int[start[2 * sz]];
        System.arraycopy(start, 0, cnt, 0, 2 * sz); // cnt = cursor
        for (int i = 0; i < ni; i++) mark(lo[i], hi[i], i, true);

        par = new int[n + 1];
        siz = new int[n + 1];
        undo = new int[n + 1];
        for (int i = 1; i <= n; i++) { par[i] = i; siz[i] = 1; }
        comps = n;
        ans = new int[k + 1];
        dfs(1, 0, sz - 1);

        StringBuilder sb = new StringBuilder(8 * (k + 1));
        for (int i = 0; i <= k; i++) {
            sb.append(ans[i]);
            sb.append(i == k ? '\n' : ' ');
        }
        System.out.print(sb);
        System.out.flush();
    }

    static long key(int a, int b) {
        return ((long) Math.min(a, b) << 20) | Math.max(a, b);
    }

    // hang interval id on the O(log k) nodes that tile [l, r]
    static void mark(int l, int r, int id, boolean fill) {
        for (l += sz, r += sz + 1; l < r; l >>= 1, r >>= 1) {
            if ((l & 1) != 0) put(l++, id, fill);
            if ((r & 1) != 0) put(--r, id, fill);
        }
    }

    static void put(int v, int id, boolean fill) {
        if (fill) flat[cnt[v]++] = id; else cnt[v]++;
    }

    static int find(int x) {            // NO path compression
        while (par[x] != x) x = par[x];
        return x;
    }

    static void union(int a, int b) {
        a = find(a); b = find(b);
        if (a == b) return;
        if (siz[a] < siz[b]) { int t = a; a = b; b = t; }
        par[b] = a; siz[a] += siz[b];
        undo[top++] = b;
        comps--;
    }

    static void rollback(int to) {
        while (top > to) {
            int b = undo[--top];
            siz[par[b]] -= siz[b];
            par[b] = b;
            comps++;
        }
    }

    static void dfs(int v, int l, int r) {
        int save = top;
        for (int i = start[v]; i < start[v + 1]; i++)
            union(ea[flat[i]], eb[flat[i]]);
        if (l == r) {
            if (l <= kk) ans[l] = comps;
        } else {
            int mid = (l + r) >>> 1;
            dfs(2 * v, l, mid);
            dfs(2 * v + 1, mid + 1, r);
        }
        rollback(save);
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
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
    }
}
```

Measured at `n = m = k = 10⁵` with a 50/50 add/remove mix: **0.30 s**.

---

## 6. Complexity

`E = m + k` intervals; `find` costs `O(log n)` without compression.

| Approach | Time | Space | Verdict at max |
|---|---|---|---|
| Rebuild per event | `O(k(n+m))` | `O(n+m)` | `2·10¹⁰` → ~200 s, TLE |
| Segtree on time | `O(E log k log n)` | `O(E log k)` | 0.30 s |

`E log k ≈ 2·10⁵ × 17 = 3.4·10⁶` flat `int` slots ≈ **14 MB**. That
number is why the buckets are one flat array and not `2sz` lists.

---

## 7. Gotchas

- **Path compression breaks rollback.** Compression rewrites parents
  you never recorded, so undo cannot restore them. Union by size gives
  `O(log n)` finds, which is the price of being able to undo.
- **`k + 1` answers, not `k`.** Slot 0 is the graph before any event.
  Off-by-one here costs a silent WA on every test.
- **Edges still open at the end need closing at `k`.** Skip the
  leftover walk over the map and most of the graph vanishes.
- **DFS depth is `log₂ sz ≈ 18`, so recursion is safe** — but the
  *undo stack* must be sized `n`, not `log k`: up to `n-1` unions are
  live at the deepest point.
- **Parallel edges want a stack per pair.** With a single slot a
  second `add` of the same pair overwrites the first start time and
  silently shortens an interval.
- **One `StringBuilder`.** `10⁵ + 1` numbers on one line; `println`
  per number is toolkit trap 2.

---

## 8. Interview angle

- **The probe is "what does union-find *not* do".** Saying "DSU has no
  delete, so I go offline and make time the index" is the whole
  insight; everything after it is mechanical.
- **The follow-up is "what if you cannot see the future?"** That is
  genuinely online dynamic connectivity: HLT at `O(log² n)` amortised,
  or link-cut trees if the graph stays a forest. Naming them is enough.
- **The generalisation is the prize.** "Segment tree on time +
  rollback" answers *any* query a rollback-able structure can answer:
  bipartiteness under edge updates, MST weight under updates.
- **Transfers to:** offline query processing generally — the same
  "sort the work by an axis the structure likes" move as Mo's
  algorithm and sweep-line range queries.

---

Next: [23 — Parcel Delivery](23-2121-parcel-delivery.md)
