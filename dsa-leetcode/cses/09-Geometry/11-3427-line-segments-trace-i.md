# 11. Line Segments Trace I

> **CSES 3427** · [Task page](https://cses.fi/problemset/task/3427)
> **Difficulty** ★★★★☆ · **Pattern** Upper envelope of lines, monotone CHT
> **LeetCode cousin** none — pure CP; the convex hull trick has no clean
> LeetCode representative, though it is the same monotone stack as file 07
> **Harness** FastIO required

---

## 1. The problem

`n` line segments share the same `x`-extent: each runs from `(0, y1)`
to `(m, y2)`, and each has an **integer slope**. For every integer
`x = 0, 1, …, m`, print the largest `y` any segment attains there.

**Input.** First line `n` and `m`; then `n` lines, each `y1 y2`.
**Output.** `m+1` integers — the maxima for `x = 0 … m`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 10⁵` |
| `y1`, `y2` | `0 ≤ y1, y2 ≤ 10⁹` |
| Guarantee | every slope `(y2 − y1)/m` is an integer |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
4 5
1 6
7 2
5 5
10 0

Output
10 8 6 5 5 6
```

At `x = 0` the four segments sit at `1, 7, 5, 10`, so `10` wins. At
`x = 3` they are at `4, 4, 5, 4`, so the flat segment `5 → 5` wins.

---

## 2. What is really being asked

**"Segment" is a costume; these are lines.** Every segment spans the
whole interval `[0, m]`, so no segment ever starts or stops partway.
The `i`-th one is the line

```
y_i(x) = b_i + k_i · x      b_i = y1_i      k_i = (y2_i − y1_i)/m
```

**Read it as:** the intercept is the left endpoint, and the slope is
the total rise divided by the fixed run `m`. The statement guarantees
that division is exact, so `k_i` is an integer and nothing ever leaves
integer arithmetic.

**So the task is the upper envelope of `n` lines, sampled at `m+1`
consecutive integers.** The envelope is a concave piecewise-linear
function: as `x` grows, the winning line's slope only ever increases,
because a steeper line that has caught up never falls behind again.

**That monotonicity is the whole algorithm.** Sort the lines by slope,
throw away the ones that never surface, and walk `x` from `0` to `m`
with a pointer that only moves forward. This is the **convex hull
trick** — and it is genuinely a convex hull: a line `y = kx + b` is the
point `(k, b)` in the dual plane, and the lines on the upper envelope
are exactly the points on the upper hull of those duals. Same monotone
stack as file 07, one plane over.

---

## 3. Brute force

**The honest first idea: evaluate everything.** For each `x` in
`0 … m`, loop over all `n` lines and keep the largest `b + k·x`.

**Cost.** Time `O(n·m)`, space `O(n)`.

```
n = 10⁵, m = 10⁵  ⇒  n · m = 10¹⁰ evaluations
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**The tempting half-fix is a Li Chao tree** — a segment tree over
`x ∈ [0, m]` that stores one candidate line per node, `O(log m)` to
insert and `O(log m)` to query, giving `O((n + m) log m) ≈ 3.4·10⁶`.
That passes. It is also strictly more machinery than this problem
needs, because the queries arrive in sorted order, which is exactly the
condition that makes the cheaper monotone version legal.

---

## 4. Optimal approach

**The trace, honestly.** Four lines, `m = 5`, winner bracketed:

```
   segment    slope    x= 0    1    2    3    4    5
   1→6         +1         1    2    3    4    5  [ 6]
   7→2         −1         7    6    5    4    3    2
   5→5          0         5    5    5  [ 5][ 5]   5
  10→0         −2      [10] [ 8] [ 6]   4    2    0
  ---------------------------------------------------
   answer                10    8    6    5    5    6
```

**Read it as:** the winner walks up the slope order `−2 → 0 → +1` and
never walks back. The line `7 − x` never wins at any `x` — it is
dominated by `max(10 − 2x, 5)` everywhere — so the hull drops it before
the sweep ever starts.

**The pop test, in integers only.** For three lines in increasing slope
order, `l2` is useless exactly when `l1` and `l3` already cross at or
before the place where `l2` would have overtaken `l1`:

```
x12 = (b1 − b2)/(k2 − k1)      x13 = (b1 − b3)/(k3 − k1)

l2 useless  ⇔  x13 ≤ x12
            ⇔  (b1 − b3)·(k2 − k1) ≤ (b1 − b2)·(k3 − k1)
```

**Read it as:** cross-multiply instead of dividing, so the test is one
comparison of two integer products. Both denominators are positive
because the slopes increase, so the inequality does not flip.

- `b` is an intercept, at most `10⁹`, so `|b1 − b3| ≤ 10⁹`.
- `k` is a slope, at most `10⁹` in absolute value (the case `m = 1`),
  so `|k2 − k1| ≤ 2·10⁹`.
- The products are therefore at most `2·10¹⁸`, against
  `Long.MAX_VALUE = 9.223·10¹⁸`. `long` is exact; a `double` division
  here would be the only source of error in the whole program.

**The steps.**

1. Read each segment as `(k, b)`. Sort by `k` ascending, `b` ascending.
2. Build the hull. Equal slopes: keep only the larger `b`. Then pop
   while the top three satisfy the test above.
3. Sweep `x = 0 … m` with a pointer into the hull, advancing while the
   next line is at least as high at this `x`.
4. Print the current winner's value.

**Invariant.** The stack always holds lines in strictly increasing
slope order whose intersection abscissae are strictly increasing; the
pointer always indexes the line that is highest at the current `x`, and
because the envelope is concave it never needs to move backwards — so
the whole sweep is `O(n + m)` after the sort.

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

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();
        long[] p = new long[n];
        for (int i = 0; i < n; i++) {
            long b = io.nextInt();         // y at x = 0
            long y2 = io.nextInt();        // y at x = m
            long k = (y2 - b) / m;         // exact: slope is integral
            p[i] = ((k + OFF) << 31) | b;  // sort by k, then by b
        }
        shuffle(p);                        // anti-quicksort (trap 4)
        Arrays.sort(p);

        long[] ks = new long[n];
        long[] bs = new long[n];
        int sz = 0;
        for (int i = 0; i < n; i++) {
            long k = (p[i] >>> 31) - OFF;
            long b = p[i] & MASK;
            if (sz > 0 && ks[sz - 1] == k) sz--;   // keep larger b
            while (sz >= 2 && bad(ks[sz - 2], bs[sz - 2],
                                  ks[sz - 1], bs[sz - 1], k, b)) sz--;
            ks[sz] = k;
            bs[sz] = b;
            sz++;
        }

        int ptr = 0;
        for (int x = 0; x <= m; x++) {
            while (ptr + 1 < sz
                   && bs[ptr + 1] + ks[ptr + 1] * x
                      >= bs[ptr] + ks[ptr] * x) ptr++;
            io.print(bs[ptr] + ks[ptr] * x);
            io.print(x == m ? '\n' : ' ');
        }
        io.flush();
    }

    // middle line never surfaces?  cross-multiplied, |terms| <= 2e18
    static boolean bad(long k1, long b1, long k2, long b2,
                       long k3, long b3) {
        return (b1 - b3) * (k2 - k1) <= (b1 - b2) * (k3 - k1);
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

        void print(long v) { sb.append(v); }

        void print(char c) { sb.append(c); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Evaluate every line at every `x` | `O(n·m)` | `O(n)` | `10¹⁰` — TLE |
| Li Chao tree | `O((n+m) log m)` | `O(m)` | `3.4·10⁶` — passes |
| Monotone CHT | `O(n log n + m)` | `O(n)` | sort dominates — fastest |

The sort is `10⁵` packed `long`s; after it, the hull build and the
sweep are one forward pass each, with no divisions anywhere.

---

## 7. Gotchas

- **Divide once, at input.** `k = (y2 − y1)/m` is exact only because
  the statement guarantees integral slopes. Every later comparison
  cross-multiplies; the moment a `/` appears inside `bad`, the answer
  becomes a rounding lottery.
- **Equal slopes break the test.** `k2 − k1 = 0` makes both sides zero
  and the pop rule meaningless. Collapse equal slopes first, keeping
  the larger intercept — the sort order `(k asc, b asc)` makes that a
  single `sz--`.
- **`≤` in `bad`, not `<`.** With `<`, three lines meeting at one point
  all stay on the hull; the pointer sweep still prints the right value,
  but the stack carries dead entries and the "strictly increasing
  intersections" invariant is lost.
- **`>=` in the pointer advance, not `>`.** At a tie the later line has
  the larger slope and is about to win; advancing on equality keeps the
  pointer from stalling and re-testing the same pair at every `x`.
- **The pointer is never reset.** It is `O(n + m)` total *only* because
  `x` increases monotonically. Any reordering of queries makes this
  wrong and you must fall back to Li Chao or a binary search over the
  hull.
- **Output is one line, space-separated, `m+1` values.** Emit a newline
  after the last value, not a trailing space; build it all in one
  `StringBuilder` (toolkit trap 2) — `10⁵` calls to `println` would
  cost more than the algorithm.

---

## 8. Interview angle

- **Say "upper envelope" before you say "convex hull trick".** The
  interviewer is checking that you recognise a max-of-linear-functions
  structure; the data structure is the second question, not the first.
- **The probe is "why may the pointer only move forward?"** Because the
  envelope of lines is concave, so the argmax slope is non-decreasing
  in `x`. If they then say "queries arrive in arbitrary order", the
  answer is binary search over the hull, `O(log n)`, or a Li Chao tree
  if insertions are also arbitrary.
- **The follow-up is DP optimisation.** `dp[i] = max_j (dp[j] + a_j·b_i)`
  is this exact structure, which is why CHT shows up far more in DP
  problems than in geometry ones. Mention it; it is what the technique
  is actually for.
- **Transfers to** the monotone-stack family generally (file 07 is the
  same pop-until-convex loop on points instead of lines) and to
  Li Chao / kinetic segment trees when the offline order is lost.
