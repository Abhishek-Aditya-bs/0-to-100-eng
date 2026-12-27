# 11. Prefix Sum Queries

> **CSES 2166** · [Task page](https://cses.fi/problemset/task/2166)
> **Difficulty** ★★★★☆ · **Pattern** Segment tree with a custom monoid
> **LeetCode cousin** Maximum Subarray (LC 53) — the same "carry a
> second aggregate so the merge closes" idea, one dimension simpler
> **Harness** FastIO required

---

## 1. The problem

Given an array of `n` integers, process `q` operations: set position
`k` to `u`, or report the **maximum prefix sum** inside the subarray
`[a, b]`. The empty prefix counts, so the answer is never negative.

**Input.** Line 1: `n` and `q`. Line 2: `n` integers `x₁ … xₙ`. Then
`q` lines, each `1 k u` (update) or `2 a b` (query).

**Output.** One line per type-2 query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n, q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ`, `u` | `-10⁹ ≤ xᵢ, u ≤ 10⁹` |
| `k` | `1 ≤ k ≤ n` |
| `a, b` | `1 ≤ a ≤ b ≤ n` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
8 4
1 2 -1 3 1 -5 1 4
2 2 6
1 4 -2
2 2 6
2 3 4

Output
5
2
0
```

Query 1 looks at `[2,-1,3,1,-5]`; its prefix sums are `2,1,4,5,0` and
the best is `5`. After `x₄ := -2` the same window is `[2,-1,-2,1,-5]`
with prefix sums `2,1,-1,0,-5`, best `2`. The last query sees
`[-1,-2]`, whose prefixes are all negative, so the empty prefix wins
with `0`.

---

## 2. What is really being asked

**This is a range query whose answer is not a sum.** Sums, minima and
counts are easy because they compose trivially. "Best prefix sum of a
window" does not: you cannot recover it from the answers of two halves
alone. That gap is the whole problem.

**The fix is to enrich the node.** Store two numbers per segment: its
total `sum` and its best prefix `best`. Now two halves *do* compose,
because any prefix of the combined range is either a prefix of the left
half, or the entire left half followed by a prefix of the right half.

**Read it as:** carry exactly the extra aggregate that makes the merge
self-contained — the standard move whenever a range query is not
already associative on its own answer.

- `sum` — the plain total; needed only to feed the merge
- `best` — the answer for that segment, clamped at `0` by the empty
  prefix

**Why nothing cheaper works.** A prefix-sum array answers this in `O(1)`
if the array never changes — but `1 k u` changes it, and a single point
update rewrites `O(n)` prefix sums. A sparse table is immutable for the
same reason. A Fenwick tree stores an invertible group operation:
`pref(b) − pref(a−1)` only works when you can *subtract*, and
`max` cannot be undone. A segment tree is the cheapest structure that
supports a non-invertible, order-sensitive merge under point updates.

---

## 3. Brute force

**The honest first idea.** Walk the window, keep a running sum, track
the maximum seen, start from `0`.

```java
long run = 0, bst = 0;
for (int i = a; i <= b; i++) {
    run += x[i];
    bst = Math.max(bst, run);
}
```

**Cost.** Time `O(n·q)`, space `O(n)`.

```
n = q = 2·10⁵  ⇒  n·q = 4·10¹⁰ additions
Java ≈ 10⁸ simple ops/s  ⇒  ≈ 400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `q` full-width queries at `n` work each; updates are
free, so the queries alone blow the limit by ~400×.

- `run` is a `long` even in the brute force: `2·10⁵ × 10⁹ = 2·10¹⁴`
  overflows `int` by five orders of magnitude (Trap 3)

**The variant that looks smarter and is not.** Precompute prefix sums
`P[i]` and note `best(a,b) = max(P[a..b]) − P[a−1]`, then answer with a
sparse table over `P`. Correct, `O(1)` per query — and completely
destroyed by the first update, which shifts every `P[i]` for `i ≥ k`.
Worth saying out loud, because it is the right answer to the *static*
version of this problem.

---

## 4. Optimal approach

Build an **iterative segment tree** over `N`, the smallest power of two
`≥ n`. Each node `v` stores `sum[v]` and `best[v]`.

```
                  parent
             ┌──────┴──────┐
          LEFT           RIGHT
        sum = S1        sum = S2
        best = B1       best = B2

  a prefix of the parent range is one of:
    (a) a prefix of LEFT                  ──▶  value ≤ B1
    (b) all of LEFT + a prefix of RIGHT   ──▶  value ≤ S1 + B2

  sum[parent]  = S1 + S2
  best[parent] = max(B1, S1 + B2)
```

**Read it as:** every prefix of the merged range stops either inside
the left child or inside the right child, and those two cases are
exactly the two arguments of the `max`.

- `S1 + B2` — you must pay for the whole left half before any element
  of the right half can be reached
- the merge is **not commutative**: swapping the children gives a
  different, wrong answer

**Leaf and identity.** A leaf holding `v` is `sum = v`,
`best = max(0, v)`. The identity element is `(sum 0, best 0)`, which is
also what the padding leaves hold — so padding never disturbs a merge.

Trace the sample's first query, `[2, -1, 3, 1, -5]`:

```
[2]        sum  2  best 2
[-1]       sum -1  best 0
[2,-1]     sum  1  best max(2, 2+0)   = 2
[3,1]      sum  4  best max(3, 3+1)   = 4
[-5]       sum -5  best 0
[3,1,-5]   sum -1  best max(4, 4+0)   = 4
whole      sum  0  best max(2, 1+4)   = 5      ◀ answer
```

**Read it as:** the best prefix of the window is `2 + (-1) + 3 + 1 = 5`,
found by taking all of `[2,-1]` and then the best prefix of
`[3,1,-5]`.

**The steps.**

1. Pad to `N`; fill leaves with `(v, max(0,v))`; build parents with
   `pull(v)` bottom-up.
2. Update `1 k u`: overwrite leaf `N + k - 1`, then `pull` every
   ancestor up to the root — `log₂N` merges.
3. Query `2 a b`: walk the tree bottom-up, but keep **two**
   accumulators. Nodes met on the left edge merge onto the right of
   `accL`; nodes met on the right edge merge onto the left of `accR`.
   Combine `accL` with `accR` at the end.
4. Print `max(accL.best, accL.sum + accR.best)`.

**Invariant.** For every node `v`, `sum[v]` is the total and `best[v]`
is the maximum prefix sum (empty allowed) of the leaves below `v` — so
the root of any canonical decomposition answers its own range exactly.

---

## 5. Java solution

**Index convention.** Array positions `a`, `b`, `k` are **1-indexed**
from the statement. The tree is a **0-indexed** array with the root at
slot `1`; position `i` lives at leaf `N + i - 1`. The half-open query
window is therefore `[N + a - 1, N + b)` — note the `-1` on the left
and no `-1` on the right. Getting that pair wrong is the classic
off-by-one of the iterative segment tree.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int N;
    static long[] sum, best;

    static void pull(int v) {
        int a = 2 * v, b = a + 1;
        sum[v] = sum[a] + sum[b];
        best[v] = Math.max(best[a], sum[a] + best[b]);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        N = 1;
        while (N < n) N <<= 1;
        sum = new long[2 * N];
        best = new long[2 * N];          // padding leaves = identity
        for (int i = 0; i < n; i++) {
            long v = io.nextInt();
            sum[N + i] = v;
            best[N + i] = Math.max(0L, v);
        }
        for (int v = N - 1; v >= 1; v--) pull(v);

        for (int t = 0; t < q; t++) {
            int op = io.nextInt();
            if (op == 1) {
                int k = io.nextInt();
                long u = io.nextInt();
                int v = N + k - 1;       // 1-indexed k -> leaf slot
                sum[v] = u;
                best[v] = Math.max(0L, u);
                for (v >>= 1; v >= 1; v >>= 1) pull(v);
            } else {
                int a = io.nextInt(), b = io.nextInt();
                long sL = 0, bL = 0;     // identity, grows rightwards
                long sR = 0, bR = 0;     // identity, grows leftwards
                int l = N + a - 1, r = N + b;   // half-open [l, r)
                while (l < r) {
                    if ((l & 1) != 0) {  // l is a right child
                        bL = Math.max(bL, sL + best[l]);
                        sL += sum[l];
                        l++;
                    }
                    if ((r & 1) != 0) {  // r-1 is a right child
                        --r;
                        bR = Math.max(best[r], sum[r] + bR);
                        sR += sum[r];
                    }
                    l >>= 1;
                    r >>= 1;
                }
                io.println(Math.max(bL, sL + bR));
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
| Rescan the window | `O(n·q)` | `O(n)` | 400 s — TLE |
| Prefix sums + sparse table | `O(1)` query | `O(n log n)` | wrong: no updates |
| **Segment tree, 2-field node** | `O((n+q) log n)` | `O(n)` | ~0.15 s |

`(n + q) log n ≈ 4·10⁵ · 18 ≈ 7·10⁶` merges, each a compare and two
adds. Two `long[]` of size `2N ≤ 2²⁰` is 16 MB — comfortable inside
512 MB, but do not make it an array of objects.

---

## 7. Gotchas

- **`long` everywhere, not `int`.** `2·10⁵ × 10⁹ = 2·10¹⁴`. Both `sum`
  and `best` overflow `int` by five orders of magnitude (Trap 3), and
  the failure is silent.
- **The merge is order-sensitive.** `max(B1, S1 + B2)` is not
  `max(B2, S2 + B1)`. That is why the query keeps two accumulators
  instead of one — merging every canonical node into a single running
  value gives the wrong answer whenever the range straddles the middle.
- **The empty prefix is part of the definition.** Leaves are
  `max(0, v)` and the identity is `0`, which is what makes query
  `2 3 4` print `0` instead of `-1`. Drop the clamp and you fail only
  the all-negative tests.
- **Padding must be the identity.** `(0, 0)` is; `(0, Long.MIN_VALUE)`
  is not, and the latter overflows the moment `sum[a] + best[b]` runs.
- **Half-open indices:** `l = N + a - 1`, `r = N + b`. Writing
  `r = N + b - 1` silently drops the last element of every window.
- **Rebuild ancestors after an update**, not just the leaf. Forgetting
  the `pull` loop passes the sample and fails everything else.

---

## 8. Interview angle

- **The probe is "make the merge close".** The interviewer wants to
  hear: "the answer alone is not composable, so I store the minimal
  extra aggregate that makes it composable." That sentence generalises
  to every node-design problem there is.
- **Expect the follow-up "now maximum subarray sum in a range".** Same
  tree, four fields: `sum`, `bestPrefix`, `bestSuffix`, `bestAny`, with
  `bestAny = max(L.any, R.any, L.suffix + R.prefix)`. If you can derive
  that on the spot you have shown the pattern, not the memorisation.
- **Expect "and range assignment updates?"** That needs **lazy
  propagation**: a pending tag per node, pushed down before descending.
  Point updates never need lazy — knowing which side of that line you
  are on is the real question.
- **Transfers to LC 53 and LC 918 (Circular Subarray)**, both of which
  are this monoid with the query fixed to the whole array.
