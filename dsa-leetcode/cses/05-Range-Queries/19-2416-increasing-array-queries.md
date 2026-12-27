# 19. Increasing Array Queries

> **CSES 2416** · [Task page](https://cses.fi/problemset/task/2416)
> **Difficulty** ★★★★★ · **Pattern** Monotonic stack + range-assign BIT
> **LeetCode cousin** Sum of Subarray Minimums (LC 907) — same
> monotonic-stack "who dominates whom" accounting, offline
> **Harness** FastIO required

---

## 1. The problem

You have a fixed array of `n` integers. One operation increases a
single element by `1`. For each query `a b`, print the **minimum number
of operations** needed to make `x[a..b]` non-decreasing. Queries are
independent — the array is never actually modified.

**Input.** Line 1: `n` and `q`. Line 2: the `n` values. Then `q` lines
of `a b`.

**Output.** One line per query: the minimum operation count.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |

Time limit 1.00 s, memory limit 512 MB.

**Example.**

```
Input
5 3
2 10 4 2 5
3 5
2 2
1 4

Output
2
0
14
```

`[3,5]` is `4 2 5`: lift the `2` to `4`, cost `2`. `[2,2]` is a single
element, already sorted, cost `0`. `[1,4]` is `2 10 4 2`: the `10`
forces everything after it up to `10`, costing `6 + 8 = 14`.

---

## 2. What is really being asked

**Only increments are allowed, so the answer is forced — there is no
choice to optimise.** Walk the window left to right carrying the
running maximum. Element `i` must end up at least as large as
everything before it, and raising it higher than necessary only wastes
operations. So the final value of position `i` is exactly
`max(x[a..i])`, and:

```
cost(a, b) = Σ  max(x[a..i])   −   Σ  x[i]
            i=a..b               i=a..b
```

**Read it as:** the cost is the area between the running-maximum
staircase and the original array, over the window.

- `max(x[a..i])` — the prefix maximum measured *from `a`*, not from `1`
- the second sum is an ordinary prefix sum, computed once in `O(n)`
- greedy is optimal because lifting an element never helps a later one

**So the entire problem is the first sum.** Everything else is
bookkeeping. And that sum is nasty because the prefix maximum is
measured from `a`, which changes per query — a sparse table gives you
`max(x[a..i])` for one `i` in `O(1)`, but you need it for all
`b − a + 1` values of `i`, which is linear again.

**Structure verdict.** Prefix sums for the easy half. For the hard
half: an offline sweep of `a` from `n` down to `1`, a monotonic stack
holding the staircase as constant-valued segments, and a Fenwick tree
with **range update and range query** to keep the running total of the
staircase. Not a segment tree with lazy (a BIT is enough and faster),
not Mo's algorithm (the answer is not cheaply incremental).

---

## 3. Brute force

**The honest first answer.** Per query, walk `a..b` keeping a running
max and accumulating `runmax − x[i]`.

**Cost.** Time `O(q·n)`, space `O(n)`.

```
n = 2·10⁵ , q = 2·10⁵
q · n = 4·10¹⁰ additions
Java  ≈ 10⁸ simple ops/s  ⇒  ~400 s
```

**Read it as:** four hundred seconds against a one-second limit, and
the per-query work is already a single tight pass — the loop itself has
to go.

- `q · n` — one full window walk per query
- the running max is `O(1)` per step, so there is no constant to trim

**The half-fix that dies on the second sum.** Precompute
`P[i] = max(x[1..i])` and try `Σ P[i]` over the window. Wrong: for the
window `[3,5]` of the sample, `P = 2,10,10,10,10` gives a staircase
starting at `10`, but the true staircase starts at `x[3] = 4`. The
prefix max must be re-anchored at `a`, and anchoring is exactly what
cannot be precomputed for all `a` in less than `n²` space.

---

## 4. Optimal approach

### The staircase, drawn

```
 pos      1    2    3    4    5
 x        2   10    4    2    5

 window [3,5], staircase anchored at 3:
   g       4    4    5          g[i] = max(x[3..i])
   x       4    2    5
   lift    0    2    0          cost = 2      ✓

 window [1,4], staircase anchored at 1:
   g       2   10   10   10
   x       2   10    4    2
   lift    0    0    6    8     cost = 14     ✓
```

**Read it as:** each element is dragged up to the tallest thing to its
left inside the window, and the total drag is the answer.

### Sweeping the left endpoint

Let `g_a[i] = max(x[a..i])` for `i ≥ a`. Sweep `a` from `n` down to
`1`. Going from `a+1` to `a` changes `g` in a very restricted way:

```
 g_a[i] = max( x[a] , g_{a+1}[i] )
```

Because `g_{a+1}` is non-decreasing in `i`, the positions where it is
below `x[a]` form a **contiguous block starting at `a`**. So one step
of the sweep overwrites one prefix of the staircase with a flat run of
`x[a]`, and leaves everything beyond untouched.

### The monotonic stack of flat segments

Store the staircase as segments of equal value, leftmost on top of the
stack, values increasing left to right:

```
 a = 5 :  [5,5]=5
 a = 4 :  [4,4]=2   [5,5]=5
 a = 3 :  x[3] = 4 swallows every segment with value ≤ 4
          [4,4]=2 absorbed , [5,5]=5 survives
          ⇒  [3,4]=4   [5,5]=5
 a = 2 :  x[2] = 10 swallows both
          ⇒  [2,5]=10
 a = 1 :  x[1] = 2 swallows nothing
          ⇒  [1,1]=2   [2,5]=10
```

**Read it as:** the new left element dominates every stack segment it
is at least as large as, and those merge into one flat run ending where
the last swallowed segment ended.

- each segment is pushed once and popped once ⇒ `O(n)` stack work total
- the boundary where the sweep stops is the **next element ≥ `x[a]`**,
  so this stack is the ordinary "next greater or equal" stack

### Keeping the running sum

Every pop subtracts `value × length` from the staircase total and every
push adds it back. We need `Σ g_a[i]` over an arbitrary `[a,b]`, so a
single running scalar is not enough — we need a structure with **range
add** and **range sum**. That is the two-BIT Fenwick trick:

```
 addRange(l, r, v):
     upd(B1, l, v)          upd(B1, r+1, -v)
     upd(B2, l, v*(l-1))    upd(B2, r+1, -v*r)

 prefix(i) = qry(B1, i) * i  −  qry(B2, i)
```

**Read it as:** `B1` holds the difference array so `qry(B1,i)` is the
current value at `i`; `B2` carries the correction that turns "value at
`i`" into "sum up to `i`" when a range add covers only part of the
prefix.

- `upd` / `qry` are the plain Fenwick point-add and prefix-sum
- `r + 1` may be `n + 1`; the `i <= n` guard makes that a no-op
- everything is `long`: `2·10⁵ × 10⁹ = 2·10¹⁴`

**Invariant.** After the step for `a`, the BIT contains exactly
`g_a[i]` at every position `i ≥ a` and `0` elsewhere — so
`rangeSum(a, b)` is the staircase total for the query anchored at `a`.

### Steps

1. Prefix-sum the array into `px` (`long`).
2. Pack each query as `(a, index)` into a `long` and sort, so queries
   are grouped by left endpoint.
3. Sweep `a = n … 1`: pop the stack while its top value is `≤ x[a]`,
   subtracting each popped segment; push the merged segment `[a, R]`
   with value `x[a]`, adding it.
4. Answer every query with this `a`:
   `rangeSum(a, b) − (px[b] − px[a−1])`.

**Indexing convention.** The array, the prefix sums, the BIT and the
stack segments are all **1-indexed**; `px[0] = 0` is the empty prefix.
The query arrays and the stack itself are **0-indexed** Java arrays
(`top` is the count, so `top − 1` is the live entry). Never call
`upd(·, 0, ·)` — a Fenwick point-add at `0` never terminates.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int n;
    static long[] b1, b2;             // 1-indexed, cell 0 unused

    static void upd(long[] b, int i, long v) {
        for (; i <= n; i += i & -i) b[i] += v;
    }

    static long qry(long[] b, int i) {
        long s = 0;
        for (; i > 0; i -= i & -i) s += b[i];
        return s;
    }

    static void addRange(int l, int r, long v) {
        upd(b1, l, v);
        upd(b1, r + 1, -v);
        upd(b2, l, v * (l - 1));
        upd(b2, r + 1, -v * r);
    }

    static long pre(int i) {
        return qry(b1, i) * i - qry(b2, i);
    }

    static long rangeSum(int l, int r) {
        return pre(r) - pre(l - 1);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();

        int[] x = new int[n + 2];
        long[] px = new long[n + 1];
        for (int i = 1; i <= n; i++) {
            x[i] = io.nextInt();
            px[i] = px[i - 1] + x[i];
        }

        long[] qk = new long[q];      // a<<32 | query index
        int[] qb = new int[q];
        for (int t = 0; t < q; t++) {
            long a = io.nextInt();
            qb[t] = io.nextInt();
            qk[t] = (a << 32) | t;
        }
        Arrays.sort(qk);              // groups queries by left end

        b1 = new long[n + 2];
        b2 = new long[n + 2];
        int[] sv = new int[n + 1];    // stack: segment value
        int[] sl = new int[n + 1];    // segment left end
        int[] sr = new int[n + 1];    // segment right end
        int top = 0, p = q - 1;
        long[] ans = new long[q];

        for (int a = n; a >= 1; a--) {
            int v = x[a], R = a;
            while (top > 0 && sv[top - 1] <= v) {
                top--;                // this segment is swallowed
                addRange(sl[top], sr[top], -(long) sv[top]);
                R = sr[top];
            }
            addRange(a, R, v);        // one flat run of height x[a]
            sl[top] = a; sr[top] = R; sv[top] = v; top++;

            while (p >= 0 && (qk[p] >>> 32) == a) {
                int t = (int) qk[p];
                int b = qb[t];
                ans[t] = rangeSum(a, b) - (px[b] - px[a - 1]);
                p--;
            }
        }
        for (int t = 0; t < q; t++) io.println(ans[t]);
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
| Walk each window | `O(q·n)` | `O(n)` | ~400 s — TLE |
| Global prefix max | `O(1)` query | `O(n)` | wrong: bad anchor |
| Sparse table per index | `O(q·n)` | `O(n log n)` | no better, more memory |
| Stack + range BIT | `O((n+q) log n)` | `O(n+q)` | ~7·10⁶ — comfortable |

The stack contributes `O(n)` amortised segment operations; each costs
two `addRange` calls, i.e. eight Fenwick point-adds of `log n` steps.

---

## 7. Gotchas

- **`long` for every sum.** `2·10⁵ × 10⁹ = 2·10¹⁴`, a hundred thousand
  times past `int`. The answers, `px`, both BIT arrays, and the
  `v * (l - 1)` term are all `long`. Cast `sv[top]` to `long` *before*
  negating it inside `addRange`.
- **Sweep `a` downwards, not upwards.** The staircase is anchored at
  the left endpoint, so only a decreasing `a` lets the new element
  swallow a *prefix* of the existing segments. Sweeping upwards gives
  no such structure and the stack argument collapses.
- **Pop on `≤`, never on `≥`.** `sv[top-1] <= v` swallows segments the
  new element dominates. Flipping it to `>=` swallows segments that are
  *taller*, which flattens the staircase downwards and undercounts.
  Using `<` instead of `≤` is merely wasteful — equal runs stay split.
- **`R` is the right end of the *last* segment popped.** Segments are
  popped left to right, so the last one reaches furthest. Taking the
  first popped segment's end truncates the flat run and silently
  undercounts.
- **`upd(b, r + 1, …)` with `r = n` is intentional.** The loop
  condition `i <= n` makes it a no-op. Sizing the arrays at `n + 2`
  documents that; sizing them at `n + 1` also works but reads like a
  bug.
- **Never `upd(·, 0, ·)`.** `0 + (0 & -0) = 0` is an infinite loop.
  Every index handed to the Fenwick tree here is `≥ 1` because `l ≥ 1`
  and `pre(l − 1)` goes through `qry`, which is guarded by `i > 0`.
- **The array is never actually modified.** Queries are independent;
  a solution that mutates `x` as it "fixes" a window answers the second
  query against a corrupted array.

---

## 8. Interview angle

- **The probe is "prove the greedy, then make it offline."** Say two
  things early: the final value at `i` is forced to be `max(x[a..i])`,
  and therefore the query is a sum of prefix maxima. Most of the
  difficulty evaporates once the cost formula is on the board.
- **The expected follow-up is "why a monotonic stack?"** Because the
  prefix-maximum staircase is piecewise constant with `O(n)` pieces,
  and moving the anchor one step left merges a prefix of those pieces.
  That is the same amortised argument as LC 84 and LC 907.
- **They may ask for an online version.** Then it is a persistent
  segment tree over the "next greater element" tree, or a merge-sort
  tree with binary search, both at `O(log² n)`. Knowing that offline
  plus a stack is the cheap route, and naming the expensive online
  route, is the full answer.
- **Transfers to LC 907, LC 84, LC 2104.** Sum of Subarray Minimums,
  Largest Rectangle in Histogram, Sum of Subarray Ranges — all are
  "each element dominates a contiguous stretch, account for it once".
