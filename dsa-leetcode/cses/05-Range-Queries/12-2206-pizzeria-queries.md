# 12. Pizzeria Queries

> **CSES 2206** · [Task page](https://cses.fi/problemset/task/2206)
> **Difficulty** ★★★★☆ · **Pattern** Split `|a−b|` into two min-trees
> **LeetCode cousin** Max Value of Equation (LC 1499) — same trick of
> removing an absolute value by fixing the sign of `a − b`
> **Harness** FastIO required

---

## 1. The problem

`n` buildings stand in a row; building `a` has a pizzeria with price
`pₐ`. Ordering from building `a` while you are in building `b` costs
`pₐ + |a − b|`. Handle `q` operations: change one price, or report the
cheapest pizza available to someone standing in a given building.

**Input.** Line 1: `n` and `q`. Line 2: `n` integers `p₁ … pₙ`. Then
`q` lines, each `1 k x` (price in building `k` becomes `x`) or `2 k`
(cheapest pizza for someone in building `k`).

**Output.** One line per type-2 query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n, q` | `1 ≤ n, q ≤ 2·10⁵` |
| `pᵢ`, `x` | `1 ≤ pᵢ, x ≤ 10⁹` |
| `k` | `1 ≤ k ≤ n` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
6 3
8 6 4 5 7 5
2 2
1 5 1
2 2

Output
5
4
```

From building 2 the costs are `9, 6, 5, 7, 10, 9`, so `5` (building 3,
price 4 plus one step). After building 5's price drops to `1`, ordering
from there costs `1 + 3 = 4`, which beats everything.

---

## 2. What is really being asked

**The absolute value is the only hard part.** `min over a of
pₐ + |a − k|` mixes two different linear functions of `a`, so no single
aggregate over `p` answers it. Remove the absolute value and the
problem collapses.

**Fix the sign by splitting the range at `k`.**

```
a ≤ k :  pₐ + (k − a)  =  (pₐ − a) + k
a ≥ k :  pₐ + (a − k)  =  (pₐ + a) − k
```

**Read it as:** on the left of you, the quantity worth minimising is
`pₐ − a`; on the right it is `pₐ + a`. In both cases `k` is a constant
you add afterwards, so it does not participate in the minimum at all.

- `pₐ − a` — price discounted by how far right the pizzeria sits
- `pₐ + a` — price inflated by the same distance
- `a = k` appears in both halves and yields `p_k` either way, so
  double-counting is harmless

**So build two arrays and two min-trees.** `L[a] = pₐ − a` and
`R[a] = pₐ + a`. The query becomes two range minima:

```
answer(k) = min( minL(1, k) + k ,  minR(k, n) − k )
```

**Read it as:** the best deal is either behind you or ahead of you, and
each side is a plain range-minimum lookup.

**Why nothing cheaper works.** A sparse table answers range minima in
`O(1)` — and is immutable, which the `1 k x` updates forbid. A Fenwick
tree can hold prefix minima under *decreasing* updates only, and `x`
may be larger than the old price. Prefix sums are the wrong operation
entirely. Two iterative min segment trees is the honest answer.

---

## 3. Brute force

**The honest first idea.** For each type-2 query, scan all buildings.

```java
long bst = Long.MAX_VALUE;
for (int a = 1; a <= n; a++)
    bst = Math.min(bst, p[a] + Math.abs(a - k));
```

**Cost.** Time `O(n·q)`, space `O(n)`.

```
n = q = 2·10⁵  ⇒  n·q = 4·10¹⁰ evaluations
Java ≈ 10⁸ simple ops/s  ⇒  ≈ 400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** each query touches every building and there is nothing
to prune, because a far-away pizzeria can still be the cheapest.

- `Math.abs` is branch-free but still one pass of `2·10⁵` per query

**The variant that fails subtly.** Keep a single min-heap of prices and
pop the cheapest. That ignores distance entirely — the global cheapest
pizzeria is often not the best deal, as the sample's building 3
(price 4) beating building 5 (price 1, before the update) shows in
reverse. Distance is part of the objective, not a tie-break.

---

## 4. Optimal approach

Precompute the two derived arrays, then keep each in its own
**iterative min segment tree**. Here is the sample, `k = 2`:

```
a         1    2    3    4    5    6
p[a]      8    6    4    5    7    5
|a-2|     1    0    1    2    3    4
cost      9    6    5    7   10    9     ◀ true answer 5

L[a] = p[a] - a    7    4    1    1    2   -1
R[a] = p[a] + a    9    8    7    9   12   11

left  side:  min L[1..2] = 4   ->  4 + 2 = 6
right side:  min R[2..6] = 7   ->  7 - 2 = 5
answer     =  min(6, 5)        =  5
```

**Read it as:** the two trees each answer half the row, and the `± k`
correction is applied after the minimum, never inside it.

- `L` shrinks as you move right, `R` grows — that is the whole reason
  the two halves need different arrays
- the right-side minimum `7` is `L`-invisible: `L[3] = 1` is the
  smallest overall but belongs to the *left* query only

Each tree is the standard power-of-two layout: node `1` is the root,
children `2v` and `2v+1`, building `i` at leaf `N + i − 1`, padding
leaves set to `+∞` so they lose every `min`.

```
              [1] min of all
       ┌───────────┴───────────┐
    [2] min L[1..N/2]      [3] min L[N/2+1..N]
       ⋮                       ⋮
 leaves:  N+0   N+1   N+2   …   N+n-1   ∞  ∞  ∞
          L[1]  L[2]  L[3]      L[n]    padding
```

**Read it as:** one flat `long[]` of length `2N` *is* the tree; there
are no node objects, no pointers and no recursion.

**The steps.**

1. Pad to `N`, a power of two. Fill both arrays with `+∞`, then write
   `L[i] = p[i] − i` and `R[i] = p[i] + i` into leaf `N + i − 1`.
2. Build parents bottom-up: `t[v] = min(t[2v], t[2v+1])`.
3. Update `1 k x`: write `x − k` into tree `L` and `x + k` into tree
   `R` at leaf `N + k − 1`, then re-`min` the ancestor chain in both.
4. Query `2 k`: print `min(minL(1,k) + k, minR(k,n) − k)`.

**Invariant.** Tree `L` always holds the current `pᵢ − i` and tree `R`
the current `pᵢ + i`, so every query is answered from two range minima
and one addition — no rebuild, ever.

---

## 5. Java solution

**Index convention.** Buildings are **1-indexed** and the `± i` terms
use that same 1-indexed `i`. You may use 0-indexed positions instead,
but then *both* trees must use it: the offset cancels in
`(pₐ − a) + k` and `(pₐ + a) − k` only when `a` and `k` share a
convention. Mixing them shifts every answer by one and passes the
sample. Leaves live at `N + i − 1`; ranges are half-open inside the
query loop, which is why it reads `l += N - 1, r += N`.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;
    static int N;
    static long[] ta, tb;   // ta over p-i, tb over p+i

    static void set(long[] t, int i, long v) {
        int p = N + i - 1;               // 1-indexed i -> leaf
        t[p] = v;
        for (p >>= 1; p >= 1; p >>= 1)
            t[p] = Math.min(t[2 * p], t[2 * p + 1]);
    }

    // min over the inclusive 1-indexed range [l, r]
    static long query(long[] t, int l, int r) {
        long res = INF;
        for (l += N - 1, r += N; l < r; l >>= 1, r >>= 1) {
            if ((l & 1) != 0) res = Math.min(res, t[l++]);
            if ((r & 1) != 0) res = Math.min(res, t[--r]);
        }
        return res;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        N = 1;
        while (N < n) N <<= 1;
        ta = new long[2 * N];
        tb = new long[2 * N];
        Arrays.fill(ta, INF);            // padding loses every min
        Arrays.fill(tb, INF);
        for (int i = 1; i <= n; i++) {
            long p = io.nextInt();
            ta[N + i - 1] = p - i;
            tb[N + i - 1] = p + i;
        }
        for (int v = N - 1; v >= 1; v--) {
            ta[v] = Math.min(ta[2 * v], ta[2 * v + 1]);
            tb[v] = Math.min(tb[2 * v], tb[2 * v + 1]);
        }

        for (int t = 0; t < q; t++) {
            int op = io.nextInt();
            if (op == 1) {
                int k = io.nextInt();
                long x = io.nextInt();
                set(ta, k, x - k);
                set(tb, k, x + k);
            } else {
                int k = io.nextInt();
                long left = query(ta, 1, k) + k;
                long right = query(tb, k, n) - k;
                io.println(Math.min(left, right));
            }
        }
        io.flush();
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
| Scan all buildings | `O(n·q)` | `O(n)` | 400 s — TLE |
| Sparse table on `L`, `R` | `O(1)` query | `O(n log n)` | wrong: no updates |
| **Two min segment trees** | `O((n+q) log n)` | `O(n)` | ~0.2 s |

Every operation costs two tree walks of `log₂N ≈ 18` steps, so about
`1.4·10⁷` `min` operations in total. Two `long[2N]` with
`N = 2¹⁸` is 8 MB.

---

## 7. Gotchas

- **Update both trees, always.** A `1 k x` that touches only `ta`
  leaves `tb` holding the stale `p + k` and the bug surfaces only when
  the best deal happens to be to the right. Write the pair together.
- **The `± i` convention must match the `± k` convention.** Build the
  trees 1-indexed and query with the 1-indexed `k`, or do both
  0-indexed — never one of each. This is the single biggest source of
  wrong answers in this problem.
- **`a = k` belongs to both ranges and that is fine.** `L[k] + k` and
  `R[k] − k` both equal `p_k`, so the overlap cannot produce a value
  that is too small.
- **Use `Long.MAX_VALUE / 4` as `+∞`, not `Long.MAX_VALUE`.** The
  divided sentinel survives the `+ k` and `− k` corrections without
  wrapping, even though in this problem the minimum is never `∞`
  (the range always contains `k` itself).
- **`int` would actually fit** — `10⁹ + 2·10⁵` is under `2.1·10⁹` —
  but `long` costs nothing here and removes the need to prove it.
- **One `StringBuilder`, one flush** for up to `2·10⁵` answers.

---

## 8. Interview angle

- **The probe is "kill the absolute value".** Saying "`|a − k|` is two
  linear pieces, so I split on the sign and precompute `p − i` and
  `p + i`" is the entire interview. The data structure afterwards is
  routine.
- **Expect "what if the buildings were points in 2D with Manhattan
  distance?"** The same idea scales: `|x₁−x₂| + |y₁−y₂|` splits into
  four sign combinations, so you keep four structures over `±x ± y`.
  That is the standard Chebyshev-rotation answer.
- **Expect "now the price changes for a whole range of buildings".**
  Point updates are no longer enough — you need **lazy propagation**,
  because a range add shifts every `L[a]` and `R[a]` in the range by
  the same constant, which a min-tree can carry as a pending tag.
- **Transfers to LC 1499 (Max Value of Equation)**, where `|xᵢ − xⱼ|`
  is removed by fixing `i < j` and maximising `yᵢ − xᵢ` in a window.
