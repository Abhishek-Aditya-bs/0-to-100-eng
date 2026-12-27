# 14. Range Interval Queries

> **CSES 3163** · [Task page](https://cses.fi/problemset/task/3163)
> **Difficulty** ★★★★☆ · **Pattern** Offline 2D dominance counting
> **LeetCode cousin** Count of Smaller Numbers After Self (LC 315) —
> same "BIT over one axis, sweep the other" trick
> **Harness** FastIO required

---

## 1. The problem

Given an array of `n` integers, answer `q` queries. Each query gives
`a b c d` and asks: **how many indices `i` satisfy both `a ≤ i ≤ b`
and `c ≤ x[i] ≤ d`?** A window on positions and a window on values, at
the same time.

**Input.** Line 1: `n` and `q`. Line 2: `x₁ … xₙ`. Then `q` lines of
`a b c d`.

**Output.** One line per query: the count.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |
| `c`, `d` | `1 ≤ c ≤ d ≤ 10⁹` |

Time limit 1.00 s, memory limit 512 MB.

**Example.**

```
Input
8 4
3 2 4 5 1 1 5 3
2 4 2 4
5 6 2 9
1 8 1 5
3 3 4 4

Output
2
0
8
1
```

Query 1 reads positions `2,3,4`, holding `2,4,5`; only `2` and `4` fall
inside the value window `[2,4]`. Query 2 reads `1,1`, neither reaching
`2`. Query 3 covers everything. Query 4 is the single cell `x₃ = 4`.

---

## 2. What is really being asked

**Every element is a point.** Turn `x[i]` into the point `(i, x[i])`:
horizontal axis = position, vertical axis = value. A query is literally
"how many of my `n` points lie inside the rectangle `[a,b] × [c,d]`?"
This is **orthogonal range counting** in an array costume.

```
        value
          ↑
        d ┤ ┌──────────────────┐
          │ │  ·         ·     │  ← count the points in the box
          │ │        ·         │
        c ┤ └──────────────────┘
          │   ·            ·
          └───┬──────────────┬─────→ position
              a              b
```

**Positions are already sorted, values are not.** The position axis is
`1..n` and never moves. So sweep over *values* and keep the position
axis inside a Fenwick tree: one dimension in the sweep, one in the
structure. That is how you knock a dimension off, and it is the whole
solution.

**Offline is allowed.** Nothing forces query `k` to be answered before
query `k+1` is read. Read everything, reorder the work, print in the
original order — offline is what buys the cheaper structure here.

---

## 3. Brute force

**Say this first.** For each query walk `i` from `a` to `b` and test
`c ≤ x[i] ≤ d`. Obviously correct, and it is the thing you improve
from. Time `O(q·n)`, space `O(n)`.

```
n = 2·10⁵ , q = 2·10⁵
q · n = 2·10⁵ × 2·10⁵ = 4·10¹⁰ element tests
Java  ≈ 10⁸ simple ops/s  ⇒  ~400 s
```

**Read it as:** four hundred seconds against a one-second limit, so no
constant-factor tuning rescues it.

- `q · n` — one pass over the position window per query
- the value test is `O(1)`, so the scan length *is* the cost

**The tempting half-fixes also die.** Sorting values once and binary
searching counts over the *whole* array, discarding the position
window; a prefix table `cnt[i][v]` restores it and needs `n × 10⁹`
cells. Both fail because the two constraints are **coupled**.

---

## 4. Optimal approach

### The Fenwick tree, drawn

A BIT over positions `1..n` stores partial counts. Cell `i` covers
exactly `i & -i` slots ending at `i`:

```
 i   i&-i  covers    1 2 3 4 5 6 7 8
 1     1   [1,1]     █
 2     2   [1,2]     █ █
 3     1   [3,3]         █
 4     4   [1,4]     █ █ █ █
 5     1   [5,5]             █
 6     2   [5,6]             █ █
 7     1   [7,7]                 █
 8     8   [1,8]     █ █ █ █ █ █ █ █
```

**Read it as:** `bit[i]` summarises the block of length `i & -i` ending
at `i`, so a prefix `[1,i]` is the disjoint union of at most `log₂ n`
such blocks — strip off the lowest set bit each step.

- `i & -i` — the lowest set bit of `i`, e.g. `6 & -6 = 2`
- `sum`: `i -= i & -i` walks `6 → 4 → 0`, adding `bit[6] + bit[4]`
- `add`: `i += i & -i` walks `6 → 8 → …`, hitting every covering block

### Four corners per rectangle

Let `F(i, v)` = how many indices `j ≤ i` have `x[j] ≤ v`.

```
answer(a, b, c, d)
  =  F(b,   d  )      everything up to the top-right corner
   − F(a−1, d  )      minus the strip left of a
   − F(b,   c−1)      minus the strip below c
   + F(a−1, c−1)      add back the corner removed twice
```

**Read it as:** inclusion–exclusion on a staircase — one box becomes
four prefix-prefix queries.

- `a−1` or `c−1` may be `0`, which means "empty" and returns `0`

### The sweep

1. Build `n` pairs `(x[i], i)` and sort by value.
2. Split each query into its four corners: `(threshold v, prefix limit
   i, sign ±1)` tagged with the query id.
3. Sort all `4q` corners by `v`.
4. Walk the corners in that order. Before answering one with threshold
   `v`, push into the BIT every pair whose value is `≤ v` — sorted
   order means each pair is pushed exactly once, total `O(n log n)`.
5. Add `sign × bit.sum(i)` into that corner's query total.

**Invariant.** When a corner with threshold `v` is answered, the BIT
holds the position of every element with value `≤ v` and nothing else,
so `bit.sum(i)` *is* `F(i, v)`.

**Indexing convention.** The array and the BIT are **1-indexed**;
`bit[0]` is unused and must stay unused. The sorted pair array and the
corner arrays are **0-indexed** Java arrays. Keep those two worlds
separate — mixing them is the bug that costs an hour here.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int n;
    static int[] bit;                // 1-indexed, bit[0] unused

    static void add(int i) {
        for (; i <= n; i += i & -i) bit[i]++;
    }

    static int sum(int i) {          // added positions in [1, i]
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();

        // pack (value, position): a plain sort orders by value
        long[] item = new long[n];
        for (int i = 1; i <= n; i++) {
            long v = io.nextInt();
            item[i - 1] = (v << 20) | i;
        }
        Arrays.sort(item);

        int m = 4 * q;               // four corners per query
        int[] pos = new int[m];      // prefix limit of this corner
        int[] qid = new int[m];
        int[] sgn = new int[m];
        long[] key = new long[m];    // threshold<<32 | corner id
        int e = 0;
        for (int t = 0; t < q; t++) {
            int a = io.nextInt(), b = io.nextInt();
            int c = io.nextInt(), d = io.nextInt();
            key[e] = ((long) d << 32) | e;
            pos[e] = b;     qid[e] = t; sgn[e] =  1; e++;
            key[e] = ((long) d << 32) | e;
            pos[e] = a - 1; qid[e] = t; sgn[e] = -1; e++;
            key[e] = ((long) (c - 1) << 32) | e;
            pos[e] = b;     qid[e] = t; sgn[e] = -1; e++;
            key[e] = ((long) (c - 1) << 32) | e;
            pos[e] = a - 1; qid[e] = t; sgn[e] =  1; e++;
        }
        Arrays.sort(key);

        bit = new int[n + 1];
        int[] ans = new int[q];
        int p = 0;
        for (int k = 0; k < m; k++) {
            long thr = key[k] >>> 32;
            int id = (int) key[k];
            while (p < n && (item[p] >>> 20) <= thr) {
                add((int) (item[p] & 0xFFFFF));
                p++;
            }
            ans[qid[id]] += sgn[id] * sum(pos[id]);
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
| Scan per query | `O(q·n)` | `O(n)` | ~400 s — TLE |
| Value prefix table | `O(1)` query | `O(n·10⁹)` | impossible memory |
| Merge-sort tree | `O(q log²n)` | `O(n log n)` | ~2·10⁷ — passes, heavy |
| Offline BIT sweep | `O((n+q) log n)` | `O(n+q)` | ~7·10⁶ — comfortable |

The two `Arrays.sort` calls dominate in practice; the BIT work is the
cheap half.

---

## 7. Gotchas

- **`bit[0]` must never be touched.** `add(0)` loops forever because
  `0 + (0 & -0) = 0`. Every corner can produce a prefix limit of `0`
  (when `a = 1`), so `sum` guards with `i > 0` — and no path may ever
  call `add(0)`. Positions start at `1`.
- **The lower value edge is `c − 1`, not `c`.** `F` counts `≤ v`, so
  "values below `c`" is `F(·, c−1)`. Using `F(·, c)` silently drops
  every element equal to `c`, and the sample still passes.
- **Pack, do not box.** `Integer[]` or `PriorityQueue<int[]>` over
  `8·10⁵` corners is toolkit traps 4 and 7 together and costs an order
  of magnitude. Pack into `long`: sort key high, payload low.
- **20 bits for a position, 32 for a corner id.** `1 << 20` is
  `1 048 576 > 2·10⁵`, so the mask `0xFFFFF` is safe; the corner id
  reaches `8·10⁵` and needs the full low half of `key`.
- **No coordinate compression needed.** The BIT is indexed by
  *position*, already `1..n`; values appear only as sort keys, so `10⁹`
  never becomes an array size.

---

## 8. Interview angle

- **The probe is "can you drop a dimension?"** They want to see whether
  you reach for a 2D BIT (`O(n log² n)` memory, overkill) or notice
  that sorting one axis turns this into 1D plus a sweep. Say "sweep one
  dimension, store the other" out loud.
- **The follow-up is "make it online."** Then it is a **merge-sort
  tree** (each segment-tree node keeps its subarray sorted, binary
  search `O(log n)` nodes ⇒ `O(log² n)`) or a **persistent segment
  tree** over compressed values ⇒ `O(log n)`. Losing offline costs
  exactly one log.
- **Then they add updates.** If `x[i]` can change, offline sweeping
  breaks entirely; you need a BIT of sorted lists or sqrt decomposition
  at `O(log² n)`. Saying "offline no longer works" *is* the answer.
- **Transfers to LC 315, 327, 493.** Count of Smaller Numbers After
  Self, Count of Range Sum, Reverse Pairs — the same "sort one axis,
  Fenwick the other" template with a different rectangle.
