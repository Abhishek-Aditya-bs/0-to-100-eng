# 15. Area of Rectangles

> **CSES 1741** · [Task page](https://cses.fi/problemset/task/1741)
> **Difficulty** ★★★★☆ · **Pattern** Sweep line + area segment tree
> **LeetCode cousin** 850 Rectangle Area II (same problem, mod 10⁹+7)
> **Harness** FastIO required

## 1. The problem

Given `n` axis-aligned rectangles, compute the area of their **union** —
every point covered by at least one rectangle counted exactly once, no
matter how many rectangles pile on top of it.

**Input.** Line 1: `n`. Then `n` lines `x1 y1 x2 y2`, the bottom-left
and top-right corners.
**Output.** One integer: the total area of the union.

| Quantity | Bound |
|---|---|
| `n` | `1 … 10⁵` |
| `x1`, `x2` | `−10⁶ ≤ x1 < x2 ≤ 10⁶` |
| `y1`, `y2` | `−10⁶ ≤ y1 < y2 ≤ 10⁶` |
| Limits | 1.00 s · 512 MB |

**Example**

```
3
1 3 4 5
3 1 7 4
5 3 8 6
```
```
24
```

Draw the three rectangles on a unit grid and count covered cells:

```
 y
 5 │ . . . . # # #     # = covered unit cell
 4 │ # # # . # # #     R1 = x[1,4) y[3,5)
 3 │ # # # # # # #     R2 = x[3,7) y[1,4)
 2 │ . . # # # # .     R3 = x[5,8) y[3,6)
 1 │ . . # # # # .
   └────────────────▸ x
     1 2 3 4 5 6 7     column c = the strip x ∈ [c, c+1)
```

`3 + 6 + 7 + 4 + 4 = 24` cells. Note the overlaps: R1∩R2 has area 1 and
R2∩R3 has area 2, and `6 + 12 + 9 − 1 − 2 = 24`.

## 2. What is really being asked

**This is Klee's measure problem in two dimensions.** Inclusion–
exclusion is the textbook identity and useless here — `2¹⁰⁰⁰⁰⁰` terms.
The union must be computed **without ever naming an intersection**.

**Rewrite the area as an integral.** Let `C(x)` be the total length of
the y-slice covered at abscissa `x`. Then

```
area = ∫ C(x) dx
```

**Read it as:** slide a vertical line across the plane; at every
position it cuts the union in a set of y-intervals; add up their length
times the distance the line travelled.

- `C(x)` — the covered y-length at abscissa `x`
- `∫` — a sum here, not calculus: `C` is a step function

**The key structural fact.** `C(x)` only changes where some rectangle
starts or ends — `2n ≤ 2·10⁵` places — and is **constant** between two
consecutive event abscissae. The integral collapses into a sum of `2n`
rectangular contributions, and the problem becomes: maintain `C` under
"add `+1` coverage on `[y1, y2)`" and "undo it", reading `C` after each
batch.

**Coordinate bound and the magnitude that matters.**

```
|x|, |y| ≤ 10⁶  ⇒  width ≤ 2·10⁶, height ≤ 2·10⁶
max area = 2·10⁶ × 2·10⁶ = 4·10¹²
max int  = 2.1·10⁹          (the area overflows int ~2000×)
```

**Read it as:** the running area is a `long`; the per-step product
`(x − prevX) · C` is also a `long`, so cast **before** multiplying, not
after.

## 3. Brute force

**The honest first idea.** Compress both axes into at most `2n`
distinct values each, giving a grid of `(2n−1)×(2n−1)` elementary
cells; for each cell ask "is any rectangle covering it" and add its
true area. Time `O(n²)` if you mark cells per rectangle, space `O(n²)`.

```
grid cells = (2·10⁵)² = 4·10¹⁰ cells
even 1 byte each = 40 GB  ⇒  MLE, and 4·10¹⁰ ops ⇒ ~400 s ⇒ TLE
```

**Read it as:** the compressed grid is the right *idea* with a
quadratic number of cells; only one of the two axes may be
materialised.

## 4. Optimal approach

**Sweep one axis, keep a segment tree on the other.** Compress only the
`y` axis into `k ≤ 2n` distinct values, giving `k − 1` **elementary
strips** `[ys[i], ys[i+1])`. Build a segment tree over the strips where
each node stores two numbers:

- `cnt[v]` — how many rectangles cover **this whole node's y-range** and
  were assigned to `v` by the canonical decomposition
- `cov[v]` — the covered length inside `v`'s y-range

```
cov[v] = (ys[hi+1] - ys[lo])          if cnt[v] > 0
       = 0                            if cnt[v] == 0 and v is a leaf
       = cov[left] + cov[right]       otherwise
```

**Read it as:** if this node is fully covered by a rectangle assigned to
it, its whole span counts; otherwise only what the children report.

- `lo`, `hi` — the strip indices the node owns
- `ys[hi+1] - ys[lo]` — the node's real y-extent

**The sweep, traced on the sample.** Events: `+R1` at `x=1`, `+R2` at
`x=3`, `−R1` at `x=4`, `+R3` at `x=5`, `−R2` at `x=7`, `−R3` at `x=8`.

| x band | width | active | covered y | area |
|---|---|---|---|---|
| `[1,3)` | 2 | R1 | `[3,5)` → 2 | 4 |
| `[3,4)` | 1 | R1,R2 | `[1,5)` → 4 | 4 |
| `[4,5)` | 1 | R2 | `[1,4)` → 3 | 3 |
| `[5,7)` | 2 | R2,R3 | `[1,6)` → 5 | 10 |
| `[7,8)` | 1 | R3 | `[3,6)` → 3 | 3 |

`4 + 4 + 3 + 10 + 3 = 24`.

**Steps.**

1. Read all rectangles; collect and sort-unique every `y` value.
2. For each rectangle emit two events, `(x1, +1)` and `(x2, −1)`, each
   carrying the strip range `[rank(y1), rank(y2) − 1]`.
3. Sort events by `x` — pack `(x, id, sign)` into one `long` so you sort
   a primitive array (toolkit trap 4).
4. Walk the events grouped by equal `x`: **first** add
   `(x − prevX) · cov[root]` to the area, **then** apply every event at
   this `x`.
5. Print the accumulated area.

**Invariant.** After all events with abscissa `< x` have been applied,
`cov[root]` equals the covered y-length of the union restricted to the
vertical line at `x − ε`.

**Why there is no lazy propagation.** `cnt[v]` is only ever read at `v`
itself and `cov` is rebuilt bottom-up on the way out of the recursion.
That is sound precisely because every `+1` is matched later by an
identical `−1` on the same node set, so `cnt` never goes negative and a
node's count always describes reality. This is the one segment tree
where "store it at the canonical node and never push" is correct.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] ys;          // sorted distinct y coordinates
    static int[] cnt, cov;    // per node: cover count, covered length

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = 2 * n;
        int[] rx1 = new int[n], rx2 = new int[n];
        int[] ry1 = new int[n], ry2 = new int[n];
        int[] all = new int[m];
        for (int i = 0; i < n; i++) {
            rx1[i] = io.nextInt(); ry1[i] = io.nextInt();
            rx2[i] = io.nextInt(); ry2[i] = io.nextInt();
            all[2 * i] = ry1[i];
            all[2 * i + 1] = ry2[i];
        }
        Arrays.sort(all);
        int k = 0;
        for (int i = 0; i < m; i++)
            if (i == 0 || all[i] != all[i - 1]) all[k++] = all[i];
        ys = Arrays.copyOf(all, k);
        int leaves = k - 1;                 // elementary y-strips
        cnt = new int[4 * leaves];
        cov = new int[4 * leaves];

        int[] lo = new int[n], hi = new int[n];
        long[] ev = new long[m];
        for (int i = 0; i < n; i++) {
            lo[i] = rank(ry1[i]);
            hi[i] = rank(ry2[i]) - 1;       // half-open strip range
            ev[2 * i] = ((long) (rx1[i] + 1000000) << 18)
                        | (i << 1) | 1;     // low bit 1 = open
            ev[2 * i + 1] = ((long) (rx2[i] + 1000000) << 18)
                        | (i << 1);         // low bit 0 = close
        }
        Arrays.sort(ev);
        long area = 0;
        int prevX = (int) (ev[0] >>> 18) - 1000000;
        for (int i = 0; i < m; ) {
            int x = (int) (ev[i] >>> 18) - 1000000;
            area += (long) (x - prevX) * cov[1];  // strip on the left
            while (i < m && (int) (ev[i] >>> 18) - 1000000 == x) {
                int id = (int) ((ev[i] >>> 1) & 0x1FFFF);
                int d = ((int) ev[i] & 1) == 1 ? 1 : -1;
                update(1, 0, leaves - 1, lo[id], hi[id], d);
                i++;
            }
            prevX = x;
        }
        io.println(area);
        io.flush();
    }

    static int rank(int v) {                // exact index of v in ys
        int a = 0, b = ys.length - 1;
        while (a < b) {
            int mid = (a + b) >>> 1;
            if (ys[mid] < v) a = mid + 1; else b = mid;
        }
        return a;
    }

    static void pull(int v, int a, int b) {
        if (cnt[v] > 0) cov[v] = ys[b + 1] - ys[a];
        else if (a == b) cov[v] = 0;
        else cov[v] = cov[2 * v] + cov[2 * v + 1];
    }

    static void update(int v, int a, int b, int l, int r, int d) {
        if (r < a || b < l) return;
        if (l <= a && b <= r) {
            cnt[v] += d;
            pull(v, a, b);
            return;
        }
        int mid = (a + b) >>> 1;
        update(2 * v, a, mid, l, r, d);
        update(2 * v + 1, mid + 1, b, l, r, d);
        pull(v, a, b);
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

| Approach | Time | Space | Verdict at n = 10⁵ |
|---|---|---|---|
| Inclusion–exclusion | `O(2ⁿ)` | `O(n)` | absurd |
| Compressed 2-D grid | `O(n²)` | `O(n²)` | 40 GB → MLE |
| Sweep + area tree | `O(n log n)` | `O(n)` | `3·10⁶` → 0.24 s |

Sorting `2n` packed events dominates the constant; each of the `2n`
updates touches `O(log n) ≈ 18` nodes.

## 7. Gotchas

- **`long` for the area and for the product.** `4·10¹²` overflows `int`
  2000×. Write `(long)(x - prevX) * cov[1]`; casting the *result*
  truncates before the cast and is the most common wrong answer here.
- **Strips are half-open.** A rectangle on `y ∈ [y1, y2]` covers strips
  `rank(y1) … rank(y2) − 1`. Using `rank(y2)` inflates the area — and
  the sample still passes, so you find it only on the hidden tests.
- **`leaves = k − 1`, not `k`.** `k` distinct y values define `k − 1`
  gaps. `y1 < y2` strictly gives `k ≥ 2`, so the tree is never empty —
  a degenerate zero-height rectangle (forbidden here) would break that.
- **Add area *before* applying the events at `x`.** The band you are
  closing is `[prevX, x)`, and its coverage is the state from *before*
  this abscissa's updates. Swapping the two lines shifts every
  contribution by one band.
- **No lazy propagation, and do not add any.** `cnt` lives only at the
  node it was written to; pushing it down breaks the `cnt > 0 ⇒ fully
  covered` reading and silently over-counts.
- **Compress `y` only.** `x` needs no compression — it is consumed in
  sorted order by the sweep. Compressing both is the route back to the
  quadratic grid.

## 8. Interview angle

- The probe is **"union without inclusion–exclusion"**. Saying *sweep
  line* plus *the answer is an integral of a step function* is the
  whole interview; the segment tree is then a detail you can code.
- Expect **"why does this tree need no lazy propagation?"** The answer
  — updates arrive in matched `+1`/`−1` pairs and the only query is at
  the root — separates people who memorised a template from people who
  understand it.
- Follow-ups: **perimeter of the union** (same sweep, also track the
  number of covered intervals); **volume of a union of boxes** (sweep
  `z`, with this 2-D solver inside, `O(n² log n)`); **points covered by
  at least `k` rectangles** (store per-level covered length, not `> 0`).
- Transfers directly to LeetCode 850 (*Rectangle Area II*) and 218
  (*The Skyline Problem*), which is this sweep with `max` instead of
  `union`.
