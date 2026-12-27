# 05. Polygon Lattice Points

> **CSES 2193** · [Task page](https://cses.fi/problemset/task/2193)
> **Difficulty** ★★★★☆ · **Pattern** Pick's theorem + gcd edge counts
> **LeetCode cousin** none — pure CP (the gcd trick powers LC 149)
> **Harness** FastIO required — up to 200 001 integers on input

## 1. The problem

A **simple** polygon is given by its `n` vertices in order, all at
integer coordinates. Count the lattice points (integer-coordinate
points) strictly **inside** it, and the lattice points **on** its
boundary. Print both.

**Input.** Line 1: `n`. Then `n` lines of `xᵢ yᵢ`.

**Output.** Two integers: interior count, then boundary count.

| Quantity | Range |
|---|---|
| `n` (vertices) | `3 ≤ n ≤ 10⁵` |
| every coordinate | `−10⁹ ≤ xᵢ, yᵢ ≤ 10⁹` |
| guarantee | polygon is simple |
| orientation | not specified |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
4
1 1
5 3
3 5
1 4

Output:
6 8
```

Six lattice points sit strictly inside; eight sit on the boundary — the
four vertices plus `(1,2)`, `(1,3)`, `(3,2)` and `(4,4)`.

## 2. What is really being asked

**This is Pick's theorem wearing a polygon costume.** For any simple
polygon with integer vertices:

```
a = i + b/2 − 1
```

**Read it as:** the area equals the interior lattice count, plus half
the boundary count, minus one.

- `a` — the polygon's area (a half-integer)
- `i` — lattice points strictly inside
- `b` — lattice points on the boundary, vertices included

Rearranged for what the problem wants, and using the exactly-integral
`2a` from file 03:

```
i = (2a − b + 2) / 2
```

**Why the theorem is true, in four lines.** (1) It holds for a
*primitive* triangle — one with no lattice points except its three
vertices — where `a = 1/2`, `i = 0`, `b = 3`, and `1/2 = 0 + 3/2 − 1`.
(2) Every lattice polygon can be cut into primitive triangles. (3)
Gluing two lattice polygons along a shared edge adds the areas, adds the
interiors, and converts the shared edge's interior lattice points from
boundary to interior in exactly the bookkeeping the formula needs. (4)
Induction on the number of triangles closes it.

**Counting `b` is a gcd problem.** On the edge from `pⱼ` to `pᵢ` let
`Δx = xᵢ − xⱼ`, `Δy = yᵢ − yⱼ` and `g = gcd(|Δx|, |Δy|)`. The vector
`(Δx/g, Δy/g)` is **primitive** (its own gcd is 1), and a point
`pⱼ + t·(Δx, Δy)` is a lattice point exactly when `t` is a multiple of
`1/g`. So the closed edge carries `g + 1` lattice points; counting each
edge half-open — its start vertex but not its end — gives exactly `g`
per edge and lands every vertex once:

```
b = Σ over edges  gcd(|Δx|, |Δy|)
```

**The magnitudes.** Coordinates `≤ 10⁹`, so `|2a| ≤ 2·(2·10⁹)² =
8·10¹⁸` (the polygon fits a `2·10⁹` box) against
`Long.MAX_VALUE = 9.223·10¹⁸`; each shoelace cross term is `≤ 2·10¹⁸`;
and `b ≤ n · 2·10⁹ = 2·10¹⁴`. Every quantity is a `long`, and
`i ≈ 4·10¹⁸` at worst still fits.

## 3. Brute force

**The honest first idea.** Walk every lattice point of the bounding box
and classify it with file 04's ray-cast test.

**Cost.** Time `O(box · n)`, space `O(n)`.

```
box     ≤ (2·10⁹ + 1)² ≈ 4·10¹⁸ points
per pt  = O(n) = 10⁵ edge tests
work    ≈ 4·10²³ operations
Java ~10⁸ ops/s ⇒ 4·10¹⁵ s ≈ 10⁸ years ⇒ TLE (limit 1.00 s)
```

Even the *boundary* half alone is hopeless naively: one edge can carry
`2·10⁹` lattice points, and `n = 10⁵` edges puts that walk at `2·10¹⁴`
steps, about 23 days. The gcd closes it in one `O(log)` call per edge,
and Pick closes the interior with no walk at all.

**There is no middle algorithm** — you either know Pick's theorem or you
do not solve this problem, which is exactly why the four-line proof
sketch above is worth being able to say out loud.

## 4. Optimal approach

The sample polygon, with every lattice point in range classified:

```
 y
 5 │  .   .   ●   .   .        ● polygon vertex
 4 │  ●   *   *   ○   .        ○ boundary, not a vertex
 3 │  ○   *   *   *   ●        * interior lattice point
 2 │  ○   *   ○   .   .        . outside
 1 │  ●   .   .   .   .
   └──────────────────────▶ x
      1   2   3   4   5

 vertices in order: (1,1) → (5,3) → (3,5) → (1,4) → back
```

**A worked trace, both halves.** Shoelace first (edges as `j → i`):

```
  j      i     xⱼ·yᵢ − xᵢ·yⱼ
(1,4)  (1,1)   1·1 − 1·4 = −3
(1,1)  (5,3)   1·3 − 5·1 = −2
(5,3)  (3,5)   5·5 − 3·3 = +16
(3,5)  (1,4)   3·4 − 1·5 = +7
                     sum  = 18   ⇒  2a = 18,  a = 9
```

Now the boundary, one gcd per edge:

```
 (1,4)→(1,1): |Δ| = (0,3)  gcd = 3
 (1,1)→(5,3): |Δ| = (4,2)  gcd = 2
 (5,3)→(3,5): |Δ| = (2,2)  gcd = 2
 (3,5)→(1,4): |Δ| = (2,1)  gcd = 1
                          b = 8  ✓
```

And Pick closes it:

```
 i = (2a − b + 2) / 2 = (18 − 8 + 2) / 2 = 12 / 2 = 6  ✓
 check: a = i + b/2 − 1  ⇒  9 = 6 + 4 − 1  ✓
```

**The steps.**

1. Read the `n` vertices into two `long[]` arrays, widening at the read
   site.
2. One pass with the trailing index `j = i++`: accumulate the shoelace
   term `x[j]·y[i] − x[i]·y[j]` into `twice`, and add
   `gcd(|x[i]−x[j]|, |y[i]−y[j]|)` into `b`.
3. `a2 = Math.abs(twice)` — the orientation is unspecified, so take the
   magnitude once, at the end.
4. `i = (a2 − b + 2) / 2`, printed before `b`.

**Invariant.** After edge `k`, `twice` holds twice the signed area swept
from the origin by the chain so far (mod `2⁶⁴`), and `b` holds the count
of lattice points on the half-open chain — each vertex counted once.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] x = new long[n], y = new long[n];
        for (int i = 0; i < n; i++) {   // widen at the read site
            x[i] = io.nextInt();
            y[i] = io.nextInt();
        }
        long twice = 0;   // 2a; may wrap past 2^63, still exact
        long b = 0;       // boundary lattice points
        for (int i = 0, j = n - 1; i < n; j = i++) {
            twice += x[j] * y[i] - x[i] * y[j];
            b += gcd(Math.abs(x[i] - x[j]),
                     Math.abs(y[i] - y[j]));
        }
        long a2 = Math.abs(twice);           // = 2a, exact
        // Pick: a = i + b/2 - 1  =>  i = (2a - b + 2) / 2
        long inside = (a2 - b + 2) / 2;
        io.println(inside + " " + b);
        io.flush();
    }

    static long gcd(long a, long b) {
        while (b != 0) { long t = a % b; a = b; b = t; }
        return a;                 // gcd(k, 0) = k: axis edges work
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
| walk the bounding box | `O(4·10¹⁸ · n)` | `O(n)` | TLE by 10⁸ years |
| walk each edge for `b` | `O(2·10¹⁴)` | `O(n)` | TLE (~23 days) |
| shoelace + gcd + Pick | `O(n log C)` | `O(n)` | **AC**, ~40 ms |

`C = 2·10⁹` is the largest coordinate difference, so each Euclidean gcd
costs about `log₂ C ≈ 31` steps at worst — `3·10⁶` operations total.

## 7. Gotchas

- **The shoelace accumulator may overflow, and that is fine.** With
  `n = 10⁵` the running sum can exceed `2⁶³`. Java's `long` `+`, `−`,
  `*` are exact modulo `2⁶⁴` (JLS §15.18), and the true `2a` satisfies
  `|2a| ≤ 8·10¹⁸ < 2⁶³`, so the wrapped value read back as a signed
  `long` **is** `2a`. Same argument as file 03; do not "fix" it with
  `BigInteger`.
- **`(a2 − b + 2)` is always even**, because Pick guarantees
  `2a ≡ b (mod 2)`. If your integer division ever truncates something,
  the bug is upstream — a wrong `b` or a halved area — not in the `/2`.
- **`gcd(k, 0) = k` is load-bearing.** Axis-aligned edges have one delta
  equal to zero; a gcd that special-cases or rejects zero silently
  undercounts every rectangle. The Euclidean loop above returns `k`
  naturally.
- **Take `Math.abs` of the deltas before the gcd.** `−4 % 6` is `−4` in
  Java, so an unsigned-minded gcd can return a negative value and make
  `b` shrink. This is Java's sign-of-the-dividend rule biting again
  (00-Java-Toolkit.md §6).
- **Print interior first, then boundary.** The natural instinct is to
  print the easier number first; the judge wants `i b`.
- **Do not halve the area.** `a` itself is a half-integer. Keep `2a` as
  a `long` all the way into Pick's rearranged form, and the only
  division in the program is the final exact `/2`.

## 8. Interview angle

- **The probe is "prove Pick's theorem"**, or at least "why is it
  true?". The primitive-triangle base case plus the gluing argument is
  what they want — four sentences, no algebra. Volunteering that a
  primitive triangle has area exactly `1/2` is the load-bearing fact.
- **The follow-up is the gcd claim.** Expect "why `gcd(|Δx|, |Δy|)`?"
  The answer is primitivity: dividing the edge vector by its gcd yields
  the shortest lattice vector along that direction, so the lattice
  points on the edge are exactly its integer multiples.
- **The trap follow-up is 3D.** Pick's theorem has **no** 3D analogue —
  the Reeve tetrahedron with vertices `(0,0,0)`, `(1,0,0)`, `(0,1,0)`,
  `(1,1,k)` has exactly four lattice points for every `k`, yet volume
  `k/6`, so no formula in lattice counts alone can determine volume.
  Knowing this is the difference between reciting and understanding.
  The correct generalisation is the Ehrhart polynomial.
- **Transfers to LC 149 Max Points on a Line** and every "count lattice
  points on a segment" subproblem — same gcd, same primitivity argument.
  In production it shows up in raster/vector conversion: how many pixels
  a straight line actually touches is this exact count.
