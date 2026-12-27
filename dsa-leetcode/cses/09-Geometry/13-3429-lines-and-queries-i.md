# 13. Lines and Queries I

> **CSES 3429** · [Task page](https://cses.fi/problemset/task/3429)
> **Difficulty** ★★★☆☆ · **Pattern** Li Chao tree, online upper envelope
> **LeetCode cousin** none — pure CP (the convex hull trick)
> **Harness** FastIO required

## 1. The problem

Maintain a set of lines under two operations, interleaved and online:

- `1 a b` — insert the line `y = a·x + b`
- `2 x` — print the largest `y` any inserted line takes at `x`

**Input.** Line 1: `n`, the number of queries. Then `n` lines, each
`1 a b` or `2 x`. The first query is always type 1.
**Output.** One integer per type-2 query.

| Quantity | Bound |
|---|---|
| `n` | `1 … 2·10⁵` |
| `a`, `b` | `−10⁹ … 10⁹` |
| `x` | `0 … 10⁵` |
| Limits | 1.00 s · 512 MB |

**Example**

```
6
1 1 2
2 1
2 3
1 0 4
2 1
2 3
```
```
3
5
4
5
```

Only `y = x + 2` exists for the first two queries: `1+2 = 3` and
`3+2 = 5`. Then `y = 4` joins, so at `x = 1` the max becomes
`max(3, 4) = 4`, while at `x = 3` it stays `max(5, 4) = 5`.

## 2. What is really being asked

**Name the object.** A set of lines has an **upper envelope**: the
pointwise maximum `E(x) = max_i (a_i·x + b_i)`. `E` is convex and
piecewise linear, and a type-2 query is one sample of it. So this is
"maintain a convex upper envelope under insertions, answer point
queries" — the **convex hull trick** with the two hard modifiers
attached: arbitrary slope order and online queries.

**Why those modifiers hurt.** The textbook CHT keeps the hull in a
monotone deque and requires slopes to arrive sorted, so a new line is
appended and a few dominated lines are popped. Here slopes arrive in
any order, so an insert can land in the middle of the hull and evict an
arbitrary run of it. And because queries interleave with inserts, you
cannot sort the input first and go offline.

**The escape hatch is `x`'s tiny range.** `x ≤ 10⁵`, not `10⁹`. The
answer is only ever needed at `100 001` integer points, so you may build
a structure **over the x-axis itself** rather than over the hull. That
is exactly what a **Li Chao tree** is: a segment tree on `[0, 10⁵]`
where each node parks one line.

**Coordinate bound and the magnitude that matters.** `|a| ≤ 10⁹` and
`x ≤ 10⁵`, so `|a·x| ≤ 10¹⁴` and `|a·x + b| ≤ 1.0001·10¹⁴`.

```
max int  = 2 147 483 647            ≈ 2.1·10⁹
|a·x + b| ≤ 10⁹·10⁵ + 10⁹ ≈ 1.0·10¹⁴   (overflows int ~50 000×)
```

**Read it as:** every line evaluation, every comparison operand and the
printed answer are `long`. Nothing in this problem fits in `int`.

## 3. Brute force

**The honest first idea.** Keep an `ArrayList` of `(a, b)` pairs. On a
type-2 query, loop over all of them and take the max. Inserting is
`O(1)`, querying is `O(k)` with `k` lines so far.

**Cost.** Time `O(n²)` worst case, space `O(n)`.

```
n = 2·10⁵, half inserts and half queries
work ≈ (10⁵ lines) × (10⁵ queries) = 10¹⁰ evaluations
Java does ~10⁸ simple ops/s ⇒ ~100 s ⇒ TLE (limit 1.00 s)
```

**The obvious second idea, also dead.** Keep `best[0 … 10⁵]` and, on
each insert, refresh all `100 001` cells. Queries become `O(1)`, but
inserts cost `10⁵` each:

```
10⁵ inserts × 10⁵ cells = 10¹⁰ writes ⇒ TLE again
```

Both brute forces spend `10¹⁰`; the difference is only *which* side pays.
Li Chao splits the bill: `O(log X)` for each.

## 4. Optimal approach

Build a segment tree over `[0, X]` with `X = 10⁵`. **Each node stores at
most one line** — whichever line routed through that node is highest at
the node's midpoint. Nothing is ever deleted.

**Worked trace on the sample's two lines.**

```
x:          0    1    2    3    4    5
L1 = x+2:   2    3    4    5    6    7
L2 = 4:     4    4    4    4    4    4
envelope:   4    4    4    5    6    7
winner:    L2   L2  tie   L1   L1   L1
           └────┬────┘   └─────┬─────┘
             L2 on top      L1 on top
```

**Read it as:** two lines split the axis into at most two bands, because
`L1 − L2` is itself a line and a line has at most one root.

**The insert rule.** At node `[lo, hi]`, `mid = (lo+hi)/2`, with stored
line `S` and incoming line `N`:

```
   bl = (N is higher at lo)      bm = (N is higher at mid)

   if bm            : node keeps N, the loser is S
   else             : node keeps S, the loser is N
   if bl != bm      : loser descends LEFT   (crossing is in [lo,mid])
   else             : loser descends RIGHT
```

**Correctness, properly.** Write `W` for the midpoint winner now parked
at the node and `Z` for the loser. `W − Z` is a line, non-negative at
`mid`, so `Z` can exceed `W` on **at most one** of `[lo, mid)` and
`(mid, hi]` — a line crosses zero at most once. The endpoint verdict at
`lo` names that side: if the verdict flipped between `lo` and `mid`, the
crossing sits left of `mid`, otherwise `Z` can only win right of `mid`.
Push `Z` into that one child. On the other child `W` already dominates
`Z`, and `W` sits at an ancestor of every leaf in that child, so the
root-to-leaf max is still correct there. Induct down to `lo == hi`,
where the node simply keeps the pointwise winner. ∎

**Invariant.** For every node `v` and every `x` in `v`'s interval, the
maximum of the lines stored on the path from `v` down to leaf `x` equals
the maximum, at `x`, of every line ever routed into `v`'s subtree.

**Steps.** (1) allocate `la`, `lb`, `has` of size `4·(X+1)`;
(2) an insert walks one root-to-leaf path, swapping at each level —
`O(log X)`, no recursion needed; (3) a query walks the same kind of path
and maxes the parked lines — `O(log X)`; (4) the statement guarantees
the first query is type 1, so the envelope is never empty.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MAXX = 100000;       // x lies in [0, 1e5]
    static final long NEG = Long.MIN_VALUE / 4;
    static final long[] la = new long[4 * (MAXX + 1)];
    static final long[] lb = new long[4 * (MAXX + 1)];
    static final boolean[] has = new boolean[4 * (MAXX + 1)];

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        for (int q = 0; q < n; q++) {
            int type = io.nextInt();
            if (type == 1) {
                long a = io.nextInt();
                long b = io.nextInt();
                addLine(1, 0, MAXX, a, b);
            } else {
                io.println(query(io.nextInt()));
            }
        }
        io.flush();
    }

    static long at(int v, long x) { return la[v] * x + lb[v]; }

    // One root-to-leaf walk; the loser sinks one level per step.
    static void addLine(int v, int lo, int hi, long a, long b) {
        while (true) {
            if (!has[v]) {
                has[v] = true; la[v] = a; lb[v] = b; return;
            }
            int mid = (lo + hi) >>> 1;
            boolean bl = a * lo + b > at(v, lo);
            boolean bm = a * mid + b > at(v, mid);
            if (bm) {                 // new line owns the middle
                long ta = la[v], tb = lb[v];
                la[v] = a; lb[v] = b; a = ta; b = tb;
            }
            if (lo == hi) return;
            if (bl != bm) { v = 2 * v; hi = mid; }
            else { v = 2 * v + 1; lo = mid + 1; }
        }
    }

    static long query(int x) {
        int v = 1, lo = 0, hi = MAXX;
        long best = NEG;
        while (true) {
            if (has[v]) {
                long t = at(v, x);
                if (t > best) best = t;
            }
            if (lo == hi) return best;
            int mid = (lo + hi) >>> 1;
            if (x <= mid) { v = 2 * v; hi = mid; }
            else { v = 2 * v + 1; lo = mid + 1; }
        }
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
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Scan all lines per query | `O(n²)` | `O(n)` | `10¹⁰` → TLE |
| Refresh all x per insert | `O(n·X)` | `O(X)` | `10¹⁰` → TLE |
| Li Chao tree | `O(n log X)` | `O(X)` | `3.4·10⁶` → 0.12 s |

`X = 10⁵`, so `log X ≈ 17`. Both operations are a single 17-step walk
with no allocation, which is why the constant is tiny.

## 7. Gotchas

- **`long` everywhere, including the comparison operands.** Writing
  `int cmp = a*lo + b` silently wraps at `2.1·10⁹` while the real value
  is `10¹⁴`, and the tree then parks the wrong line. This is toolkit
  trap 3 in its nastiest form: the structure stays *internally*
  consistent, so you get wrong answers, not a crash.
- **`a` and `b` can be negative** — the `FastIO.nextInt` above handles
  the leading `-`. A hand-rolled parser that forgets the sign fails on
  the very first hidden test.
- **Compare with strict `>`, and compare the same pair of x values in
  both tests.** Mixing `>` at `lo` with `>=` at `mid` breaks the
  "at most one crossing" argument on ties and loops a line downward
  forever.
- **The domain is `x`'s range, not `a`'s.** The tree has `10⁵ + 1`
  leaves because `x ≤ 10⁵`. If a variant lets `x` reach `10⁹` you keep
  the same code but make the tree **dynamic** (allocate children on
  demand) — the algorithm does not change, only the allocation.
- **Size the arrays `4·(X+1)`.** They are `static final`, allocated once
  at class-init, so there is no per-query allocation cost and nothing to
  reset — this structure has no deletions.
- **No empty-envelope case here.** The statement promises the first
  query is type 1, so `query` always finds at least one line. Do not
  assume that in the sequel — problem 3430 removes the guarantee.

## 8. Interview angle

- The probe is **"a query is a max over a family of linear functions"**.
  Recognising that turns an `O(n²)` scan into `O(n log n)`; it is the
  single most transferable trick in DP optimisation.
- Expect **"why not a monotone deque?"** The answer names both
  blockers: slopes arrive unsorted, and the queries are online. Li Chao
  is immune to both, at the price of `O(X)` memory and a `log` on
  inserts.
- The follow-up is usually **"make it work for `x` up to `10⁹`"**
  (dynamic Li Chao, nodes allocated lazily) or **"support deletion"**
  (Li Chao over a segment tree on time — which is problem 3430's
  neighbourhood).
- Transfers to the CHT-optimised DP family: `dp[i] = max_j(m_j·x_i +
  c_j)`. Once you see that shape in a DP recurrence, this structure
  drops straight in.
