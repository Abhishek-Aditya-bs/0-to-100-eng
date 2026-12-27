# 14. Lines and Queries II

> **CSES 3430** · [Task page](https://cses.fi/problemset/task/3430)
> **Difficulty** ★★★★☆ · **Pattern** Li Chao over canonical intervals
> **LeetCode cousin** none — pure CP (interval-restricted CHT)
> **Harness** FastIO required

## 1. The problem

Same shape as *Lines and Queries I*, except a line is only **alive on a
window** of the x-axis:

- `1 a b l r` — add the line `y = a·x + b`, active for `l ≤ x ≤ r`
- `2 x` — print the largest `y` any **active** line takes at `x`, or
  `NO` if no line is active there

**Input.** Line 1: `n`. Then `n` query lines.
**Output.** One line per type-2 query: an integer, or `NO`.

| Quantity | Bound |
|---|---|
| `n` | `1 … 2·10⁵` |
| `a`, `b` | `−10⁹ … 10⁹` |
| `x` | `0 … 10⁵` |
| `l`, `r` | `0 ≤ l ≤ r ≤ 10⁵` |

Limits: 1.00 s · 512 MB.

**Example**

```
6
1 1 2 1 3
2 3
2 4
1 0 4 1 5
2 3
2 4
```
```
5
NO
5
4
```

`y = x+2` lives on `[1,3]`, so at `x = 3` it gives `5`, and at `x = 4`
nothing is alive → `NO`. After `y = 4` on `[1,5]` joins, `x = 3` still
answers `max(5, 4) = 5` but `x = 4` now answers `4`, because `x+2` is
still dead there.

## 2. What is really being asked

**The object.** Each insert is a **line segment of the function plane**,
not a full line: the pair `(a, b)` together with a validity window. The
query asks for the upper envelope of only the windows that cover `x`.
Compared with problem 3429, one axis of freedom is added — an insert now
carries a range — and one guarantee is removed: the answer set can be
empty.

**The trap the "NO" creates.** A legitimate answer can be extremely
negative: `a = −10⁹`, `x = 10⁵`, `b = −10⁹` gives `−1.0001·10¹⁴`. So
`NO` cannot be encoded as `−1`, or as any value a real line could take.
It needs a sentinel far outside the achievable range.

**The insight that saves you a second data structure.** You might reach
for a Fenwick tree over `[0,10⁵]` with `+1` on `[l,r]` just to answer
"is anything alive at `x`". You do not need it. If the Li Chao tree is
fed through the segment tree's **canonical decomposition**, then a line
is physically stored only inside subtrees whose leaves lie in `[l, r]`.
A query at `x` walks one root-to-leaf path, so **every line it can
possibly touch is already known to cover `x`**. Seeing no line at all
*is* the `NO` condition. That lemma is the whole problem.

**Coordinate bound and the magnitude that matters.**

```
|a| ≤ 10⁹, x ≤ 10⁵, |b| ≤ 10⁹
|a·x + b| ≤ 10⁹·10⁵ + 10⁹ ≈ 1.0·10¹⁴   (int overflows ~50 000×)
sentinel  = Long.MIN_VALUE / 4 ≈ −2.3·10¹⁸  (four orders below that)
```

**Read it as:** every evaluation is a `long`, and the "no line" marker
sits four orders of magnitude below the most negative real answer, so it
can never be produced by an actual line.

## 3. Brute force

**The honest first idea.** Keep a list of `(a, b, l, r)`. Each type-2
query scans it, skips the entries whose window misses `x`, and maxes the
rest; print `NO` if nothing survived.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵, worst split 10⁵ inserts and 10⁵ queries
work = 10⁵ × 10⁵ = 10¹⁰ evaluations
Java does ~10⁸ simple ops/s ⇒ ~100 s ⇒ TLE (limit 1.00 s)
```

**The "fill the range" patch is worse.** Maintaining `best[0…10⁵]` and
refreshing `[l, r]` on each insert costs `O(r − l)` per insert, up to
`10⁵`, so `10¹⁰` writes — and it is *also* wrong the moment you want to
know whether any line is alive, since you would have to distinguish a
cell never written from a cell written with a very negative value.

## 4. Optimal approach

One **Li Chao tree over `[0, X]`**, `X = 10⁵`, with **segment insert**.

**Step 1 — decompose the window.** Descend from the root; the nodes
whose intervals are fully inside `[l, r]` while their parents are not
form the **canonical decomposition** of `[l, r]`. They tile `[l, r]`
exactly, they are pairwise disjoint, and there are `O(log X)` of them.

**Step 2 — Li Chao inside each canonical node.** Run the ordinary
full-line insert (problem 3429's `addLine`) restricted to that node's
subtree: the loser sinks one level per step and can never escape the
subtree.

```
domain 0..7, a line active on [1,6]

                 [0..7]
               /        \
          [0..3]          [4..7]
          /    \          /     \
     [0..1]  [2..3]*  [4..5]*  [6..7]
      /  \                      /   \
 [0..0] [1..1]*             [6..6]* [7..7]

  * = canonical nodes; together they tile [1,6] exactly

  query x = 3 : [0..7] → [0..3] → [2..3]* → [3..3]
                meets exactly ONE starred node  ⇒ line is seen
  query x = 7 : [0..7] → [4..7] → [6..7] → [7..7]
                meets NO starred node           ⇒ line invisible
```

**Read it as:** the canonical nodes partition the live window, so the
path to a covered leaf hits exactly one of them and the path to an
uncovered leaf hits none.

- `*` — a canonical node of `[l, r]`
- the path is the sequence of nodes from the root down to leaf `x`

**The containment lemma (both directions).**

1. *Soundness.* Any line the query meets at node `u` was inserted into
   some canonical node `v` with `u` inside `v`'s subtree. Since `u` is
   on the path to `x`, `x ∈ range(u) ⊆ range(v) ⊆ [l, r]`. So every line
   the query sees really is active at `x`. Hence "path empty ⇒ `NO`".
2. *Completeness.* If `x ∈ [l, r]`, then `x` lies in exactly one
   canonical node `v`, and `v` is an ancestor of leaf `x`. Inside `v`'s
   subtree Li Chao's own invariant says the root-to-leaf max is exact.
   So no active line is missed. ∎

**Invariant.** For every node `v` and every `x` in `v`'s interval, the
max of the lines parked from `v` down to leaf `x` equals the true max at
`x` over all lines routed into `v`'s subtree — and every such line is
active at `x`.

**Cost.** `O(log X)` canonical nodes, each an `O(log X)` push-down, so
`O(log² X) ≈ 290` per insert; a query is one `O(log X)` walk.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MAXX = 100000;     // x, l, r lie in [0, 1e5]
    static final long NEG = Long.MIN_VALUE / 4;
    static final long[] la = new long[4 * (MAXX + 1)];
    static final long[] lb = new long[4 * (MAXX + 1)];
    static final boolean[] has = new boolean[4 * (MAXX + 1)];

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        for (int q = 0; q < n; q++) {
            if (io.nextInt() == 1) {
                long a = io.nextInt();
                long b = io.nextInt();
                int l = io.nextInt(), r = io.nextInt();
                addSeg(1, 0, MAXX, l, r, a, b);
            } else {
                long v = query(io.nextInt());
                io.println(v == NEG ? "NO" : Long.toString(v));
            }
        }
        io.flush();
    }

    static long at(int v, long x) { return la[v] * x + lb[v]; }

    // Full-line Li Chao insert, confined to v's subtree.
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

    // Canonical decomposition of [l,r], then Li Chao in each piece.
    static void addSeg(int v, int lo, int hi, int l, int r,
                       long a, long b) {
        if (r < lo || hi < l) return;
        if (l <= lo && hi <= r) { addLine(v, lo, hi, a, b); return; }
        int mid = (lo + hi) >>> 1;
        addSeg(2 * v, lo, mid, l, r, a, b);
        addSeg(2 * v + 1, mid + 1, hi, l, r, a, b);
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
| Scan every stored window | `O(n²)` | `O(n)` | `10¹⁰` → TLE |
| Fill `[l,r]` per insert | `O(n·X)` | `O(X)` | `10¹⁰` → TLE |
| Li Chao + seg insert | `O(n log²X)` | `O(X)` | `5.8·10⁷` → 0.17 s |

`log X ≈ 17`, so an insert is about `17 × 17 ≈ 290` steps and a query
about `17`. Memory is three arrays of `4·(X+1)` entries, roughly 7 MB.

## 7. Gotchas

- **`NO` needs a sentinel, not `−1`.** Real answers reach `−10¹⁴`.
  Compare against `Long.MIN_VALUE/4` and only then print `NO`; any
  numeric sentinel inside the achievable band produces wrong answers on
  the negative-slope tests.
- **Never divide the sentinel's job.** Do not track activity with a
  separate Fenwick tree "because the envelope might be empty" — the
  containment lemma makes it redundant, and a second structure is a
  second place to get the `l`/`r` inclusivity wrong.
- **Windows are closed and can be a single point.** `l ≤ r` (not
  `l < r`), so `1 a b 7 7` is legal and must answer at exactly `x = 7`.
  `addSeg` handles it: `[7,7]` decomposes to the single leaf.
- **`addSeg` recursion is fine, `addLine` must not recurse.** `addSeg`
  goes `log X ≈ 17` deep; but writing `addLine` recursively nests
  another 17 frames under *each* canonical node. The iterative
  `while(true)` version keeps the stack flat and is measurably faster.
- **`long` for `a`, `b` and every comparison operand.** Toolkit trap 3:
  an `int` product wraps silently, the tree stays self-consistent, and
  you get wrong answers rather than a crash.
- **Nothing is ever deleted here.** If a variant let you *remove* a
  line, this structure breaks — you would need Li Chao over a segment
  tree indexed by *time*, inserting each line into the `O(log n)`
  canonical time-intervals of its lifetime and answering by DFS.

## 8. Interview angle

- The probe is **"restrict a data structure to an interval without
  rebuilding it"**. Canonical decomposition is the general answer and it
  reappears everywhere: interval-stabbing counts, offline dynamic
  connectivity, segment-tree-on-time DP.
- Expect **"how do you know nothing is alive?"** The strong answer is
  the containment lemma, not an extra counter. Stating it shows you
  understand where the structure physically puts a line.
- Natural follow-up: **"now support deletions"** → segment tree on the
  time axis plus a rollback-capable Li Chao, or a kinetic segment tree.
  Second follow-up: **"`x` up to `10⁹`"** → dynamic nodes allocated on
  demand, same algorithm.
- Transfers to any DP where a transition is only valid for a range of
  states, `dp[i] = max over j with x_i ∈ [l_j, r_j]` of `m_j·x_i + c_j`.
