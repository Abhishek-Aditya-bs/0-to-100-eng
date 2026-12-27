# 01. Point Location Test

> **CSES 2189** · [Task page](https://cses.fi/problemset/task/2189)
> **Difficulty** ★★☆☆☆ · **Pattern** Integer cross-product orientation
> **LeetCode cousin** LC 587 Erect the Fence — same primitive, hidden inside
> **Harness** FastIO required — up to 600 001 integers on input

## 1. The problem

A directed line runs through `p₁ = (x₁, y₁)` and `p₂ = (x₂, y₂)`. For a
third point `p₃`, say whether it lies to the **left** of that line, to
the **right** of it, or **on** it — "left" and "right" judged while
standing at `p₁` and facing `p₂`. Answer `t` independent queries.

**Input.** Line 1: `t`. Then `t` lines of six integers
`x1 y1 x2 y2 x3 y3`.

**Output.** One of `LEFT`, `RIGHT`, `TOUCH` per query.

| Quantity | Range |
|---|---|
| `t` (queries) | `1 ≤ t ≤ 10⁵` |
| every coordinate | `−10⁹ ≤ · ≤ 10⁹` |
| degeneracy | `p₁ ≠ p₂` guaranteed |
| input integers | `6·10⁵ + 1` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
3
1 1 5 3 2 3
1 1 5 3 4 1
1 1 5 3 3 2

Output:
LEFT
RIGHT
TOUCH
```

The line goes from `(1,1)` up-right to `(5,3)`, slope `1/2`. At `x = 3`
the line is at `y = 2`, so `(3,2)` sits exactly on it — `TOUCH`. `(2,3)`
is above that line, which is the left hand side when you face up-right.

## 2. What is really being asked

**This is the sign of one determinant, and nothing else.** Let
`u = p₂ − p₁` and `v = p₃ − p₁`. The 2×2 determinant

```
cross(u, v) = u.x · v.y − u.y · v.x
```

**Read it as:** the signed area of the parallelogram spanned by `u` and
`v`, which is positive exactly when `v` is a counter-clockwise turn from
`u`.

- `u.x = x₂ − x₁`, `u.y = y₂ − y₁` — the direction you are facing
- `v.x = x₃ − x₁`, `v.y = y₃ − y₁` — the offset to the queried point
- sign `> 0` → LEFT, `< 0` → RIGHT, `= 0` → collinear → TOUCH

**The whole difficulty is arithmetic, not geometry.** Coordinates are
integers, so `cross` is an integer, so comparing it to zero is *exact* —
provided it does not overflow. `TOUCH` is a measure-zero event that
floating point simply cannot see.

**The magnitude, stated once and reused everywhere in this folder.**
With `|coordinate| ≤ 10⁹`:

```
|u.x|, |v.y|      ≤ 2·10⁹        (a difference of two coords)
|u.x · v.y|       ≤ 4·10¹⁸
|cross(u, v)|     ≤ 8·10¹⁸
Long.MAX_VALUE     = 9.223·10¹⁸
```

**Read it as:** the cross product of two coordinate *differences* fits
in a signed 64-bit integer with about 13 % headroom. That margin is the
single fact the whole CSES geometry section rests on.

## 3. Brute force

There is no slower algorithm to reject — the work is `O(1)` per query
either way. The honest first idea is the *wrong* one: **build the line
as `y = m·x + c` in `double` and compare `y₃`.**

```java
double m = (double)(y2 - y1) / (x2 - x1);   // dies on x1 == x2
double on = y1 + m * (x3 - x1);
if (y3 > on) ... else if (y3 < on) ... else TOUCH;
```

**Cost.** Time `O(t)`, space `O(1)` — fast enough. It fails on accuracy,
not on speed, which is the more interesting failure.

**The arithmetic that kills it.** A point one lattice step off the line
changes `cross` by exactly `1`, so in `y`-units the gap you must resolve
is `1 / |x₂ − x₁| ≈ 5·10⁻¹⁰`. Now price the rounding:

```
product  (y2−y1)·(x3−x1)  reaches 4·10¹⁸ ≈ 2⁶²
double ulp at 2⁶²         = 2⁶² · 2⁻⁵² = 512
after dividing by 2·10⁹   ≈ 2.5·10⁻⁷ of y-error
2.5·10⁻⁷ ÷ 5·10⁻¹⁰        ≈ 500× coarser than the signal
```

**Read it as:** the floating-point noise is five hundred times larger
than the difference you are being asked to detect. It also divides by
`x₂ − x₁`, which is legally zero (a vertical line). Two independent
reasons to never write it.

## 4. Optimal approach

Picture `u` pinned at `p₁`. The cross product's sign says which half
plane `v` landed in:

```
                cross > 0  (LEFT)
       p₃ ●
             ╲  v
              ╲
       p₁ ●────────────────────▶ ●  p₂
                    u
              ╱
             ╱  v'
       p₃'●
                cross < 0  (RIGHT)

       cross = 0 ⇒ v parallel to u ⇒ p₃ on the line
```

**A worked trace on the sample.** Query 1: `p₁ = (1,1)`, `p₂ = (5,3)`,
`p₃ = (2,3)`.

```
u = (5−1, 3−1) = ( 4,  2)
v = (2−1, 3−1) = ( 1,  2)
cross = 4·2 − 2·1 = 8 − 2 = 6  > 0   ⇒ LEFT   ✓
query 3: p₃ = (3,2), v = (2,1), 4·1 − 2·2 = 0 ⇒ TOUCH ✓
```

**The steps.**

1. Read six integers, widening to `long` at the *read* site — the habit
   that prevents every overflow bug below.
2. Form the difference vectors `u = p₂ − p₁` and `v = p₃ − p₁`.
3. Evaluate `cross = u.x·v.y − u.y·v.x` in `long`.
4. Branch on `> 0 / < 0 / == 0` and append the word to the output
   buffer. Never compare to a tolerance — there is no tolerance here.

**Invariant.** `cross` is the exact signed doubled area of triangle
`p₁p₂p₃`; its sign is the orientation of that triangle, and the whole
answer is that sign.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            // widen at the read site: every value below is long
            long x1 = io.nextInt(), y1 = io.nextInt();
            long x2 = io.nextInt(), y2 = io.nextInt();
            long x3 = io.nextInt(), y3 = io.nextInt();
            // |cross| <= 8e18 < Long.MAX_VALUE = 9.223e18
            long cr = (x2 - x1) * (y3 - y1)
                    - (y2 - y1) * (x3 - x1);
            io.println(cr > 0 ? "LEFT"
                     : cr < 0 ? "RIGHT" : "TOUCH");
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

## 6. Complexity

| Approach | Time | Space | Verdict at max t |
|---|---|---|---|
| `double` slope test | `O(t)` | `O(1)` | **WA** — 500× too imprecise |
| `long` cross product | `O(t)` | `O(t)` output | **AC**, ~40 ms |
| `BigInteger` cross | `O(t)` | `O(t)` | AC but ~10× slower |

Space is `O(t)` only because the answers accumulate in one
`StringBuilder` — about 600 kB of text, well inside 512 MB.

## 7. Gotchas

- **`int` overflow is the whole trap, and it hides well.** The
  difference `10⁹ − (−10⁹) = 2·10⁹` still fits an `int`
  (`max = 2.147·10⁹`) — so the subtraction looks innocent and the bug
  only appears one line later, in the *product* `4·10¹⁸`. Widen before
  you multiply, never after: `(long)(x2 - x1) * (y3 - y1)` is safe,
  `(long)((x2 - x1) * (y3 - y1))` is silently wrong.
- **Never `Math.signum` on a `double` cast** of the cross product.
  `(double) 8_000_000_000_000_000_001L` rounds and can flip a `TOUCH`
  into a `LEFT`.
- **Do not multiply two cross products to compare signs** — a habit from
  segment-intersection code. `8·10¹⁸ × 8·10¹⁸` overflows catastrophically.
  Compare each sign separately (see file 02).
- **`println` per query would TLE.** 10⁵ flushes of `System.out` is the
  classic Java-on-CSES death (00-Java-Toolkit.md §4, trap 2). One
  `StringBuilder`, one flush.
- **If coordinates ever reached 10¹⁸**, `long` stops being enough: reach
  for `Math.multiplyHigh` (128-bit product) or `BigInteger`.

## 8. Interview angle

- **The probe is always "prove it is exact".** Say the sentence: *all
  inputs are integers, the determinant of integers is an integer, so
  comparing it to zero is exact; the only risk is overflow, and
  `8·10¹⁸ < 9.2·10¹⁸` retires it.* That one sentence separates people
  who have written geometry from people who have read about it.
- **The follow-up is convex hull.** This cross product *is* the whole
  primitive of monotone chain — the interviewer will ask you to build
  the hull next, and the answer is ~15 lines on top of `cross`:

```java
// monotone chain: pts sorted by (x, y), distinct.
// Returns the hull CCW, no collinear points kept.
static int[] hull(long[] xs, long[] ys, int n) {
    int[] h = new int[2 * n];
    int k = 0;
    for (int i = 0; i < n; i++) {           // lower hull
        while (k >= 2 && cr(xs, ys, h[k-2], h[k-1], i) <= 0) k--;
        h[k++] = i;
    }
    for (int i = n - 2, low = k + 1; i >= 0; i--) {  // upper
        while (k >= low && cr(xs, ys, h[k-2], h[k-1], i) <= 0) k--;
        h[k++] = i;
    }
    return java.util.Arrays.copyOf(h, k - 1);  // drop repeat
}

static long cr(long[] x, long[] y, int a, int b, int c) {
    return (x[b] - x[a]) * (y[c] - y[a])
         - (y[b] - y[a]) * (x[c] - x[a]);
}
```

  Change `<= 0` to `< 0` to *keep* collinear boundary points — that
  single character is the usual follow-up question.
- **The transfer target is LC 587 Erect the Fence** (monotone chain with
  collinear points kept) and LC 812 Largest Triangle Area (this
  determinant, undisguised).
- **Where it shows up in backend work:** geofencing, point-in-service-
  area checks, and "which side of the split plane" in a spatial index.
  The transferable lesson is not the formula — it is *refusing to let a
  decision depend on a float*.
