# 03. Polygon Area

> **CSES 2191** · [Task page](https://cses.fi/problemset/task/2191)
> **Difficulty** ★★☆☆☆ · **Pattern** Shoelace / signed area telescoping
> **LeetCode cousin** LC 812 Largest Triangle Area — the `n = 3` case
> **Harness** BufferedReader is fine (2 001 integers); FastIO used anyway

## 1. The problem

A **simple** polygon (no self-intersections) is given by its `n`
vertices in order; vertex `n` closes back to vertex `1`. Print `2a`,
twice the area — the doubling is what makes the answer an integer, so
no floating point is needed anywhere.

**Input.** Line 1: `n`. Then `n` lines of `xᵢ yᵢ`.

**Output.** One integer: `2a`.

| Quantity | Range |
|---|---|
| `n` (vertices) | `3 ≤ n ≤ 1000` |
| every coordinate | `−10⁹ ≤ xᵢ, yᵢ ≤ 10⁹` |
| guarantee | polygon is simple |
| orientation | **not** specified (CW or CCW) |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
4
1 1
4 2
3 5
1 4

Output:
16
```

That quadrilateral has area `8`, so `2a = 16`. Sanity check it by hand:
its bounding box is `3 × 4 = 12`, and the four corner triangles you cut
away total `4` — leaving `8`.

## 2. What is really being asked

**This is Green's theorem, discretised.** The area enclosed by a closed
curve is the line integral `a = ½ ∮ (x dy − y dx)`. On a straight edge
from `pⱼ` to `pᵢ` that integral evaluates in closed form, and summing
over all `n` edges collapses to the **shoelace formula**:

```
2a = | Σ over edges (j → i) of  ( xⱼ·yᵢ − xᵢ·yⱼ ) |
```

**Read it as:** for each edge, cross-multiply its two endpoints as
vectors from the origin, add up all `n` results, and the absolute value
is twice the area.

- `j → i` — consecutive vertices, with the last edge running `n−1 → 0`
- `xⱼ·yᵢ − xᵢ·yⱼ` — the cross product `cross(pⱼ, pᵢ)`, i.e. twice the
  **signed** area of triangle `(origin, pⱼ, pᵢ)`
- the outer `| · |` — because the input orientation is unspecified; a
  clockwise polygon gives the same magnitude with a minus sign

**Why the signs cancel exactly right.** Each term is a signed triangle
from the origin out to one edge. Edges on the "far side" of the origin
sweep positive area; edges on the near side sweep negative area and
subtract the overshoot back off. Parts of the plane outside the polygon
get added and removed exactly once, so they telescope to zero. This is
why the formula needs **no** case analysis for concave polygons, and no
requirement that the origin be inside.

**The magnitude, and the surprise.** Coordinates reach `10⁹`, so each
term `xⱼ·yᵢ − xᵢ·yⱼ` reaches `2·10¹⁸`, and `n = 1000` terms could in
principle sum to `2·10²¹` — far past `Long.MAX_VALUE = 9.223·10¹⁸`. The
*answer*, though, cannot: the polygon lives inside a `2·10⁹ × 2·10⁹`
box, so `a ≤ 4·10¹⁸` and `2a ≤ 8·10¹⁸`. Section 7 explains why the
overflow in between is harmless.

## 3. Brute force

Shoelace is `O(n)` and is the intended solution, so there is nothing
slower to reject. What *is* worth rejecting is the first idea most
people actually have.

**Naive idea 1 — count the lattice cells.** Walk the bounding box and
test each cell centre for membership.

```
box side  ≤ 2·10⁹ + 1
cells     ≈ (2·10⁹)² = 4·10¹⁸
Java ~10⁸ ops/s ⇒ 4·10¹⁰ s ≈ 1 300 years ⇒ TLE (limit 1.00 s)
```

It is also only approximate — the polygon's corners are not on cell
boundaries.

**Naive idea 2 — fan-triangulate and add `|area|`.** Pick vertex `0`,
form triangles `(p₀, pᵢ, pᵢ₊₁)`, add the **absolute** area of each.
`O(n)` and fast — and **wrong** on every concave polygon. Counter-
example, an arrowhead:

```
(0,0) (4,0) (4,4) (2,1) (0,4)        truth: 2a = 20

|cross(p₁,p₂)| from p₀ : |4·4 − 0·4| = 16
|cross(p₂,p₃)| from p₀ : |4·1 − 4·2| =  4
|cross(p₃,p₄)| from p₀ : |2·4 − 1·0| =  8
sum of absolutes       = 28  ✗   (signed: 16 − 4 + 8 = 20 ✓)
```

The notch at `(2,1)` is a region the fan covers twice; only the *sign*
removes it. Dropping `Math.abs` from inside the loop and applying it
once at the end is the entire fix — and that fix **is** shoelace.

**Naive idea 3 — ear-clipping triangulation.** Correct, `O(n²) = 10⁶`
operations, comfortably inside the limit — and about 40 lines of fiddly
convexity and containment tests instead of five. Right answer, wrong
amount of code.

## 4. Optimal approach

Each edge contributes the signed triangle it makes with the origin. The
diagram shows why the outside cancels:

```
              ▲ y
              │              p₂
              │             ╱ ╲
              │        p₁ ╱     ╲ p₃
              │          │        │
     ─────────O──────────┴────────┴────────▶ x
              │   ╲       ╲      ╱
              │      ╲      ╲   ╱
              │         ╲    ╲ ╱
              │            ╲ p₄

  edge p₁→p₂ : sweeps  +  (counter-clockwise about O)
  edge p₂→p₃ : sweeps  +
  edge p₃→p₄ : sweeps  −  (clockwise about O)
  edge p₄→p₁ : sweeps  −
  wedges outside the polygon are added once, removed once
```

**A worked trace on the sample.** Vertices `(1,1) (4,2) (3,5) (1,4)`,
taking edges as `j → i` with `j` the previous index:

```
 j    i    xⱼ·yᵢ − xᵢ·yⱼ
(1,4)(1,1)  1·1 − 1·4  = −3
(1,1)(4,2)  1·2 − 4·1  = −2
(4,2)(3,5)  4·5 − 3·2  = +14
(3,5)(1,4)  3·4 − 1·5  = +7
                  sum  = 16   ⇒  2a = |16| = 16  ✓
```

**The steps.**

1. Read `n` and the `n` coordinate pairs into two `long[]` arrays.
   Widen at the read site.
2. Run one loop with a trailing index `j = n − 1` that becomes `i` at
   the end of each iteration — the idiom `for (i = 0, j = n-1; i < n;
   j = i++)` handles the wrap-around edge without a modulo or a
   duplicated first vertex.
3. Accumulate `x[j]*y[i] − x[i]*y[j]` into a single `long`.
4. Print `Math.abs(sum)`.

**Invariant.** After processing edges `0 … k`, the accumulator holds
exactly twice the signed area swept from the origin by the open chain
`p₀ … p_k` — reduced modulo `2⁶⁴`, which by Section 7 is the same thing
once the chain closes.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] x = new long[n], y = new long[n];
        for (int i = 0; i < n; i++) {
            x[i] = io.nextInt();       // widen at the read site
            y[i] = io.nextInt();
        }
        // j trails i by one; j = n-1 closes the polygon for free.
        // The accumulator may wrap past 2^63 on adversarial input;
        // that is safe -- see Gotchas.
        long twice = 0;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            twice += x[j] * y[i] - x[i] * y[j];
        }
        io.println(Math.abs(twice));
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

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| lattice-cell counting | `O(4·10¹⁸)` | `O(1)` | TLE **and** approximate |
| fan with `Math.abs` inside | `O(n)` | `O(n)` | WA on every concave case |
| ear clipping | `O(n²) = 10⁶` | `O(n)` | AC, 8× the code |
| shoelace | `O(n)` | `O(n)` | **AC**, ~15 ms |

## 7. Gotchas

- **The intermediate overflow is real, and it is harmless.** A spiral-
  shaped simple polygon can push the running sum past `9.2·10¹⁸`. It
  does not matter: Java's `long` `+`, `−` and `*` are defined by the JLS
  as exact arithmetic **modulo 2⁶⁴** with two's-complement wraparound.
  Every operation here is one of those three, so the final bit pattern
  equals the true `2a` reduced mod `2⁶⁴` — and since the true `2a`
  satisfies `|2a| ≤ 8·10¹⁸ < 2⁶³`, that reduction is the identity. The
  wrapped value read back as a signed `long` is exactly right. (This is
  the same reason hash mixing can overflow freely.)
- **Never introduce a `double`.** `(double) 8_000_000_000_000_000_001L`
  loses the low bits, and the checker wants an exact integer.
- **Print `2a`, not `a`.** Halving is the classic wrong answer here;
  `2a` is odd whenever the true area is a half-integer, which is
  common.
- **Apply `Math.abs` once, at the end.** Inside the loop it silently
  breaks concave polygons (Section 3, idea 2). Note that
  `Math.abs(Long.MIN_VALUE)` returns `Long.MIN_VALUE` — irrelevant here
  because `|2a| ≤ 8·10¹⁸`, but worth knowing it is not a safe total
  function.
- **`j = i++` in the loop header** is doing real work: it makes `j` the
  previous index *and* wraps `j` from `n−1` to `0` with no modulo. If
  you prefer `(i + 1) % n`, keep it — just do not append a duplicate of
  vertex `0` to the array and then forget it is there.
- **Orientation is not given.** Do not assume counter-clockwise and skip
  the `abs`; CSES feeds both orientations.

## 8. Interview angle

- **The probe is "why does the sign cancellation work for concave
  polygons?"** The answer is the telescoping argument, not a picture:
  each point outside the polygon is swept an equal number of times
  positively and negatively. Say that, then draw the arrowhead
  counter-example from Section 3 — it converts hand-waving into proof.
- **The follow-up is Pick's theorem** (file 05): once you have `2a` as
  an exact integer, lattice-point counts fall out for free. That chain —
  exact `2a` → Pick → interior points — is the single most reused idea
  in the CSES geometry section.
- **The other follow-up is orientation.** "How do you tell whether the
  input is clockwise?" Answer: the *sign* of the shoelace sum before you
  take `abs`. Positive is counter-clockwise under the standard
  y-up axis convention. That sign is also how convex-hull code decides
  which turns to pop.
- **Transfers to LC 812 Largest Triangle Area** (shoelace with `n = 3`)
  and to any "area of the polygon formed by points" question. In backend
  work it is how you compute the size of a geofence or a map tile's
  coverage without ever touching a floating-point library.
