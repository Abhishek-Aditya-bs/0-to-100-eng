# 09. Reversals and Sums

> **CSES 2074** · [Task page](https://cses.fi/problemset/task/2074)
> **Difficulty** ★★★★★ · **Pattern** Implicit treap with a subtree aggregate
> **LeetCode cousin** none — pure CP (LC 307 Range Sum Mutable, upgraded)
> **Harness** FastIO required — 3·10⁵ integers in, 10⁵ answers out

## 1. The problem

An array of `n` integers, positions `1 … n`. Process `m` operations,
each a triple `t a b`. If `t = 1`, reverse the subarray from `a` to `b`.
If `t = 2`, print the sum of the values from `a` to `b`. Answer the
type-2 queries in order.

**Input.** Line 1: `n`, `m`. Line 2: `x₁ … x_n`. Then `m` lines
`t a b`.

**Output.** One line per `t = 2` query.

| Quantity | Range |
|---|---|
| `n` (array size) | `1 ≤ n ≤ 2·10⁵` |
| `m` (operations) | `1 ≤ m ≤ 10⁵` |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
8 3
2 1 3 4 5 3 4 4
2 2 4
1 3 6
2 2 4

Output:
8
9
```

`1 + 3 + 4 = 8`. Reversing positions 3–6 turns `3 4 5 3` into `3 5 4 3`,
so the array is `2 1 3 5 4 3 4 4` and positions 2–4 now sum to
`1 + 3 + 5 = 9`.

## 2. What is really being asked

**This is problem 2073 with a payload.** Same container: an implicit
treap, a balanced BST keyed by *position*, with reversal as a lazy
child-swap flag. Read that file first if the rope is new — the
`split` / `merge` / `push` machinery below is identical.

**The new question is which aggregates survive a reversal.** A treap
node caches a summary of its subtree in `pull`. That cache is only
usable if the summary is a function of the subtree's **multiset** of
values, not of their order — because a pending `rev` flag means the
stored order is a lie.

```
sum, min, max, count, xor   →  order-blind, safe to cache
"is this range sorted"      →  order-dependent, breaks
longest increasing run      →  order-dependent, needs a mirror copy
```

**Read it as:** a reversal permutes a subtree without changing which
values are in it, so any order-blind aggregate is already correct at the
instant you flip the flag. Sum is order-blind, so this problem needs no
extra bookkeeping at all.

**The budget.** `m = 10⁵` operations, each 2 splits and 2 merges over a
tree of expected depth `≈ 3 log₂ n ≈ 52`, is well under `10⁷` node
steps. An `O(n)` per-operation array solution is `2·10¹⁰`.

## 3. Brute force

**The honest first idea.** Keep an `int[]`, two-pointer-reverse on
`t = 1`, and a plain loop for the sum on `t = 2`.

**Cost.** Time `O(n·m)`, space `O(n)`.

```
worst case per op = n = 2·10⁵ touches
total             = 10⁵ × 2·10⁵ = 2 × 10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `m` operations of the form `1 1 n` alternating with
`2 1 n` and the array solution is quadratic.

**And a Fenwick tree does not help.** It makes type-2 `O(log n)`, but a
reversal rewrites `b − a + 1` cells, so type-1 becomes `O(n log n)`
point updates — worse than the plain array. The query was never the
bottleneck.

## 4. Optimal approach

**Step 1 — the treap, with sums attached.** Each node caches
`sz[t]` (subtree node count) and `sum[t]` (subtree value total).
In-order spells the array.

```
                (4 | sz 8, sum 26)
               /                  \
      (1 | sz 3, sum 6)     (3 | sz 4, sum 16)
       /        \             /          \
   (2|sum 2)  (3|sum 3)   (5|sum 5)  (4 | sz 2, sum 8)
                                      /        \
                                     ·       (4|sum 4)

  in-order → 2 1 3 4 5 3 4 4      positions are IMPLICIT
  pull(t):  sz[t]  = 1 + sz[lc] + sz[rc]
            sum[t] = val[t] + sum[lc] + sum[rc]
```

**Step 2 — every operation is the same three-way split.**

```
split(root, b)   →  L = [1..b]      R = [b+1..n]
split(L,  a-1)   →  A = [1..a-1]    M = [a..b]   ← the piece
                                    ▲
  t = 1 :  rev[M] ^= true
  t = 2 :  print sum[M]          ← one array read, O(1)

merge(merge(A, M), R)  →  [1..n] again
```

**Read it as:** isolating `[a, b]` as its own subtree turns a range
query into reading one field of one node. The `O(log n)` is entirely in
getting the range isolated, not in answering.

**Step 3 — why `sum[M]` is correct even when `rev[M]` is set.** `push`
has not run on `M`, so its children may still be swapped. That is fine:
`sum[M]` was computed as `val + sum[lc] + sum[rc]`, and addition is
commutative, so swapping the two terms changes nothing. The flag is a
statement about *order*, and `sum` never asked about order.

**Step 4 — the lazy flag, unchanged from 2073.**

```
push(t):  if rev[t] —
            swap lc[t] and rc[t]
            flip rev[lc[t]], rev[rc[t]]
            clear rev[t]
```

Every descent — inside `split`, inside `merge` — opens with `push`,
because both steer by `sz[lc[t]]` and a pending flip parks the real
left subtree on the right.

- `lc[t]`, `rc[t]` — child slots; node `0` is the null sentinel with
  `sz[0] = 0` and `sum[0] = 0`, so `pull` needs no null checks
- `pr[t]` — a random priority kept as a min-heap upward; that is what
  makes the treap a random BST

**Step 5 — cost.** Build is `n` merges ≈ `3.6·10⁶` steps; each
operation is 2 splits + 2 merges ≈ 72 steps, so `m` operations ≈
`7·10⁶`. Measured on a random `n = 2·10⁵`, `m = 10⁵` test: **~0.46 s**
including JVM start.

**Invariant.** With all pending `rev` flags pushed, in-order is the
current array; and for every node, `sz[t]` and `sum[t]` are correct
*regardless* of pending flags, because a flip changes neither the size
nor the multiset of a subtree.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Random;

public class Main {

    static int[] lc, rc, sz, pr, val;
    static long[] sum;
    static boolean[] rev;
    static int cnt = 0;

    static int node(int v, int p) {
        int t = ++cnt;
        val[t] = v; sum[t] = v; pr[t] = p; sz[t] = 1;
        return t;
    }

    static void push(int t) {
        if (!rev[t]) return;
        rev[t] = false;
        int x = lc[t]; lc[t] = rc[t]; rc[t] = x;
        if (lc[t] != 0) rev[lc[t]] ^= true;
        if (rc[t] != 0) rev[rc[t]] ^= true;
    }

    // sum survives a reversal, so pull needs no flag awareness
    static void pull(int t) {
        sz[t] = 1 + sz[lc[t]] + sz[rc[t]];
        sum[t] = val[t] + sum[lc[t]] + sum[rc[t]];
    }

    // first k nodes go left; packed as (L << 32) | R
    static long split(int t, int k) {
        if (t == 0) return 0L;
        push(t);
        if (sz[lc[t]] >= k) {
            long s = split(lc[t], k);
            lc[t] = (int) s;
            pull(t);
            return (s >>> 32) << 32 | t;
        }
        long s = split(rc[t], k - sz[lc[t]] - 1);
        rc[t] = (int) (s >>> 32);
        pull(t);
        return (long) t << 32 | (s & 0xFFFFFFFFL);
    }

    static int merge(int a, int b) {
        if (a == 0) return b;
        if (b == 0) return a;
        if (pr[a] < pr[b]) {
            push(a);
            rc[a] = merge(rc[a], b);
            pull(a);
            return a;
        }
        push(b);
        lc[b] = merge(a, lc[b]);
        pull(b);
        return b;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        lc = new int[n + 1]; rc = new int[n + 1];
        sz = new int[n + 1]; pr = new int[n + 1];
        val = new int[n + 1]; sum = new long[n + 1];
        rev = new boolean[n + 1];

        Random rnd = new Random(987654321L);
        int root = 0;
        for (int i = 0; i < n; i++)
            root = merge(root, node(io.nextInt(), rnd.nextInt()));

        for (int q = 0; q < m; q++) {
            int t = io.nextInt(), a = io.nextInt(), b = io.nextInt();
            long s1 = split(root, b);          // [1..b] | [b+1..n]
            int r = (int) s1;
            long s2 = split((int) (s1 >>> 32), a - 1);
            int mid = (int) s2;                // [a..b]
            if (t == 1) rev[mid] ^= true;
            else io.println(sum[mid]);      // order-blind read
            root = merge(merge((int) (s2 >>> 32), mid), r);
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Array + loop | `O(n·m)` | `O(n)` | `2·10¹⁰` — TLE |
| Fenwick + array reverse | `O(n·m log n)` | `O(n)` | worse — TLE |
| Treap with subtree sums | `O((n+m) log n)` | `O(n)` | `7·10⁶`, 0.46 s |

## 7. Gotchas

- **`sum` must be `long`.** `2·10⁵ × 10⁹ = 2·10¹⁴`, about `10⁵` times
  past `int`. Keep `val` as `int[]` to halve memory traffic but
  accumulate in `long[]` — trap 3 of 00-Java-Toolkit.md §4.
- **`pull` after *both* recursive branches of `split`.** Forgetting it
  on the path you did not descend leaves a stale `sum` in an ancestor,
  and the wrong answer appears only after an unrelated later query.
- **Answer the query before merging back.** Once `M` is merged into its
  neighbours, `sum[M]` covers a different set of nodes.
- **`xᵢ` can be `0`**, and a zero sum is a legitimate answer. Never use
  `0` as a "no result" sentinel here.
- **Size every array by `n + 1`, not `m`.** `m ≤ 10⁵` while
  `n ≤ 2·10⁵`; mixing them up is a silent out-of-bounds on the build.

## 8. Interview angle

- The probe is **"what property must a cached aggregate have for lazy
  reversal to be sound?"** The answer is order-invariance: the summary
  must depend only on the multiset. Naming that once tells the
  interviewer you understand lazy propagation rather than memorised it.
- The follow-up is **"now support range assign, or range add, as
  well"** — a second lazy field, applied in `push` in a fixed
  precedence order. The classic trap is composing two lazy tags in the
  wrong order.
- The harder follow-up, **"longest increasing run under reversal"**,
  needs prefix/suffix run lengths for the subtree *and* its mirror,
  with `push` swapping the pair — the general recipe for an aggregate
  that is not order-blind.
- **Transfers to** LC 307 / LC 315 (BIT and order-statistics trees) and,
  in production, to CRDT and operational-transform text buffers where
  the document is a rope and every edit is a range splice.
