# 08. Maximum Manhattan Distances

> **CSES 3410** · [Task page](https://cses.fi/problemset/task/3410)
> **Difficulty** ★★★☆☆ · **Pattern** Chebyshev shear, running extremes
> **LeetCode cousin** Maximum of Absolute Value Expression (LC 1131) —
> the same sign-pattern trick, one dimension larger
> **Harness** FastIO required

---

## 1. The problem

A set starts empty. `n` points are inserted one at a time. After each
insertion, print the largest Manhattan distance between any two points
currently in the set.

**Input.** First line `n`; then `n` lines, each `x y`.
**Output.** `n` lines — the current maximum after each insertion.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x`, `y` | `-10⁹ ≤ x, y ≤ 10⁹` |
| Guarantee | all points distinct |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5
1 1
3 2
2 4
2 1
4 5

Output
0
3
4
4
7
```

One point alone has distance `0` to itself. After `(3,2)` arrives the
only pair is `(1,1)–(3,2)`, distance `2 + 1 = 3`. Adding `(2,1)` adds no
pair better than the `4` already found; `(4,5)` finally beats it with
`(1,1)–(4,5)` at `3 + 4 = 7`.

---

## 2. What is really being asked

**The maximum of a sum of absolute values is the hard part.** The
Manhattan distance `|Δx| + |Δy|` couples the two coordinates: you
cannot maximise `|Δx|` and `|Δy|` independently and add, because the
pair achieving one need not achieve the other.

**One identity decouples them.** For any reals `a`, `b`:

```
|a| + |b| = max(|a + b|, |a − b|)
```

**Read it as:** the L1 length of a 2-vector equals the L∞ (larger
coordinate) length of that same vector after you rotate the plane by
45°.

- If `a` and `b` share a sign, `|a+b| = |a|+|b|` and it wins.
- If they differ, `|a−b| = |a|+|b|` and that one wins.
- Neither can exceed `|a|+|b|` by the triangle inequality, so the `max`
  is exactly right.

**Substitute `a = Δx`, `b = Δy`.** Define `u = x + y` and `v = x − y`.
Then the Manhattan distance between two points is
`max(|Δu|, |Δv|)` — the Chebyshev distance in the sheared frame. And
Chebyshev **does** decouple:

```
max over pairs of max(|Δu|,|Δv|)
      = max( maxU − minU , maxV − minV )
```

**Read it as:** the widest pair in a Chebyshev world is just the wider
of the two axis spans — a `max` of `max`es can be split per axis, which
is exactly what `|Δx| + |Δy|` refused to allow.

So the whole problem collapses to four running scalars. No data
structure, no geometry, one pass.

---

## 3. Brute force

**The honest first idea: compare the new point to every old point.**
Keep the best-so-far, and when point `i` arrives compute `|Δx| + |Δy|`
against all `i` earlier points, taking the max.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ distance evaluations
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

It is correct — the maximum over a set only grows when a new element
joins, so the incremental scan is valid. It is merely `200×` too slow.
Recomputing all pairs from scratch at every step would be `O(n³)`, i.e.
`4·10¹⁵`, which is not worth writing down.

---

## 4. Optimal approach

**The picture.** A Manhattan ball is a diamond; the shear
`(x,y) → (x+y, x−y)` turns it into an axis-aligned square, and the
extreme points of a square are found by four independent min/max
scans.

```
  L1 ball: |dx| + |dy| <= r      L-inf ball: max(|du|,|dv|) <= r

            ▲                      ┌─────────────┐
           ╱ ╲                     │             │
          ╱   ╲     u = x + y      │      ·      │
         ◀  ·  ▶   ──────────▶     │             │
          ╲   ╱     v = x - y      │             │
           ╲ ╱                     └─────────────┘
            ▼
        a diamond                   an axis-aligned square
```

**Worked trace on the sample.**

```
 point    u=x+y  v=x-y   minU..maxU  minV..maxV  answer
 (1,1)      2      0        2..2        0..0        0
 (3,2)      5      1        2..5        0..1        3
 (2,4)      6     -2        2..6       -2..1        4
 (2,1)      3      1        2..6       -2..1        4
 (4,5)      9     -1        2..9       -2..1        7
```

Row 3: the `u` span is `6−2 = 4`, the `v` span is `1−(−2) = 3`, so the
answer is `4` — realised by `(1,1)–(2,4)`, distance `1 + 3 = 4`. Row 4
changes neither span, so the answer repeats.

**The steps.**

1. Keep four `long`s: `minU`, `maxU`, `minV`, `maxV`.
2. Read a point, compute `u = x+y`, `v = x−y`.
3. Update the four extremes with four comparisons.
4. Print `max(maxU − minU, maxV − minV)`.

**Why the `√2` disappears.** A true 45° rotation is
`u = (x+y)/√2`, `v = (x−y)/√2`. Dropping the `1/√2` scales the whole
plane by `√2` — and that is exactly the factor that makes the Chebyshev
distance in the new frame equal the Manhattan distance in the old one.
The unscaled shear is the version that keeps everything in integers,
which is why no `double` ever appears.

**Invariant.** After `k` insertions the four scalars are the exact
extremes of `{u_i}` and `{v_i}` over the first `k` points, and the
printed value is the true maximum Manhattan distance among them.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long minU = Long.MAX_VALUE, maxU = Long.MIN_VALUE;
        long minV = Long.MAX_VALUE, maxV = Long.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            long x = io.nextInt();
            long y = io.nextInt();
            long u = x + y;                // 45-degree shear, exact
            long v = x - y;
            if (u < minU) minU = u;
            if (u > maxU) maxU = u;
            if (v < minV) minV = v;
            if (v > maxV) maxV = v;
            // spans reach 4e9 — long, not int
            io.println(Math.max(maxU - minU, maxV - minV));
        }
        io.flush();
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

        void println(long v) { sb.append(v).append('\n'); }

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
| Rescan all pairs each step | `O(n³)` | `O(n)` | `4·10¹⁵` — hopeless |
| Compare new vs all old | `O(n²)` | `O(n)` | `2·10¹⁰` — ~200 s, TLE |
| Chebyshev shear | `O(n)` | `O(1)` | four comparisons per point |

`O(1)` space is not a typo: the points themselves are never stored. The
only reason this needs FastIO is the `2·10⁵` output lines.

---

## 7. Gotchas

- **`long`, not `int`.** `u = x+y` reaches `2·10⁹`, which squeezes into
  an `int` — but the span `maxU − minU` reaches `4·10⁹` and does not.
  This is the exact overflow that makes half the wrong submissions
  print negative numbers.
- **Seed the extremes properly.** `Long.MAX_VALUE` / `Long.MIN_VALUE`,
  not `0`; coordinates are negative as often as positive. Seeding with
  `0` silently reports `2·10⁹` for a one-point set.
- **`n = 1` must print `0`,** and it does: `maxU − minU = 0`. Do not
  special-case it, and do not skip the print.
- **The two extremes need not be the same pair.** `maxU−minU` is
  realised by one pair, `maxV−minV` possibly by another; the answer is
  the larger, and both are achievable, so the max is attained.
- **This trick does not invert.** The *minimum* Manhattan distance is
  not `min(spanU, spanV)` — `min` does not commute with the inner
  `max`. Closest pair under L1 still needs the sweep machinery of file
  06, Minimum Euclidean Distance.
- **No `Math.sqrt`, no `double`, no `/ 2`.** The unscaled shear is
  exact; introducing `√2` is how people turn a `O(n)` integer problem
  into a precision bug.

---

## 8. Interview angle

- **The probe is the identity.** Expect "prove
  `|a|+|b| = max(|a+b|,|a−b|)`". Two lines: same sign, different sign.
  Being able to say it cold is what makes the rest look easy.
- **The immediate follow-up is dimensions.** In `d` dimensions the
  maximum L1 distance is `max` over the `2^(d−1)` sign patterns
  `s·x = Σ sᵢxᵢ` of `max(s·x) − min(s·x)`. Here `d = 2` gives the two
  patterns `+ +` and `+ −`. LC 1131 is the `d = 3` case in disguise.
- **The second follow-up is deletion.** "Now points can also be
  removed." Four scalars become four multisets (or two
  `TreeMap`s keyed by `u` and `v`) and the cost goes to `O(log n)` per
  operation. Say that before they ask.
- **Transfers to** every "maximise a sum of absolute differences"
  problem — LC 1131, and the Manhattan-MST construction, which sorts by
  `u` and `v` for the same reason.
