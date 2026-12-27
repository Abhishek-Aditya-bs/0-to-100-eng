# 16. Subarray Sum Queries II

> **CSES 3226** · [Task page](https://cses.fi/problemset/task/3226)
> **Difficulty** ★★★★☆ · **Pattern** Non-commutative segment tree query
> **LeetCode cousin** Maximum Subarray (LC 53) — LC 53 restricted to an
> arbitrary window, answered `q` times
> **Harness** FastIO required

---

## 1. The problem

You have a fixed array of `n` integers and `q` queries. Each query
gives `a` and `b` and asks for the **maximum subarray sum inside the
window `[a, b]`** — the subarray must lie entirely within the window.
The empty subarray is allowed, so the answer is never negative. The
array never changes.

**Input.** Line 1: `n` and `q`. Line 2: the `n` values. Then `q` lines
of `a b`.

**Output.** One line per query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `−10⁹ ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |

Time limit 1.00 s, memory limit 512 MB.

**Example.**

```
Input
8 4
2 5 1 -2 3 -1 -7 1
2 4
2 5
6 7
4 8

Output
6
7
0
3
```

`[2,4]` holds `5 1 -2`, best is `5+1 = 6`. `[2,5]` holds `5 1 -2 3`,
best is the whole thing, `7`. `[6,7]` holds `-1 -7`, so the empty
subarray wins with `0`. `[4,8]` holds `-2 3 -1 -7 1`, best is `3`.

---

## 2. What is really being asked

**This is the previous problem with the axes swapped.** CSES 1190 was
point-update plus a whole-array answer; here the array is frozen and
the *window* moves. The node summary is identical — the new work is
entirely in the query.

**A sparse table is the reflex, and it does not fit.** With no updates,
the instinct is "idempotent range operator ⇒ sparse table, `O(1)` per
query". Two problems. First, max-subarray merge is **not idempotent**:
overlapping halves double-count the seam, so the sparse-table trick of
covering `[a,b]` with two overlapping power-of-two blocks is simply
wrong here. Second, the table would store four `long`s per cell:

```
n log n × 4 × 8 bytes
  = 2·10⁵ × 18 × 4 × 8  ≈ 115 MB
```

**Read it as:** even if the merge were idempotent, four 8-byte fields
across all `18` sparse-table levels would eat most of the 512 MB limit
before the input is read.

**So it is a segment tree, and the query must respect order.** Max
subarray merge is associative but **not commutative** — `L ⊕ R ≠ R ⊕ L`
— so a range query cannot just fold the canonical nodes into one
accumulator in whatever order the loop visits them. That single fact is
what makes this a genuinely different problem from a range-sum query.

---

## 3. Brute force

**The honest first answer.** For each query run Kadane over `x[a..b]`.

**Cost.** Time `O(q·n)`, space `O(n)`.

```
n = 2·10⁵ , q = 2·10⁵
q · n = 4·10¹⁰ additions
Java  ≈ 10⁸ simple ops/s  ⇒  ~400 s
```

**Read it as:** a linear scan per query is four hundred times the
budget, so the per-query cost has to drop to a logarithm.

- Kadane is already optimal for one window; the repetition is the cost
- prefix sums do not help: max subarray is `max over (i,j)` of
  `P[j] − P[i]`, which is a 2D max, not a prefix difference

**The near-miss to reject out loud.** "Precompute the answer for every
`(a, b)`." That is `n²/2 = 2·10¹⁰` cells — one order of magnitude past
the memory limit before you even fill them.

---

## 4. Optimal approach

### The node tuple (same as CSES 1190)

```
  sum  total of the slice
  pre  best prefix sum    (≥ 0, empty prefix allowed)
  suf  best suffix sum    (≥ 0, empty suffix allowed)
  bst  best subarray sum  (≥ 0, empty subarray allowed)

  merge(L, R):
    sum = L.sum + R.sum
    pre = max( L.pre , L.sum + R.pre )
    suf = max( R.suf , R.sum + L.suf )
    bst = max( L.bst , R.bst , L.suf + R.pre )
```

**Read it as:** the best block of a concatenation lives in the left
part, in the right part, or across the seam — and the seam case is the
left part's best suffix glued to the right part's best prefix.

- leaf for value `v`: `sum = v`, `pre = suf = bst = max(v, 0)`
- the identity tuple is `(0, 0, 0, 0)` — a genuine identity, which is
  why an empty accumulator is safe to start from

### Why the query needs two accumulators

A bottom-up iterative query walks *upwards from both ends*. It emits
the canonical nodes on the left boundary in **increasing** position
order and the nodes on the right boundary in **decreasing** position
order. Because the merge is not commutative, they must go into two
separate accumulators and be joined once at the end.

```
 query [2,6] , sz = 8 , leaves live at 8..15

   l = 2 + 8 = 10          r = 6 + 8 + 1 = 15

   step 1   l=10 even → nothing
            r=15 odd  → r-- (14) , R ← node14 = [6,6]
            l→5   r→7
   step 2   l=5  odd  → L ← node5 = [2,3] , l=6
            r=7  odd  → r-- (6)  , R ← node6 ⊕ R = [4,6]
            l→3   r→3  →  l == r , stop

   answer = merge(L, R) = merge([2,3], [4,6]) = [2,6]  ✓
```

**Read it as:** `L` grows by appending on its right, `R` grows by
prepending on its left, and the two halves meet exactly once — so the
canonical nodes are combined in true left-to-right order.

- `if (l & 1) L ← L ⊕ node[l++]` — `l` is a right child, so its whole
  subtree is inside the range and its left sibling is not
- `if (r & 1) R ← node[--r] ⊕ R` — mirror image on the right boundary
- the loop stops when the two frontiers meet, after `≤ 2 log₂ n` merges

### Why the power-of-two padding is mandatory here

Sized at a raw `n`, a bottom-up tree stores the leaves in a **rotated**
order, so "increasing index" no longer means "increasing position".
Padding `sz` up to a power of two restores true left-to-right leaf
order, and the padded tail holds the identity tuple, so it can never
change an answer.

**Invariant.** At every step of the loop, `L` is exactly the merge of
all array cells of `[a,b]` already consumed from the left, and `R` is
exactly the merge of all cells already consumed from the right, in
their true order.

**Indexing convention.** Input `a`, `b` are **1-indexed inclusive**;
`query` takes **0-indexed inclusive** bounds, so the call site is
`query(a − 1, b − 1)`; inside, the half-open leaf frontier is
`[l + sz, r + sz + 1)`. Three conversions, one place each.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int sz;                    // padded leaf count, power of 2
    static long[] sm, pf, sf, bs;     // nodes 1 .. 2*sz-1

    static void setLeaf(int i, long v) {
        sm[i] = v;
        long p = Math.max(v, 0L);     // empty block always allowed
        pf[i] = p; sf[i] = p; bs[i] = p;
    }

    static void pull(int i) {
        int l = i << 1, r = l | 1;
        sm[i] = sm[l] + sm[r];
        pf[i] = Math.max(pf[l], sm[l] + pf[r]);
        sf[i] = Math.max(sf[r], sm[r] + sf[l]);
        bs[i] = Math.max(Math.max(bs[l], bs[r]),
                         sf[l] + pf[r]);
    }

    // two accumulators: L grows rightwards, R grows leftwards
    static long ls, lp, lf, lb, rs, rp, rf, rb;

    static void pushL(int i) {        // L <- L merge node(i)
        long ns = ls + sm[i];
        long np = Math.max(lp, ls + pf[i]);
        long nf = Math.max(sf[i], sm[i] + lf);
        long nb = Math.max(Math.max(lb, bs[i]), lf + pf[i]);
        ls = ns; lp = np; lf = nf; lb = nb;
    }

    static void pushR(int i) {        // R <- node(i) merge R
        long ns = sm[i] + rs;
        long np = Math.max(pf[i], sm[i] + rp);
        long nf = Math.max(rf, rs + sf[i]);
        long nb = Math.max(Math.max(bs[i], rb), sf[i] + rp);
        rs = ns; rp = np; rf = nf; rb = nb;
    }

    static long query(int l, int r) { // 0-indexed, inclusive
        ls = lp = lf = lb = 0;        // identity tuple
        rs = rp = rf = rb = 0;
        for (l += sz, r += sz + 1; l < r; l >>= 1, r >>= 1) {
            if ((l & 1) != 0) pushL(l++);
            if ((r & 1) != 0) pushR(--r);
        }
        return Math.max(Math.max(lb, rb), lf + rp);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        sz = 1;
        while (sz < n) sz <<= 1;
        sm = new long[2 * sz]; pf = new long[2 * sz];
        sf = new long[2 * sz]; bs = new long[2 * sz];

        for (int i = 0; i < n; i++) setLeaf(sz + i, io.nextInt());
        // leaves sz+n .. 2*sz-1 stay (0,0,0,0) = the identity
        for (int i = sz - 1; i >= 1; i--) pull(i);

        for (int t = 0; t < q; t++) {
            int a = io.nextInt(), b = io.nextInt();
            io.println(query(a - 1, b - 1));
        }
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

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = q = 2·10⁵ |
|---|---|---|---|
| Kadane per query | `O(q·n)` | `O(n)` | ~400 s — TLE |
| All-pairs table | `O(n²)` | `O(n²)` | 2·10¹⁰ cells — impossible |
| Sparse table | `O(1)` query | `O(n log n)` | ~115 MB *and* wrong |
| Segment tree | `O(n + q log n)` | `O(n)` | ~4·10⁶ — easy |

Build is `O(n)` because a bottom-up build touches each node once. Each
query does at most `2·log₂ n = 36` merges of four `long`s.

---

## 7. Gotchas

- **Two accumulators, not one.** Folding every canonical node into a
  single accumulator is the classic bug. It gives the right answer for
  range *sum* (commutative) and silently wrong answers here — and it
  usually still passes the sample, because small windows produce only
  one or two canonical nodes.
- **`pushR` merges `node ⊕ R`, not `R ⊕ node`.** The argument order in
  `pushR` is the mirror of `pushL`; copying `pushL` and renaming the
  variables is how this breaks.
- **`long` throughout.** `2·10⁵ × 10⁹ = 2·10¹⁴`. Every field, every
  temporary, and the printed value are `long`.
- **The empty subarray is allowed.** Clamp leaves at `max(v, 0)` and
  start the accumulators at `(0,0,0,0)`. Query `[6,7]` in the sample is
  all-negative and must print `0`, not `−1`.
- **Pad `sz` to a power of two.** Without it the leaves are rotated and
  the non-commutative merge combines the wrong sequence. This is the
  one structural requirement the iterative tree imposes.
- **`query(a − 1, b − 1)`, then `r + sz + 1` inside.** The function
  takes an inclusive 0-indexed range and converts to a half-open leaf
  frontier itself. Do the conversion in exactly one place.

---

## 8. Interview angle

- **The probe is "is your operator commutative?"** Most candidates have
  written an iterative segment tree for range sum and never noticed the
  loop combines nodes out of order. Naming the issue before you are
  asked is a strong signal.
- **Expect "why not a sparse table?"** The answer has two halves:
  max-subarray merge is not idempotent, so overlapping blocks
  double-count the seam; and the four-field node would cost about
  115 MB across `log n` levels. Give both.
- **The natural follow-up is to re-add updates.** Then you are back at
  CSES 1190, and the same tree serves both — point update on the way
  up, range merge on the way down. Say that the node tuple is the
  reusable asset, not the query code.
- **Transfers to LC 53 and LC 918.** Maximum Subarray, Maximum Sum
  Circular Subarray. The segment-tree tuple is also the standard answer
  to "max subarray with updates" in a systems-design-flavoured round.
