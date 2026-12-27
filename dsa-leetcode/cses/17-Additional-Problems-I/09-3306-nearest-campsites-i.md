# 09. Nearest Campsites I

> **CSES 3306** · [Task page](https://cses.fi/problemset/task/3306)
> **Difficulty** ★★★★☆ · **Pattern** Quadrant sweep, Fenwick prefix max
> **LeetCode cousin** 01 Matrix (542) — the toy-grid version
> **Harness** FastIO required

---

## 1. The problem

A campground is an integer grid: `n` squares hold **reserved**
campsites, `m` hold **free** ones, no square holds two. Distance is
Manhattan, `|x₁−x₂| + |y₁−y₂|`. For every free campsite take its
distance to the **nearest** reserved one; print the **largest** of
those `m` values.

**Input** — line 1: `n` and `m`. Then `n` lines `x y` (reserved), then
`m` lines `x y` (free).

**Output** — one integer.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 10⁵` |
| `x`, `y` | `1 ≤ x, y ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input          Output
4 2            5
1 1
5 2
2 6
4 7
1 3
7 5
```

Free `(1,3)` is `2` from reserved `(1,1)`; free `(7,5)` is `5` from
both `(5,2)` and `(4,7)` and nothing is closer. `max(2,5) = 5`.

---

## 2. What is really being asked

**Classification first.** This is **computational geometry** — nearest
neighbour under the L1 metric, solved by a sweep line carrying a
Fenwick tree. It belongs beside [09 — Geometry](../09-Geometry/) and
borrows its structure from
[05 — Range Queries](../05-Range-Queries/). The "max" is a red
herring: the work is all `m` nearest distances; the max is one line.

**The trap the story sets.** "Grid" + "nearest" + "Manhattan" is the
signature of multi-source BFS (LeetCode 542), and that reflex is
wrong here: the grid is `10⁶ × 10⁶ = 10¹²` squares with only `2·10⁵`
occupied. Anything that touches cells is dead on arrival. This is a
**point set**, not a grid.

**The one idea that unlocks it.** The absolute values are what stop you
sorting. Split the plane around the query into four quadrants: inside
each, both absolute values resolve to a fixed sign, the distance
becomes a **sum of separable coordinates**, and sums are exactly what
a sweep can maximise.

---

## 3. Brute force

**The honest first idea.** For each free site, scan all reserved sites
and keep the minimum. Then take the max over free sites.

**Cost.** Time `O(n·m)`, space `O(n+m)`.

```
n = m = 10⁵   ⇒  n · m = 10¹⁰ distance evaluations
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the pair count is four orders of magnitude over budget,
so the answer must avoid looking at most pairs, not merely evaluate
them faster.

**The other tempting idea, and why it dies.** Multi-source BFS from all
reserved squares gives every square's distance in `O(cells)`:

```
cells = 10⁶ × 10⁶ = 10¹²   (and 4 bytes each = 4 TB)
```

**Read it as:** the coordinate bound, not the site count, kills grid
methods. Compression does not rescue it — `2·10⁵` distinct rows and
columns still make `4·10¹⁰` cells, and compressed cells no longer have
unit edge length, so BFS stops meaning the right thing.

---

## 4. Optimal approach

**Step 1 — cut the plane at the query point.**

```
                  │
      NW          │          NE
   px ≤ qx        │       px ≥ qx        every reserved point p
   py ≥ qy        │       py ≥ qy        sits in at least one of
  ────────────────q────────────────      the four CLOSED quadrants
      SW          │          SE          around the query q
   px ≤ qx        │       px ≥ qx
   py ≤ qy        │       py ≤ qy
                  │
```

The quadrants are closed, so they cover the plane and
`nearest(q) = min` over the four quadrant-restricted nearests.

**Step 2 — inside one quadrant the absolute values vanish.** Take SW,
where `px ≤ qx` and `py ≤ qy`:

```
dist(p,q) = (qx − px) + (qy − py) = (qx + qy) − (px + py)
```

**Read it as:** `qx + qy` is a constant for this query, so finding the
closest SW point means finding the reserved point with the **largest**
`px + py` among those below-and-left of `q`.

- `px + py` — the "anti-diagonal coordinate" of a point; points with
  equal `px + py` lie on one 45° line
- the same algebra gives `(px − py)` for the SE quadrant, and so on

**Step 3 — a sweep makes "below and left" free.** Sort all points,
reserved and free together, by `x` ascending, then walk the list: a
reserved point records `px + py` at index `py` of a **prefix-max**
Fenwick tree, and a free point queries the prefix max over `1 … qy`.

The sweep order enforces `px ≤ qx`; the prefix query enforces
`py ≤ qy`. Two constraints, two different mechanisms — that is the
whole trick.

**Step 4 — the other three quadrants are the same code.** With
`C = 10⁶ + 1`, replacing `x` by `C − x` turns "left of `q`" into
"right of `q`" and keeps the value range intact. Four passes over
`(sx, sy) ∈ {keep, flip}²` cover everything, each only lowering a
site's recorded best.

**A real trace — the SW pass on the sample.** Reserved `(1,1) (5,2)
(2,6) (4,7)`, free `(1,3) (7,5)`:

```
 x=1  insert (1,1)      tree[1] = 1+1 = 2
 x=1  query  (1,3)      max over y≤3 = 2  → d = (1+3) − 2 = 2
 x=2  insert (2,6)      tree[6] = 8
 x=4  insert (4,7)      tree[7] = 11
 x=5  insert (5,2)      tree[2] = 7
 x=7  query  (7,5)      max over y≤5 = 7  → d = (7+5) − 7 = 5
```

Both answers are already exact after this one pass; the other three
fail to improve them. Answer `max(2,5) = 5`. ✓

**Invariant.** Once the sweep has consumed every point with `x ≤ X`,
the tree holds at each `y` the largest `px + py` over reserved points
with `px ≤ X` and exactly that `py`. A prefix-max query at `qy`
returns the best SW candidate for `q`, and nothing else.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int C = 1000001;     // one past the max coordinate
    static final int[] tree = new int[C + 1];

    static void upd(int i, int v) {   // point update, prefix max
        for (; i <= C; i += i & -i) if (tree[i] < v) tree[i] = v;
    }

    static int qry(int i) {           // max over 1..i, 0 = empty
        int r = 0;
        for (; i > 0; i -= i & -i) if (tree[i] > r) r = tree[i];
        return r;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] rx = new int[n], ry = new int[n];
        for (int i = 0; i < n; i++) {
            rx[i] = io.nextInt();
            ry[i] = io.nextInt();
        }
        int[] fx = new int[m], fy = new int[m];
        for (int i = 0; i < m; i++) {
            fx[i] = io.nextInt();
            fy[i] = io.nextInt();
        }

        int[] best = new int[m];
        Arrays.fill(best, Integer.MAX_VALUE);
        long[] ev = new long[n + m];

        for (int pass = 0; pass < 4; pass++) {
            boolean sx = (pass & 1) != 0, sy = (pass & 2) != 0;
            for (int i = 0; i < n; i++) {
                long x = sx ? C - rx[i] : rx[i];
                ev[i] = (x << 21) | i;          // bit 20 clear
            }
            for (int i = 0; i < m; i++) {
                long x = sx ? C - fx[i] : fx[i];
                ev[n + i] = (x << 21) | (1L << 20) | i;
            }
            Arrays.sort(ev);       // by x, reserved first on ties
            Arrays.fill(tree, 0);
            for (long e : ev) {
                int idx = (int) (e & 0xFFFFF);
                int x = (int) (e >>> 21);
                if ((e & (1L << 20)) == 0) {
                    int y = sy ? C - ry[idx] : ry[idx];
                    upd(y, x + y);
                } else {
                    int y = sy ? C - fy[idx] : fy[idx];
                    int q = qry(y);
                    if (q > 0) {
                        int d = x + y - q;
                        if (d < best[idx]) best[idx] = d;
                    }
                }
            }
        }
        int ans = 0;
        for (int i = 0; i < m; i++) if (best[i] > ans) ans = best[i];
        System.out.println(ans);
    }

    // ------ input half of the harness, 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs | `O(n·m)` | `O(n+m)` | ~100 s, TLE |
| Grid BFS | `O(10¹²)` | 4 TB | impossible |
| 4 quadrant sweeps | `O((n+m) log)` | `O(n+m+C)` | ~0.25 s, AC |

Measured `0.24 s` on `n = m = 10⁵` random points with coordinates to
`10⁶`. The four `Arrays.sort` calls dominate; Fenwick work is only
`4 · 2·10⁵ · 20 ≈ 1.6·10⁷` steps.

---

## 7. Gotchas

- **Ties in `x` must insert before they query.** A reserved point with
  `px = qx` is legally in the SW quadrant. Packing the type into bit
  20, below the `x` field, makes one `Arrays.sort` order by `x` and
  then put reserved (bit clear) first — no comparator, no objects.
- **A max-Fenwick supports only *prefix* max, and only while values
  never decrease.** Points are inserted and never removed, which is
  the licence to use it. A general range max needs a segment tree.
- **Clear the tree between passes.** Mirrored coordinates make a stale
  entry silently plausible rather than obviously wrong. Four
  `Arrays.fill` over `10⁶` ints costs ~4 ms.
- **`C = 10⁶ + 1`,** so `C − x` lands in `1 … 10⁶` and never hits the
  Fenwick's forbidden index `0`. And `0` is a safe empty sentinel
  because `px + py ≥ 2` for every real point.
- **`int` is enough** for distances — the diameter is `2·10⁶`. Only
  the packed sort keys need `long`.

---

## 8. Interview angle

- The signal is whether you can turn a metric full of absolute values
  into something monotone. "Split into quadrants so the signs are
  fixed, then each quadrant is a dominance query" is the sentence.
- **Expected follow-up:** "print every free site's distance, not just
  the max." That is Nearest Campsites II (file 10), and this code
  already computes it.
- **Second follow-up:** "what if reserved sites arrive online?" The
  offline sweep collapses; you need a k-d tree, or rebuild in blocks.
- **Transfers to:** LeetCode 542 (01 Matrix) for the toy-grid version,
  and 1584 (Min Cost to Connect All Points), whose optimal solution
  prunes Manhattan MST edges with this exact quadrant sweep.
