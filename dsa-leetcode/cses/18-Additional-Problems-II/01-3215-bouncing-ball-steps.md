# 01. Bouncing Ball Steps

> **CSES 3215** · [Task page](https://cses.fi/problemset/task/3215)
> **Difficulty** ★★★☆☆ · **Pattern** Unfold the reflection, then count multiples
> **LeetCode cousin** Mirror Reflection (858)
> **Harness** BufferedReader is fine (FastIO used anyway)

## 1. The problem

A ball starts at the top-left cell `(1,1)` of an `n × m` grid, moving
diagonally away from that corner — down and to the right. Every step it
moves one cell diagonally. When it would leave the grid it bounces:
the offending component of its direction flips. Given `k`, report where
the ball is after `k` steps and how many direction changes happened.

**Input.** First line `t`, the number of tests. Then `t` lines, each
with three integers `n m k`.

**Output.** For each test, three integers: the row, the column, and the
number of direction changes during those `k` steps.

| Quantity | Range |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n`, `m` | `2 ≤ n, m ≤ 10⁹` |
| `k` | `0 ≤ k ≤ 10¹⁸` |
| Time limit | 1.00 s |

**Example.**

```
Input                  Output
6                      1 1 0
3 4 0                  2 2 0
3 4 1                  3 3 1
3 4 2                  2 4 2
3 4 3                  1 3 3
3 4 4                  34 300 3101295
42 1337 123456789
```

In the `3 × 4` grid the ball walks `(1,1) → (2,2) → (3,3) → (2,4) →
(1,3)`. It lands on the bottom row at step 2 (first change), on the
right column at step 3 (second), on the top row at step 4 (third).

## 2. What is really being asked

**The two axes are independent.** The row coordinate never influences
the column coordinate. A diagonal bounce is just two one-dimensional
bounces running side by side, each ticking once per step. So solve the
1-D problem — "a point walks on `1..n`, reversing at the ends, where is
it after `k` ticks?" — twice, and staple the answers together.

**A 1-D bounce is a fold, not a simulation.** Unroll the reflections:
reflect the strip `1..n` about its ends over and over and the bouncing
walk becomes a straight walk on the infinite line. The walk has period
`2(n-1)`: go down `n-1` cells, come back `n-1` cells. Position after
`k` steps is `k mod 2(n-1)`, folded back into `[0, n-1]`.

**The direction-change count is an inclusion–exclusion.** The row
direction flips exactly on the steps where the ball sits on row `1` or
row `n`, and that happens exactly when `k` is a multiple of `n-1`. Same
for columns with `m-1`. A corner hit flips *both* components but the
statement counts it as **one** change — so subtract the steps that are
multiples of both, i.e. multiples of `lcm(n-1, m-1)`.

That last sentence is the whole problem. Everything else is arithmetic.

## 3. Brute force

Simulate. Hold `(r, c, dr, dc)`; each step, if `r + dr` leaves `[1,n]`
flip `dr`, if `c + dc` leaves `[1,m]` flip `dc`, count a change if
either flipped, then move.

**Cost.** Time `O(t · k)`, space `O(1)`.

```
t = 1000,  k = 10¹⁸
t · k = 10²¹ steps
Java does ~10⁸ simple ops/s  ⇒  ~10¹³ s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** ten sextillion steps against a one-second budget. This
is not a constant-factor problem; `k` is large enough that *any*
per-step loop is dead. The answer has to be a closed form.

A tempting half-fix — simulate only one period, `2·lcm(n-1,m-1)` steps
— is no better: with `n = 10⁹` and `m = 10⁹ - 1` that period is about
`2·10¹⁸` steps.

## 4. Optimal approach

Take the row axis alone, `n = 4`, so the period is `2(n-1) = 6`. Write
out the folded position for `k = 0..7`:

```
  k        0   1   2   3   4   5   6   7
  p=k%6    0   1   2   3   4   5   0   1
  row      1   2   3   4   3   2   1   2
                        ▲           ▲
                    bottom        top
                    (flip)        (flip)

  ┌───┐  row 1  ◄── p = 0        fold rule:
  │   │  row 2      p = 1          p ≤ n-1  →  row = 1 + p
  │   │  row 3      p = 2          p > n-1  →  row = 1 + (2(n-1) - p)
  └───┘  row 4  ◄── p = 3
```

**Read it as:** the sequence of rows is a triangle wave of period
`2(n-1)`; `p ≤ n-1` is the descending half, `p > n-1` the ascending
half mirrored back.

The border rows are `p = 0` and `p = n-1`, which are exactly the
`k` with `k mod (n-1) == 0`. That is the fact the counting rests on.

**The steps.**

1. Let `a = n - 1` and `b = m - 1` — the two half-periods.
2. `row = 1 + fold(k, a)` where `fold(k,s) = p` if `p ≤ s` else
   `2s - p`, with `p = k mod 2s`. Likewise `col = 1 + fold(k, b)`.
3. Row-border hits in `1..k`: `⌊k / a⌋`. Column-border hits: `⌊k / b⌋`.
4. Corner hits (both at once, counted once, so subtracted once):
   `⌊k / lcm(a,b)⌋`.
5. Answer `changes = ⌊k/a⌋ + ⌊k/b⌋ − ⌊k/lcm(a,b)⌋`.

```
changes = ⌊k/a⌋ + ⌊k/b⌋ − ⌊k / lcm(a,b)⌋
```

**Read it as:** count the steps that touch a horizontal wall, add the
steps that touch a vertical wall, then remove the double-counted corner
steps once.

- `a`, `b` — half-periods `n-1`, `m-1`
- `⌊ ⌋` — floor division
- `lcm` — least common multiple, computed as `a / gcd(a,b) · b`

**Invariant.** After `t` steps the ball's row is the fold of `t` modulo
`2a` and its column is the fold of `t` modulo `2b`; the two folds never
interact.

Sanity check on the big sample, `n = 42`, `m = 1337`, `k = 123456789`:
`a = 41`, `b = 1336`, `lcm = 54776`; `⌊k/41⌋ = 3011141`,
`⌊k/1336⌋ = 92407`, `⌊k/54776⌋ = 2253`, giving `3101295`. ✓

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            long n = io.nextLong();
            long m = io.nextLong();
            long k = io.nextLong();
            long a = n - 1, b = m - 1;   // half-periods
            long l = a / gcd(a, b) * b;  // lcm, fits in a long
            long row = 1 + fold(k, a);
            long col = 1 + fold(k, b);
            long turns = k / a + k / b - k / l;
            io.print(row); io.print(' ');
            io.print(col); io.print(' ');
            io.println(turns);
        }
        io.flush();
    }

    // reflect k onto [0,s]; the 1-D motion has period 2s
    static long fold(long k, long s) {
        long p = k % (2 * s);
        return p <= s ? p : 2 * s - p;
    }

    static long gcd(long x, long y) {
        while (y != 0) { long z = x % y; x = y; y = z; }
        return x;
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
            return (int) nextLong();
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o)   { sb.append(o); }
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
| Step-by-step simulation | `O(t·k)` | `O(1)` | `10²¹` ops — TLE |
| Simulate one period | `O(t·lcm)` | `O(1)` | `2·10¹⁸` ops — TLE |
| Fold + inclusion–exclusion | `O(t log n)` | `O(1)` | `~10⁴` ops — AC |

The `log n` is the Euclidean `gcd`; everything else is `O(1)`.

## 7. Gotchas

- **`k` is `10¹⁸`, so every variable on the path is `long`.** Read `k`
  with `nextLong`, not `nextInt` — the byte parser will silently wrap
  an `int` accumulator and hand you garbage rather than throw.
- **Compute the lcm as `a / g * b`, never `a * b / g`.** With
  `a = b = 10⁹ - 1` the product `a·b ≈ 10¹⁸` happens to fit, but the
  divide-first form is habit-forming and free.
- **A corner counts as one change, not two.** Dropping the
  `− ⌊k/lcm⌋` term passes the small samples (no corner is hit inside
  4 steps of a `3 × 4` grid) and fails the `42 1337 123456789` line by
  exactly 2253. That sample exists to catch this.
- **`n, m ≥ 2` is guaranteed**, so `a, b ≥ 1` and there is no
  divide-by-zero. Do not "harden" against `n = 1`; a 1-row grid has no
  diagonal motion and the fold would divide by zero.
- **`k = 0` must print `1 1 0`.** All three formulas already do, since
  `⌊0/x⌋ = 0` and `fold(0, s) = 0` — but check it, because an
  off-by-one that counts the start cell as a border hit breaks here.

## 8. Interview angle

- The interviewer is testing whether you **decompose a 2-D motion into
  two independent 1-D motions**. Say that sentence out loud early; it
  converts a scary geometry problem into two modular-arithmetic ones.
- The natural follow-up is "what if the ball started somewhere else,
  or moved up-left?" Answer: shift `k` by the phase offset of each
  axis — the fold is the same, only the starting `p` moves.
- The second follow-up is the corner: "how many times does it hit a
  corner in the first `k` steps?" You already computed it —
  `⌊k / lcm(a,b)⌋` — which is why the inclusion–exclusion is worth
  stating as its own quantity rather than inlining it.
- Transfers to LeetCode 858 *Mirror Reflection*, which is this exact
  unfolding argument on a square, and to any "reflect off the walls"
  billiard problem: unfold first, count multiples second.
