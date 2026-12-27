# 07. Convex Hull

> **CSES 2195** · [Task page](https://cses.fi/problemset/task/2195)
> **Difficulty** ★★★★☆ · **Pattern** Monotone chain, integer cross product
> **LeetCode cousin** Erect the Fence (LC 587) — the same hull, and it
> also insists on the points that merely *touch* the fence
> **Harness** FastIO required

---

## 1. The problem

Given `n` points in the plane, print the convex hull — the smallest
convex polygon containing all of them. The twist that makes this its
own problem: **every point on the hull boundary counts**, not just the
corners.

**Input.** First line `n`; then `n` lines, each `x y`.
**Output.** First `k`, the hull size, then those `k` points, one per
line, **in any order**.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `3 ≤ n ≤ 2·10⁵` |
| `x`, `y` | `-10⁹ ≤ x, y ≤ 10⁹` |
| Guarantees | points distinct, hull area `> 0` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
6
2 1
2 5
3 3
4 3
4 4
6 3

Output
4
2 1
2 5
4 4
6 3
```

`(3,3)` and `(4,3)` are strictly inside. `(4,4)` is **not** a corner —
it sits exactly on the segment `(2,5)–(6,3)` — and is still in the
answer. That is the whole point of this task.

---

## 2. What is really being asked

**Strip the geometry word away and this is a monotonic stack.** Sort
left to right, walk once, keep a stack of candidates; whenever the
newest three points bend the wrong way the middle one can never be on
the hull, so pop it. Same shape as largest-rectangle-in-histogram —
only the "wrong way" predicate is geometric instead of numeric.

**The predicate is a determinant and must stay in integers.** For
points `O`, `A`, `B`:

```
cross(O, A, B) = (Ax−Ox)·(By−Oy) − (Ay−Oy)·(Bx−Ox)
```

**Read it as:** the signed area of the parallelogram spanned by `OA`
and `OB`; its *sign* is the turn direction at `A`.

- `> 0` left turn (counter-clockwise), `= 0` collinear, `< 0` right
  turn (clockwise)

**The magnitude fact you must be able to quote.** With
`|x|, |y| ≤ 10⁹` each difference is `≤ 2·10⁹`, each product `≤ 4·10¹⁸`,
and their difference `≤ 8·10¹⁸`. `Long.MAX_VALUE` is `9.223·10¹⁸`, so a
`long` cross product is exact with ~15 % headroom. That is why the
statement picked `10⁹` and not `10¹⁰`.

**Never a `double`.** Its mantissa is 53 bits; `8·10¹⁸` needs 63. A
rounded cross product reports "collinear" for points that are not, the
stack pops the wrong element, and the hull is wrong on one hidden test
with nothing to look at.

---

## 3. Brute force

**The honest first idea: test every candidate edge.** A directed pair
`(a, b)` is a hull edge exactly when every other point lies on the left
of the line `a → b`. Try all ordered pairs, check all `n` points
against each, keep the survivors.

**Cost.** Time `O(n³)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n³ = 8·10¹⁵ cross products
Java does ~10⁸ simple ops/s  ⇒  ~8·10⁷ s  ⇒  TLE (limit 1.00 s)
```

**The next-best wrong answer is gift wrapping (Jarvis march):** from
the lowest point, repeatedly scan all `n` points for the one that turns
least — `O(n·h)` with `h` the hull size. Put the points near a circle
and `h = n`:

```
n · h = 2·10⁵ × 2·10⁵ = 4·10¹⁰  ⇒  ~400 s  ⇒  TLE
```

Output-sensitive is only a gift when the output is small, and CSES
makes sure it is not.

---

## 4. Optimal approach

**Andrew's monotone chain.** Sort once, then build the hull in two
sweeps — the bottom edge left-to-right, the top edge right-to-left.

```
 y                          A=(2,1) B=(2,5) C=(3,3)
 5 │ B                      D=(4,3) E=(4,4) F=(6,3)
 4 │       E
 3 │    C  D     F          lower sweep A→F :  A · · · · F
 2 │                        upper sweep F→A :  F  E  B  A
 1 │ A                      hull = A F E B
   └────────────────        (C, D never survive a pop)
     2  3  4  5  6   x

      B                B         left turn  cross > 0  keep A
      ▲                 ╲        right turn cross < 0  pop  A
      │                  ▼
 O───▶A            O───▶A        E survives: cross(F,E,B) = 0
```

1. Sort by `x`, ties by `y`. Deduplicate.
2. **Lower hull.** Sweep `i = 0 … n−1`. While the stack holds ≥ 2
   points and `cross(stack[-2], stack[-1], i) < 0`, pop. Push `i`.
3. Record `base = size + 1` — the floor the upper sweep may not pop
   below.
4. **Upper hull.** Sweep `i = n−2 … 0`, identical pop rule, guarded by
   `size ≥ base`.
5. The final push repeats the first point; drop it. What is left is the
   hull, counter-clockwise.

**Why `< 0` and not `≤ 0`.** `≤ 0` discards collinear points and
returns only corners — 3 on the sample instead of 4. One character is
the whole difference between "convex hull" and this task.

**Invariant.** After `i` is pushed, the stack is exactly the lower hull
of the first `i+1` points, left to right, every consecutive triple
turning left or collinear.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;
public class Main {
    static final long OFF = 1_000_000_000L;
    static final long MASK = (1L << 31) - 1;
    static int[] xs, ys;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] p = new long[n];
        for (int i = 0; i < n; i++) {
            long x = io.nextInt() + OFF;   // 0 .. 2e9, fits 31 bits
            long y = io.nextInt() + OFF;
            p[i] = (x << 31) | y;          // sort key x, then y
        }
        shuffle(p);                        // anti-quicksort (trap 4)
        Arrays.sort(p);
        int m = 0;                         // defensive dedup
        for (int i = 0; i < n; i++)
            if (i == 0 || p[i] != p[i - 1]) p[m++] = p[i];
        n = m;
        xs = new int[n];
        ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = (int) ((p[i] >>> 31) - OFF);
            ys[i] = (int) ((p[i] & MASK) - OFF);
        }
        int[] h = new int[2 * n + 1];
        int k = 0;
        for (int i = 0; i < n; i++) {                // lower hull
            while (k >= 2 && cross(h[k-2], h[k-1], i) < 0) k--;
            h[k++] = i;
        }
        int base = k + 1;                  // upper hull floor
        for (int i = n - 2; i >= 0; i--) {           // upper hull
            while (k >= base && cross(h[k-2], h[k-1], i) < 0) k--;
            h[k++] = i;
        }
        k--;                               // h[k] repeats h[0]
        Arrays.sort(h, 0, k);              // any order; sorted is one
        io.println(k);
        for (int i = 0; i < k; i++) io.println(xs[h[i]], ys[h[i]]);
        io.flush();
    }

    // >0 left turn, 0 collinear, <0 right turn; |value| <= 8e18
    static long cross(int o, int a, int b) {
        long ax = xs[a] - (long) xs[o];
        long ay = ys[a] - (long) ys[o];
        long bx = xs[b] - (long) xs[o];
        long by = ys[b] - (long) ys[o];
        return ax * by - ay * bx;
    }

    static void shuffle(long[] a) {
        Random rnd = new Random(987654321L);
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }
        void println(int a, int b) {
            sb.append(a).append(' ').append(b).append('\n');
        }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs as edges | `O(n³)` | `O(n)` | `8·10¹⁵` ops — hopeless |
| Gift wrapping | `O(n·h)` | `O(n)` | `4·10¹⁰` on a circle — TLE |
| Monotone chain | `O(n log n)` | `O(n)` | sort dominates — passes |

The sort is the whole cost; each index is then pushed once and popped
at most once.

---

## 7. Gotchas

- **`< 0` vs `≤ 0` in the pop test.** `≤ 0` deletes collinear boundary
  points and returns 3 for the sample, not 4. CSES says *print all
  points that lie on the convex hull* — keep them.
- **Overflow is one bit away.** `|cross| ≤ 8·10¹⁸` against
  `9.223·10¹⁸`. `long` only — `int` overflows at `2.1·10⁹`, i.e.
  instantly, and `double` rounds a 63-bit value into 53 bits.
- **`base = k + 1`, not `k`.** The upper sweep must not pop the lower
  hull's last point; with `k` a degenerate input eats it and the
  polygon comes back open.
- **Duplicates and all-collinear input.** The one-line dedup stops a
  repeated point being pushed twice on a `cross == 0`; an all-collinear
  set would come back with every point twice. Positive area is
  guaranteed so the latter cannot appear — say so rather than be caught
  by it.
- **Never sort by `Math.atan2`.** Angular sorting in doubles is the
  classic Graham-scan bug: collinear points get angles differing in the
  last mantissa bit and sort wrongly.

---

## 8. Interview angle

- **The probe is always overflow.** "What type holds the cross
  product, and why?" Answer with the arithmetic: `2·10⁹` differences,
  `4·10¹⁸` products, `8·10¹⁸` result, `long` is exact. That sentence
  separates people who have implemented a hull from people who have
  read about one.
- **The follow-up is rotating calipers.** With the hull in CCW order
  the diameter (farthest pair) falls out in `O(h)` by walking two
  pointers around it.
- **Transfers to LC 587 Erect the Fence** verbatim, and to the
  convex-hull-trick family (see file 11), where the same monotone stack
  maintains an upper envelope of lines instead of points.
