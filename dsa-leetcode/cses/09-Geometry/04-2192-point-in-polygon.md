# 04. Point in Polygon

> **CSES 2192** · [Task page](https://cses.fi/problemset/task/2192)
> **Difficulty** ★★★☆☆ · **Pattern** Ray casting with half-open edges
> **LeetCode cousin** none — pure CP (nearest idea: the SVG `fill-rule`)
> **Harness** BufferedReader is fine (4 002 integers); FastIO used anyway

## 1. The problem

A **simple** polygon is given by its `n` vertices in order. For each of
`m` query points, print whether it is strictly `INSIDE`, strictly
`OUTSIDE`, or exactly on the `BOUNDARY` (on an edge or at a vertex).

**Input.** Line 1: `n m`. Then `n` lines of `xᵢ yᵢ` (the polygon), then
`m` lines of `x y` (the queries).

**Output.** `m` lines, each `INSIDE`, `OUTSIDE` or `BOUNDARY`.

| Quantity | Range |
|---|---|
| `n` (vertices) | `3 ≤ n ≤ 1000` |
| `m` (queries) | `3 ≤ m ≤ 1000` |
| all coordinates | `−10⁹ ≤ · ≤ 10⁹` |
| guarantee | polygon is simple |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
4 3
1 1
4 2
3 5
1 4
2 3
3 1
1 3

Output:
INSIDE
OUTSIDE
BOUNDARY
```

`(1,3)` sits on the edge from `(1,4)` down to `(1,1)` — that edge is the
vertical segment `x = 1`, `1 ≤ y ≤ 4` — so it is `BOUNDARY`, which the
code must detect *before* any inside/outside reasoning.

## 2. What is really being asked

**Jordan's curve theorem, made computational.** A simple closed curve
splits the plane into exactly two regions. Shoot a ray from the query
point off to infinity and count how many times it crosses the boundary:
**odd means inside, even means outside**. Every crossing flips which
region you are in, and "infinitely far away" is definitely outside.

**Pick the ray so the arithmetic stays integral.** Use the horizontal
ray going in `+x` from `p`. An edge `pᵢ → pⱼ` can only cross it if the
edge's `y`-span contains `p.y`, and then the crossing is to the right of
`p` exactly when `p` is on a specific side of the directed edge — a
**cross product sign**, not an intersection point. No division, no
`double`, nothing to round.

**The degenerate case is a vertex sitting exactly on the ray**, which a
careless test counts twice — once per incident edge — or zero times.
The fix is a **half-open** rule: an edge owns its lower endpoint's `y`
and disowns its upper one, written as

```
(yᵢ > p.y) != (yⱼ > p.y)
```

**Read it as:** exactly one endpoint is strictly above the ray. That is
true for `[min, max)` of the edge's `y`-range, so a vertex on the ray is
claimed by exactly one of its two edges, and a horizontal edge lying on
the ray is claimed by neither — which is correct, because a horizontal
edge does not cross a horizontal ray, it grazes it.

**The magnitude.** Coordinates `≤ 10⁹`, differences `≤ 2·10⁹`, each
product `≤ 4·10¹⁸`, each cross product `≤ 8·10¹⁸`, all against
`Long.MAX_VALUE = 9.223·10¹⁸`. Every decision is an exact `long`
comparison against zero.

## 3. Brute force

Ray casting at `O(n)` per query — `n·m = 10⁶` total — *is* the intended
solution. What deserves rejecting are the two ideas that come first.

**Naive idea 1 — rasterise and flood fill.** Draw the polygon into a
grid, fill from outside, look up each query.

```
bounding box ≤ (2·10⁹)² = 4·10¹⁸ cells
Java ~10⁸ ops/s ⇒ 4·10¹⁰ s ≈ 1 300 years ⇒ TLE (limit 1.00 s)
memory                     ⇒ 4·10¹⁸ bits ≈ 500 PB
```

Dead on both axes, and it would still round the boundary.

**Naive idea 2 — the `atan2` winding sum.** Add the signed angles
`∠(pᵢ, p, pᵢ₊₁)` around the query point; the total is `±2π` inside and
`0` outside.

**Cost.** `O(n·m) = 10⁶` `atan2` calls, roughly 0.05–0.15 s in Java — it
*would* fit. It dies on correctness instead: **it cannot report
`BOUNDARY` at all**, because the angle sum is discontinuous exactly on
the boundary and no threshold separates an edge point from an interior
one. It also puts transcendental functions in the inner loop of a
problem whose every input is an integer — the tell that you took a
wrong turn.

**The upgrade is mechanical.** Replace "angle" with "sign of a cross
product" and the method becomes exact integer arithmetic. That is ray
casting.

## 4. Optimal approach

Shoot the ray right from `p` and count boundary crossings:

```
            p₂ ●────────────────● p₃
              ╱                  ╲
             ╱                    ╲
   q ●······X······················X······▶   2 crossings
           ╱                        ╲          ⇒ OUTSIDE
      p₁ ●                           ╲
           ╲              p ●·········X·····▶  1 crossing
            ╲                        ╱         ⇒ INSIDE
             ●──────────────────────● p₄

   half-open rule: an edge counts when exactly one endpoint
   is strictly above the ray, so a vertex on the ray is
   claimed by one edge, never two, never none.
```

**Per edge `pᵢ → pⱼ`, two integer questions.**

```
cr = (xⱼ − xᵢ)·(p.y − yᵢ) − (yⱼ − yᵢ)·(p.x − xᵢ)
```

**Read it as:** `cr` is the cross product `cross(pⱼ − pᵢ, p − pᵢ)` — the
signed side of the directed edge that `p` falls on.

- `cr == 0` **and** `p` inside the edge's bounding box ⇒ `BOUNDARY`,
  answer immediately (this is file 02's collinear test, reused verbatim)
- otherwise, if `(yᵢ > p.y) != (yⱼ > p.y)`, the edge spans the ray;
  it crosses to the *right* of `p` when `cr > 0` for an upward edge
  (`yⱼ > yᵢ`) or `cr < 0` for a downward one. Toggle the parity flag.

**Why that sign rule is the "crossing is to the right" test.** The
textbook condition is `p.x < xᵢ + (xⱼ − xᵢ)·(p.y − yᵢ)/(yⱼ − yᵢ)`.
Multiply through by `d = yⱼ − yᵢ`, non-zero whenever the straddle test
passed, and it becomes `cr > 0` — with the direction flipped when
`d < 0`, because multiplying an inequality by a negative reverses it.
That is the whole derivation, and it is why no division survives.

**Why `cr == 0` never reaches the toggle branch.** If the straddle test
passed, `p.y` lies in the edge's `y`-range and the edge is not
horizontal. `cr == 0` would then put `p` on that line at a height inside
the range — i.e. on the segment — which the `BOUNDARY` check already
returned on. The toggle branch only ever sees a strictly-signed `cr`.

**Invariant.** After edges `0 … k`, the flag is the parity of the
crossings strictly right of `p` among them, each counted exactly once
thanks to the half-open rule.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static long[] x, y;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        x = new long[n];
        y = new long[n];
        for (int i = 0; i < n; i++) {   // widen at the read site
            x[i] = io.nextInt();
            y[i] = io.nextInt();
        }
        while (m-- > 0) {
            long px = io.nextInt(), py = io.nextInt();
            io.println(classify(px, py));
        }
        io.flush();
    }

    static String classify(long px, long py) {
        boolean inside = false;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            // cross(pj - pi, p - pi); |cr| <= 8e18 < Long.MAX
            long cr = (x[j] - x[i]) * (py - y[i])
                    - (y[j] - y[i]) * (px - x[i]);
            if (cr == 0
                    && Math.min(x[i], x[j]) <= px
                    && px <= Math.max(x[i], x[j])
                    && Math.min(y[i], y[j]) <= py
                    && py <= Math.max(y[i], y[j])) {
                return "BOUNDARY";
            }
            // half-open y-straddle: each crossing counted once
            if ((y[i] > py) != (y[j] > py)) {
                boolean up = y[j] > y[i];
                if (up ? cr > 0 : cr < 0) inside = !inside;
            }
        }
        return inside ? "INSIDE" : "OUTSIDE";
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n·m |
|---|---|---|---|
| rasterise + flood fill | `O(4·10¹⁸)` | 500 PB | TLE, MLE, inexact |
| `atan2` winding sum | `O(nm)` trig | `O(n)` | fits, but no `BOUNDARY` |
| integer ray casting | `O(nm) = 10⁶` | `O(n)` | **AC**, ~25 ms |
| sort edges + binary search | `O((n+m) log n)` | `O(n)` | overkill here |

The last row is the real answer if `m` were `10⁶`. At `n, m ≤ 1000` the
flat `10⁶` loop wins on simplicity.

## 7. Gotchas

- **Check `BOUNDARY` first, and check it on every edge.** A point can be
  on an edge and also produce an odd crossing parity; if you compute
  parity first and return early, you print `INSIDE` for a boundary
  point. Scan all `n` edges, returning the moment a collinear-and-in-box
  hit appears.
- **The half-open rule is the whole degenerate-case story.** Using
  `yᵢ <= py && py <= yⱼ` double-counts a vertex sitting on the ray and
  flips the answer for the point directly left of it. The asymmetric
  `(yᵢ > py) != (yⱼ > py)` is not a style choice.
- **Horizontal edges must contribute nothing.** With the half-open rule
  they automatically do: `yᵢ == yⱼ` makes both sides of the `!=` equal.
  Any hand-rolled variant that special-cases them is a bug waiting.
- **Widen before multiplying.** `(x[j] - x[i]) * (py - y[i])` on `int`s
  overflows at `4·10¹⁸`; store the polygon in `long[]` so the
  multiplication is already `long × long`.
- **Vertices count as boundary.** A query equal to a vertex has
  `cr == 0` and sits in that edge's box, so it returns `BOUNDARY` — as
  required. The usual bug is writing `<` instead of `<=` in the box
  comparison, which silently loses every vertex query.

## 8. Interview angle

- **The probe is the degenerate ray.** "What if the ray passes exactly
  through a vertex?" The wrong answers are "perturb the ray" and "use a
  random direction". The right answer is the half-open interval rule,
  which is deterministic, exact, and free.
- **The follow-up is winding number vs parity.** Replace the toggle with
  `wind += up ? +1 : −1` and test `wind != 0`. For a **simple** polygon
  the two agree. For a self-intersecting one they disagree, and that
  disagreement is exactly the `evenodd` versus `nonzero` `fill-rule` in
  SVG and Canvas — the same two rules, under the same two names, in a
  spec you have shipped code against.
- **The scaling follow-up:** "now `10⁶` queries against a fixed
  polygon". Preprocess: sort the edges into a sweep structure keyed by
  `y` (persistent segment tree, or trapezoidal decomposition) and answer
  each query in `O(log n)`. Naming trapezoidal decomposition scores here
  even without coding it.
- **Where it shows up:** geofencing ("is this delivery address in the
  service area"), hit-testing in a canvas UI, map-tile clipping. The
  transferable habit is deciding boundary membership *exactly*, so two
  services never disagree about the same address.
