# 24. Range Queries and Copies

> **CSES 1737** · [Task page](https://cses.fi/problemset/task/1737)
> **Difficulty** ★★★★★ · **Pattern** Persistent segment tree
> **LeetCode cousin** none — pure CP. The closest idea in LeetCode
> is the immutable-trie flavour of LC 421 / LC 677
> **Harness** FastIO required

---

## 1. The problem

You maintain a *list* of arrays. Initially the list holds one array of
`n` values. Process `q` operations: set position `a` of array `k` to
`x`; report the sum of `[a,b]` in array `k`; or copy array `k` and
append the copy to the end of the list.

**Input.** First line: `n` and `q`. Second line: the `n` initial
values. Then `q` lines, each `1 k a x`, `2 k a b`, or `3 k`.

**Output.** One line per type-2 query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| Values `tᵢ`, `x` | `1 ≤ tᵢ, x ≤ 10⁹` |
| Range | `1 ≤ a ≤ b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 6
2 3 1 2 5
3 1
2 1 1 5
2 2 1 5
1 2 2 5
2 1 1 5
2 2 1 5

Output
13
13
13
15
```

Array 1 is `2 3 1 2 5`, sum `13`. Array 2 is its copy, also `13`.
Setting position `2` of array 2 to `5` makes it `2 5 1 2 5`, so array
1 still sums to `13` while array 2 now sums to `15`.

---

## 2. What is really being asked

**The copy is the whole problem.** Sums and point updates on one array
are a first-week segment tree. What makes this five stars is that
operation 3 must be effectively free, and the copies must be
independent afterwards.

**Materialising each copy is quadratic.** `q` copies of an `n`-array
is `q · n = 4·10¹⁰` cells — both the time to write them and, far
worse, `320 GB` of memory against a `512 MB` cap. Copying is
immediately, obviously impossible. That is a rare gift in a problem:
it tells you the answer before you have thought about it.

**So arrays must share storage, and sharing must survive writes.**
The structure that does this is a **persistent** segment tree: every
update returns a *new* root while leaving the old tree byte-for-byte
intact. A copy is then one integer assignment — two roots pointing at
the same nodes.

**A Java dev already knows this shape.** It is copy-on-write, the same
idea as `CopyOnWriteArrayList` or a Clojure vector: the update walks
one root-to-leaf path, clones exactly the nodes on that path, and
re-points everything else at the old subtrees. `log₂ n ≈ 18` clones
per write instead of `n` — that is the entire trick.

---

## 3. Brute force

**The honest first idea.** Keep an `ArrayList<long[]>`. Type 3 does
`list.add(list.get(k).clone())`. Type 1 writes one cell. Type 2 loops
the range and sums. Correct, and the version you say out loud first.

**Cost.** Time `O(q · n)`, space `O(q · n)`.

```
memory = q · n · 8 bytes
       = 2·10⁵ × 2·10⁵ × 8 = 3.2 × 10¹¹ bytes = 320 GB
limit  = 512 MB                        ⇒  ~625× over
```

**Read it as:** long before the time limit bites, the copies alone
need six hundred times the memory the judge gives you. Memory is the
binding constraint here, not speed.

- adding a segment tree per array does not help: `q` trees of `4n`
  nodes is the same `O(qn)` and the copy is still `O(n)`
- there is no "just copy lazily" fix in a mutable structure, because
  a later write to either copy has to be invisible to the other

---

## 4. Optimal approach

**Step 1 — one immutable node pool.** Nodes live in three parallel
arrays — `lc`, `rc`, `sum` — and are never modified after creation.
Index `0` is a null sentinel with `sum[0] = 0`. A "tree" is just the
`int` index of its root.

**Step 2 — path copying.** A point update clones only the nodes on
the root-to-leaf path and reuses every sibling subtree:

```
version 1  (array 2 3 1 2 5)

              r1 :13
             /        \
        [1..3] 6     [4..5] 7
        /      \      /     \
  [1..2] 5   [3] 1  [4] 2  [5] 5
   /     \
[1] 2  [2] 3

set position 2 := 5   →   version 2

           ●r2 :15
           /        \
    ●[1..3] 8        └──── shares ────▶ [4..5] 7
      /     \                             /     \
●[1..2] 7   └── shares ──▶ [3] 1       [4] 2  [5] 5
  /    \
[1] 2  ●[2] 5
  ▲
  └── shared with version 1

● = freshly allocated node.  4 new nodes here;
    ⌈log₂ n⌉ + 1 = 19 new nodes at n = 2·10⁵.
```

**Read it as:** everything off the write path is pointed at, not
copied, so both versions stay correct and the new version costs
`O(log n)` memory instead of `O(n)`.

- `●` — allocated by this update
- version 1's root still reaches the *old* `[2] = 3` leaf, which is
  why its sum is still `13`

**Step 3 — a copy allocates nothing.** `roots[++versions] = roots[k]`.
Two roots now denote the same tree; the next write to either one
forks a fresh path and they diverge. This is the payoff.

**Step 4 — queries are the ordinary segment-tree descent**, started
from the requested version's root. Nothing about querying changes.

**Step 5 — size the pool exactly.** Build costs `2n − 1` nodes; each
type-1 update costs at most `⌈log₂ n⌉ + 1 ≤ 19`. So

```
pool ≥ 2n + 20q  = 2·(2·10⁵) + 20·(2·10⁵) = 4.4 × 10⁶ nodes
bytes = 4.4·10⁶ × (4 + 4 + 8) = 70 MB      (limit 512 MB)
```

**Read it as:** two `int[]` for the child pointers and one `long[]`
for the sums, 16 bytes a node — comfortably inside the cap, but only
because the pool is flat arrays and not 4.4 million Java objects.

**Invariant.** A node, once written, is never written again. Every
root that ever existed still describes exactly the array it described
at the moment it was created.

---

## 5. Java solution

Indexing note: **the array is 1-indexed** (`1 … n`), **versions are
1-indexed** (`roots[1]` is the initial array, matching CSES's
numbering of the list), and **node `0` is the null sentinel**, which
is why `sum[0]` must stay `0` and `cnt` starts at `0` with `++cnt`.
Recursion depth is `18`, so no big-stack thread is needed.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] lc, rc;
    static long[] sum;
    static int cnt = 0;              // node 0 = null sentinel

    static int node(int l, int r, long s) {
        int v = ++cnt;
        lc[v] = l; rc[v] = r; sum[v] = s;
        return v;
    }

    static int build(int l, int r, int[] a) {
        if (l == r) return node(0, 0, a[l]);
        int m = (l + r) >>> 1;
        int L = build(l, m, a), R = build(m + 1, r, a);
        return node(L, R, sum[L] + sum[R]);
    }

    // returns the ROOT of a new version; v is left untouched
    static int set(int v, int l, int r, int pos, long x) {
        if (l == r) return node(0, 0, x);
        int m = (l + r) >>> 1;
        if (pos <= m) {
            int L = set(lc[v], l, m, pos, x);
            return node(L, rc[v], sum[L] + sum[rc[v]]);
        }
        int R = set(rc[v], m + 1, r, pos, x);
        return node(lc[v], R, sum[lc[v]] + sum[R]);
    }

    static long query(int v, int l, int r, int ql, int qr) {
        if (qr < l || r < ql) return 0;
        if (ql <= l && r <= qr) return sum[v];
        int m = (l + r) >>> 1;
        return query(lc[v], l, m, ql, qr)
             + query(rc[v], m + 1, r, ql, qr);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] a = new int[n + 1];
        for (int i = 1; i <= n; i++) a[i] = io.nextInt();

        int pool = 2 * n + 20 * q + 10;
        lc = new int[pool];
        rc = new int[pool];
        sum = new long[pool];

        int[] roots = new int[q + 2];
        int versions = 1;
        roots[1] = build(1, n, a);

        for (int t = 0; t < q; t++) {
            int type = io.nextInt();
            int k = io.nextInt();
            if (type == 1) {
                int pos = io.nextInt();
                long x = io.nextLong();
                roots[k] = set(roots[k], 1, n, pos, x);
            } else if (type == 2) {
                int l = io.nextInt(), r = io.nextInt();
                io.println(query(roots[k], 1, n, l, r));
            } else {
                roots[++versions] = roots[k];   // O(1) copy
            }
        }
        io.flush();
    }

    // ---------- reusable harness ----------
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

        int nextInt() throws IOException { return (int) nextLong(); }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Clone the array | `O(q·n)` | `O(q·n)` | 320 GB → MLE |
| One tree per array | `O(q·n)` | `O(q·n)` | 1.3 TB → MLE |
| Persistent seg tree | `O((n+q) log n)` | `O(n + q log n)` | ~0.4 s → AC |

`q log n ≈ 3.6·10⁶` node allocations and about the same number of
reads. Memory is the `70 MB` node pool, all of it flat primitive
arrays.

---

## 7. Gotchas

- **Type 1 must reassign `roots[k]`.** `set` returns a new root and
  changes nothing in place; dropping the return value makes every
  update a silent no-op that still passes the first sample line.
- **Never mutate a node after creation.** The tempting optimisation
  "if the child did not change, write into the old node" destroys
  every version that shares it. Immutability is the correctness
  argument, not a style preference.
- **Size the pool before you build.** `2n + 20q` is the safe bound.
  Under-sizing gives `ArrayIndexOutOfBoundsException` only on the
  large tests — the sample needs about 13 nodes.
- **`long` sums.** `n · max value = 2·10⁵ × 10⁹ = 2·10¹⁴`, which is
  five orders of magnitude past `int`. Toolkit trap 3.
- **`sum[0]` must stay `0`.** Leaves point at node `0`, and `query`
  reads `sum[lc[v]]` on the recursive path. Java zero-fills, so this
  is free — but only if you reserve index `0` and start `cnt` at `0`.
- **Versions are numbered from 1 and only type 3 creates one.**
  A type-1 update does *not* append a new array to the list; it
  replaces array `k` in place from the user's point of view.

---

## 8. Interview angle

- **What is probed:** do you know that "copy this whole structure
  cheaply" means persistence, and can you state the cost — `O(log n)`
  new nodes per write, `O(1)` per copy? Saying "path copying, like a
  persistent trie" is the recognised answer.
- **The follow-up:** "now support range updates on a version too."
  Lazy tags and persistence fight: a push mutates children, which
  breaks sharing. The fix is *lazy without push* — keep the tag on
  the node and accumulate it on the way down during a query.
- **Second follow-up:** "k-th smallest in a range." That is the
  famous persistent-segment-tree application: build one version per
  prefix over the value axis, then walk two roots in lock-step and
  subtract counts. Same code, different payload.
- **Transfers to:** the immutable-collection reasoning behind
  `CopyOnWriteArrayList`, Git's object model, and any MVCC snapshot
  design — all are path copying with a different node payload.
