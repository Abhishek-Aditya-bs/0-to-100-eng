# 02. Line Segment Intersection

> **CSES 2190** · [Task page](https://cses.fi/problemset/task/2190)
> **Difficulty** ★★★☆☆ · **Pattern** Straddle test + collinear box check
> **LeetCode cousin** none — pure CP (LC 836 is the axis-aligned baby case)
> **Harness** FastIO required — up to 800 001 integers on input

## 1. The problem

Segment 1 joins `p₁ = (x₁,y₁)` to `p₂`. Segment 2 joins `p₃` to `p₄`.
Do the two **closed** segments share at least one point? Touching at a
single endpoint counts. Lying on top of each other counts. Answer `t`
independent queries.

**Input.** Line 1: `t`. Then `t` lines of eight integers
`x1 y1 x2 y2 x3 y3 x4 y4`.

**Output.** `YES` or `NO` per query.

| Quantity | Range |
|---|---|
| `t` (queries) | `1 ≤ t ≤ 10⁵` |
| every coordinate | `−10⁹ ≤ · ≤ 10⁹` |
| degeneracy | `p₁ ≠ p₂` and `p₃ ≠ p₄` |
| input integers | `8·10⁵ + 1` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5
1 1 5 3 1 2 4 3
1 1 5 3 1 1 4 3
1 1 5 3 2 3 4 1
1 1 5 3 2 4 4 1
1 1 5 3 3 2 7 4

Output:
NO
YES
YES
YES
YES
```

Query 1: two parallel-ish segments that never meet. Query 2: they share
the endpoint `(1,1)`. Query 5: `(3,2)` and `(7,4)` lie on the same line
as `(1,1)–(5,3)`, and the two spans **overlap** from `(3,2)` to `(5,3)`
— collinear overlap is still an intersection.

## 2. What is really being asked

**Strip the geometry and this is a sign table.** Reuse the cross product
from file 01. Write `side(a, b, p)` for the sign of
`cross(b − a, p − a)`: `+1` left, `−1` right, `0` on the infinite line.
Compute four of them:

```
d₁ = side(p₁, p₂, p₃)     d₃ = side(p₃, p₄, p₁)
d₂ = side(p₁, p₂, p₄)     d₄ = side(p₃, p₄, p₂)
```

**Read it as:** `d₁, d₂` say which side of *line 1* the two endpoints of
segment 2 fall on; `d₃, d₄` say the mirror thing for line 2.

- `d₁ · d₂ < 0` — segment 2's endpoints **straddle** line 1
- `d₃ · d₄ < 0` — segment 1's endpoints straddle line 2
- both straddles at once ⇒ the segments cross at one interior point

**The degenerate half is where the problem lives.** When any `dᵢ = 0`
the straddle product is `0`, not negative, so the clean test says
nothing — and that is exactly a touching endpoint or a collinear
overlap, the two configurations CSES's test data is built to punish.
Each zero gets one follow-up question: *the point is on the infinite
line; is it also inside the segment's bounding box?* For an already-
collinear point, that box test **is** membership in the segment.

**The magnitude.** Same bound as file 01: coordinates `≤ 10⁹`,
differences `≤ 2·10⁹`, each product `≤ 4·10¹⁸`, each cross `≤ 8·10¹⁸`,
against `Long.MAX_VALUE = 9.223·10¹⁸`. Every `side` value is a `long`
and every comparison is exact.

## 3. Brute force

**The honest first idea.** Both segments have integer endpoints, so walk
the lattice points of segment 1 and test each against segment 2.

**Cost.** Segment 1 carries `gcd(|Δx|, |Δy|) + 1` lattice points, up to
`2·10⁹ + 1` of them.

```
points per segment ≈ 2·10⁹
queries            = 10⁵
work               = 2·10¹⁴ membership tests
Java ~10⁸ simple ops/s  ⇒ ~2·10⁶ s ⇒ TLE (limit 1.00 s)
```

It is also **wrong**, which matters more: `(0,0)–(2,2)` and `(0,2)–(2,0)`
meet at `(1,1)`, a lattice point, but `(0,0)–(3,1)` and `(0,1)–(3,0)`
meet at `(1.5, 0.5)`, which no lattice walk will ever visit.

**The second idea — solve for the intersection parameter** by Cramer's
rule: `den = cross(p₂−p₁, p₄−p₃)`, `sNum = cross(p₃−p₁, p₄−p₃)`,
`s = sNum / den`, then require `0 ≤ s ≤ 1`. In `double` this dies twice
over: `den` can be `0` (parallel), and the division rounds —
`s = 1.0000000000000002` reports NO on a genuine endpoint touch. You
*can* keep it exact by never dividing (compare `sNum` against `den` as a
fraction; both fit in `long`) — but `den == 0` still needs the whole
collinear branch, so you pay for Cramer's rule and still owe the sign
table. The sign table alone is simpler.

## 4. Optimal approach

Four configurations, and the code must answer YES to the last three:

```
(a) proper crossing        (b) endpoint on interior
    d₁·d₂ < 0 and              d₁ = 0 and p₃ lies
    d₃·d₄ < 0                  in box(p₁p₂)
         ● p₃                            ● p₄
         │                              ╱
  p₁ ●───┼───● p₂             p₁ ●─────●─────● p₂
         │                             p₃
         ● p₄

(c) shared endpoint        (d) collinear overlap
    d₁ = 0 and d₃ = 0          all four dᵢ = 0
  p₁ ●═════● p₂              p₁ ●───────● p₂
      ╲                             p₃ ●───────● p₄
       ● p₄  (p₃ = p₁)                └overlap┘
```

**The steps.**

1. Compute `d₁, d₂, d₃, d₄` as **signs** (`−1, 0, +1`), not as raw cross
   products.
2. If `d₁·d₂ < 0` **and** `d₃·d₄ < 0`, return YES — case (a). Both
   straddles must hold; one alone means the *lines* cross outside one of
   the segments.
3. Otherwise test each zero in turn: if `dᵢ == 0` and the corresponding
   point lies inside the other segment's bounding box, return YES. Four
   such tests cover (b), (c) and (d) with no extra code.
4. Otherwise NO.

**Why the bounding box suffices.** A point `p` with
`cross(b − a, p − a) = 0` lies on the *infinite* line `ab`. On that
line, "between `a` and `b`" is exactly `min(aₓ,bₓ) ≤ pₓ ≤ max(aₓ,bₓ)`
**and** the same in `y`. No division, no parameter, no epsilon.

**Why four box tests catch collinear overlap.** Two overlapping
intervals always put at least one of their four endpoints inside the
other — so one of the four tests fires. Collinear but *disjoint*
segments still have all four `dᵢ = 0`, yet every box test fails, and the
answer is correctly NO.

**Invariant.** The answer is YES exactly when the four signs show a
double straddle, or some endpoint is simultaneously collinear with and
inside the box of the opposite segment.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            long ax = io.nextInt(), ay = io.nextInt();
            long bx = io.nextInt(), by = io.nextInt();
            long cx = io.nextInt(), cy = io.nextInt();
            long dx = io.nextInt(), dy = io.nextInt();
            io.println(hit(ax, ay, bx, by, cx, cy, dx, dy)
                     ? "YES" : "NO");
        }
        io.flush();
    }

    // sign of cross(b-a, p-a); |cross| <= 8e18 so long is exact
    static int side(long ax, long ay, long bx, long by,
                    long px, long py) {
        long v = (bx - ax) * (py - ay)
               - (by - ay) * (px - ax);
        return v > 0 ? 1 : v < 0 ? -1 : 0;
    }

    // valid only when p is already collinear with a-b
    static boolean inBox(long ax, long ay, long bx, long by,
                         long px, long py) {
        return Math.min(ax, bx) <= px && px <= Math.max(ax, bx)
            && Math.min(ay, by) <= py && py <= Math.max(ay, by);
    }

    static boolean hit(long ax, long ay, long bx, long by,
                       long cx, long cy, long dx, long dy) {
        int d1 = side(ax, ay, bx, by, cx, cy);
        int d2 = side(ax, ay, bx, by, dx, dy);
        int d3 = side(cx, cy, dx, dy, ax, ay);
        int d4 = side(cx, cy, dx, dy, bx, by);
        // (a) each segment strictly splits the other
        if (d1 * d2 < 0 && d3 * d4 < 0) return true;
        // (b)(c)(d) touching, shared endpoint, collinear overlap
        if (d1 == 0 && inBox(ax, ay, bx, by, cx, cy)) return true;
        if (d2 == 0 && inBox(ax, ay, bx, by, dx, dy)) return true;
        if (d3 == 0 && inBox(cx, cy, dx, dy, ax, ay)) return true;
        if (d4 == 0 && inBox(cx, cy, dx, dy, bx, by)) return true;
        return false;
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

| Approach | Time | Space | Verdict at max t |
|---|---|---|---|
| walk lattice points | `O(t · 2·10⁹)` | `O(1)` | TLE **and** WA |
| `double` Cramer's rule | `O(t)` | `O(1)` | WA on touches |
| sign table + box | `O(t)`, 4 crosses | `O(t)` out | **AC**, ~60 ms |

## 7. Gotchas

- **Never multiply the raw cross products.** `d1 * d2` is safe only
  because `side` already collapsed each to `−1/0/+1`. Writing
  `cross1 * cross2 < 0` multiplies two values up to `8·10¹⁸` and
  overflows into a random sign — the single most common bug in this
  problem.
- **One straddle is not enough.** If only `d₁·d₂ < 0`, the infinite
  *line* through `p₁p₂` splits segment 2, but the crossing point may sit
  far outside segment 1. Both products must be negative.
- **The bounding-box test is only valid after `dᵢ == 0`.** Applied to a
  non-collinear point it happily returns `true` for points that are
  merely inside the rectangle, not on the segment. Order matters.
- **Collinear-but-disjoint is the test that breaks naive fixes.**
  `(0,0)–(1,0)` and `(2,0)–(3,0)` have all four signs `0`. A solution
  that returns YES whenever every `dᵢ == 0` is wrong; the box tests are
  what save it.
- **Zero-length segments** are excluded by the statement, but the code
  survives them anyway: if `p₁ = p₂` then `side(p₁,p₂,·)` is always `0`
  and the box test degrades to an exact point-equality check. Worth
  saying out loud if an interviewer removes the guarantee.
- **`println` per query TLEs** (00-Java-Toolkit.md §4, trap 2). 10⁵
  answers, one `StringBuilder`, one flush.

## 8. Interview angle

- **The probe is the degenerate cases, always.** Anyone can write the
  double-straddle test. The signal is whether you volunteer "…and now
  the four collinear cases", and whether you know why the bounding-box
  check is sufficient rather than hand-waving it.
- **The follow-up is "now do `n` segments".** Name Bentley–Ottmann: a
  sweep line over `2n` endpoint events with a balanced BST ordered by
  current `y`, checking only newly adjacent pairs — `O((n + k) log n)`
  for `k` intersections. You are not expected to code it; you are
  expected to say *why* adjacency in the sweep order is the only place
  the first intersection can appear.
- **The second follow-up is robustness.** "What if the coordinates are
  `double`s from GPS?" You cannot get an exact answer, so you pick a
  predicate policy: snap to a fixed-point grid and return to integers,
  or use adaptive-precision predicates (Shewchuk). Never "add an
  epsilon" — it is not transitive, so it yields contradictory answers
  on the same input set.
- **Transfers to LC 836 Rectangle Overlap** (the axis-aligned case,
  where the box test *is* the whole answer) and to any interval-overlap
  question — case (d) is interval intersection on a slanted line.
