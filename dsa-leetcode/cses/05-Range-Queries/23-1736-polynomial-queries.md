# 23. Polynomial Queries

> **CSES 1736** · [Task page](https://cses.fi/problemset/task/1736)
> **Difficulty** ★★★★☆ · **Pattern** Lazy segment tree, AP tag
> **LeetCode cousin** Corporate Flight Bookings (LC 1109) — the same
> ramp update, but offline and with one query at the end
> **Harness** FastIO required

---

## 1. The problem

Maintain an array of `n` values under two operations. A type-1 update
on `[a,b]` adds `1` to position `a`, `2` to position `a+1`, `3` to
position `a+2`, and so on up to `b − a + 1` at position `b`. A type-2
query reports the sum of `[a,b]`.

**Input.** First line: `n` and `q`. Second line: the `n` initial
values. Then `q` lines, each `1 a b` (ramp update) or `2 a b` (sum).

**Output.** One line per type-2 query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| Values `tᵢ` | `1 ≤ tᵢ ≤ 10⁶` |
| Range | `1 ≤ a ≤ b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 3
4 2 3 1 7
2 1 5
1 1 5
2 1 5

Output
17
32
```

`4+2+3+1+7 = 17`. The update adds `1,2,3,4,5`, giving
`5 4 6 5 12`, which sums to `32`.

---

## 2. What is really being asked

**This is range-add-range-sum, except the thing you add is a ramp.**
The shape of the update is an arithmetic progression that starts at
`1` at the left end of the query range and steps by `1`. Everything
else — the sum query, the bounds, the structure — is CSES 1735 minus
the assign tag.

**A difference array almost works, and that is the trap.** Adding a
ramp to `[a,b]` is adding a constant `1` to the *difference* array on
`[a,b]`, plus a correction at `b+1`. That gives you `O(1)` updates
but `O(n)` queries, because recovering a sum needs a double prefix.
Offline with all updates first, that is the right answer (LC 1109).
Online with interleaved queries, it is `O(qn) = 4·10¹⁰`.

**So it is a lazy segment tree, and the only question is the tag.**
The naive tag is "one number: the value this node's leftmost cell
receives". It is wrong, and it is wrong in a way the sample does not
catch.

**Two ramps do not compose into a ramp of step 1.** Park `1,2,3,…` on
a node, then park `1,2,3,…` again, and the node holds `2,4,6,…` — an
arithmetic progression with common difference `2`. The tag must
therefore be the general pair `(b, d)`: first term and step. Then
composition is just componentwise addition, and the structure closes.

---

## 3. Brute force

**The honest first idea.** Keep the array. A type-1 update walks
`[a,b]` writing `arr[i] += i − a + 1`; a type-2 query walks `[a,b]`
summing. Six lines, obviously right.

**Cost.** Time `O(q · n)`, space `O(n)`.

```
q · n = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ cell touches
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one full-array update is `2·10⁵` writes and you get
`2·10⁵` operations, so the per-element approach is 400× over budget.

- the difference-array variant flips the cost, not the total: `O(1)`
  updates but an `O(n)` double prefix per query — same `4·10¹⁰`
- a plain Fenwick tree cannot help either: it encodes *constant*
  range add, and a ramp is not constant

---

## 4. Optimal approach

**Step 1 — what a ramp update actually writes.**

```
n = 6, update "1 2 5"  (ramp over cells 2..5)

 cell     1    2    3    4    5    6
 delta    0   +1   +2   +3   +4    0
                ▲
                └── the ramp always restarts at 1 at cell a
```

**Step 2 — the tag is an arithmetic progression, not a number.** Give
node `[l..r]` the pair `(b, d)`, read as *"cell `l` owes `b`, cell
`l+1` owes `b+d`, cell `l+2` owes `b+2d`, …"*.

```
tag (b, d) on a node of length len:

  owed values:  b,  b+d,  b+2d,  …,  b+(len−1)d
  sum owed   =  b·len + d·(len·(len−1)/2)
```

**Read it as:** `len` copies of the first term, plus `d` times the
triangular number `0+1+…+(len−1)`, which is `len·(len−1)/2`.

- `b` — the amount owed by the node's **leftmost** cell
- `d` — the step; an incoming ramp always arrives with `d = 1`
- the `/2` is exact because `len·(len−1)` is always even

**Step 3 — why the step must be stored.** With `d` hard-coded to `1`:

```
(b₁, 1) then (b₂, 1)  →  b₁+b₂,  b₁+b₂+2,  b₁+b₂+4, …
                          that is an AP with difference 2
```

There is no single number that represents it, so two overlapping
updates on the same node would corrupt each other. Storing `d` makes
composition componentwise: `(b₁+b₂, d₁+d₂)`.

**Step 4 — pushing shifts the first term.** The right child does not
start at the node's left edge, so its first term is advanced:

```
node [l..r],  m = (l+r)/2,  lenL = m − l + 1

     tag (b, d)
     ┌──────────────┴──────────────┐
 [l..m] ← (b, d)        [m+1..r] ← (b + d·lenL, d)
                                    ▲
                                    └ skip the lenL terms
                                      the left child consumed
```

**Step 5 — landing a new update.** When the recursion reaches a node
`[l..r]` fully inside the query range `[a,b]`, the ramp value at cell
`l` is `l − a + 1`, so it parks the tag `(l − a + 1, 1)`. Nothing
below is touched.

**Trace on the sample.** `n = 5`, update `1 1 5` covers the root
whole: tag `(1−1+1, 1) = (1, 1)`, `len = 5`, so
`sum += 1·5 + 1·(5·4/2) = 5 + 10 = 15`, and `17 + 15 = 32`. ✓

**Invariant.** `sum[v]` is the true sum of node `v`'s segment, and
the tags on the root-to-`v` path are exactly the ramps that `v`'s
subtree has not been told about yet.

---

## 5. Java solution

Indexing note: **the array is 1-indexed** (`1 … n`) and **the tree is
1-indexed** (root `1`, children `2v` / `2v+1`), sized `4n`. The tag's
first term is measured from each node's own left endpoint `l`, never
from the array origin — that is what makes the push a shift by
`lenL` and not by `l`.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static long[] sum, lzB, lzD;   // tag = (first term, step)

    static void build(int v, int l, int r, int[] a) {
        if (l == r) { sum[v] = a[l]; return; }
        int m = (l + r) >>> 1;
        build(2 * v, l, m, a);
        build(2 * v + 1, m + 1, r, a);
        sum[v] = sum[2 * v] + sum[2 * v + 1];
    }

    // owe this node b, b+d, b+2d, ... across its len cells
    static void put(int v, int len, long b, long d) {
        sum[v] += b * len + d * ((long) len * (len - 1) / 2);
        lzB[v] += b;
        lzD[v] += d;
    }

    static void push(int v, int l, int r) {
        if (lzB[v] == 0 && lzD[v] == 0) return;
        int m = (l + r) >>> 1;
        int lenL = m - l + 1, lenR = r - m;
        put(2 * v, lenL, lzB[v], lzD[v]);
        // right child starts lenL terms further along the AP
        put(2 * v + 1, lenR, lzB[v] + lzD[v] * lenL, lzD[v]);
        lzB[v] = 0;
        lzD[v] = 0;
    }

    static void update(int v, int l, int r, int ql, int qr) {
        if (qr < l || r < ql) return;
        if (ql <= l && r <= qr) {
            put(v, r - l + 1, l - ql + 1, 1);
            return;
        }
        push(v, l, r);
        int m = (l + r) >>> 1;
        update(2 * v, l, m, ql, qr);
        update(2 * v + 1, m + 1, r, ql, qr);
        sum[v] = sum[2 * v] + sum[2 * v + 1];
    }

    static long query(int v, int l, int r, int ql, int qr) {
        if (qr < l || r < ql) return 0;
        if (ql <= l && r <= qr) return sum[v];
        push(v, l, r);
        int m = (l + r) >>> 1;
        return query(2 * v, l, m, ql, qr)
             + query(2 * v + 1, m + 1, r, ql, qr);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] a = new int[n + 1];
        for (int i = 1; i <= n; i++) a[i] = io.nextInt();

        sum = new long[4 * n];
        lzB = new long[4 * n];
        lzD = new long[4 * n];
        build(1, 1, n, a);

        for (int t = 0; t < q; t++) {
            int type = io.nextInt();
            int l = io.nextInt(), r = io.nextInt();
            if (type == 1) update(1, 1, n, l, r);
            else io.println(query(1, 1, n, l, r));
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rewrite the array | `O(q·n)` | `O(n)` | ~400 s → TLE |
| Difference array | `O(q·n)` | `O(n)` | ~400 s → TLE |
| Lazy AP segment tree | `O((n+q) log n)` | `O(n)` | ~0.4 s → AC |

`q log n ≈ 3.6·10⁶` node visits. Memory is `3 × 4n` longs ≈ **19 MB**,
and recursion depth is `⌈log₂ n⌉ = 18`, so no big-stack thread.

---

## 7. Gotchas

- **`long` everywhere.** One cell can receive `n = 2·10⁵` from each
  of `q = 2·10⁵` updates, so a cell reaches `4·10¹⁰` and the total
  reaches `8·10¹⁵`. Toolkit trap 3 — `int` silently wraps.
- **Cast before multiplying in the triangular term.** `len * (len-1)`
  with `len = 2·10⁵` is `4·10¹⁰`, which overflows `int` *before* the
  assignment widens it. Write `(long) len * (len - 1) / 2`.
- **The tag's first term is relative to the node, not the array.**
  Storing "the value cell `1` of the array would get" forces every
  push to know its absolute offset; storing it relative to `l` makes
  the right-child shift a clean `+ d·lenL`.
- **A one-number tag passes the sample and fails the tests.** The
  sample applies exactly one update, so a missing step field is
  invisible. Two overlapping ramps are what break it.
- **`put` must not be skipped when `b` is `0`.** A node whose left
  edge coincides with the range start gets first term `1`, but after
  a push a left child can legitimately carry `b = 0, d ≠ 0`. Guard
  on *both* fields being zero, as `push` does.
- **`4n` array size.** The implicit tree overshoots `2n` for any `n`
  that is not a power of two.

---

## 8. Interview angle

- **What is probed:** can you recognise that a lazy tag is an
  *element of a monoid*, not just a number? The follow-up question is
  always "what do two tags compose to", and if your tag type is not
  closed under composition your tree is wrong.
- **The follow-up:** "make the update a general polynomial of degree
  `k`." The tag becomes the `k+1` coefficients, composition is vector
  addition, and pushing to the right child is a Taylor shift. The
  cost becomes `O(k)` per node.
- **Second follow-up:** "do it with Fenwick trees instead." Possible:
  three BITs holding the coefficients of `i²`, `i`, and `1`, since a
  ramp's prefix sum is quadratic in `i`. Smaller constant, much
  harder to re-derive under pressure.
- **Transfers to:** LC 1109 (Corporate Flight Bookings), LC 370
  (Range Addition) and any "apply a shaped delta to a window"
  problem — offline they are difference arrays, online they are
  lazy trees.
