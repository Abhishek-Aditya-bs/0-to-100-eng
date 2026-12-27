# 02. Bouncing Ball Cycle

> **CSES 3216** · [Task page](https://cses.fi/problemset/task/3216)
> **Difficulty** ★★★★★ · **Pattern** Reflection period + lattice counting
> **LeetCode cousin** none — pure CP
> **Harness** BufferedReader is fine (FastIO used anyway)

One of the lowest-solve problems on CSES, and it earns it. The period
is a five-minute observation; the **distinct-cell count is a real
derivation** with no way to fake it.

## 1. The problem

Same ball as [01](01-3215-bouncing-ball-steps.md): it starts at `(1,1)`
of an `n × m` grid moving down-right and bounces off the borders. It
always returns to `(1,1)` eventually. Report how many steps that takes
and how many **distinct cells** it visits on the way.

**Input.** First line `t`; then `t` lines each with `n m`.

**Output.** Per test, two integers: the cycle length in steps, and the
number of distinct cells visited.

| Quantity | Range |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n`, `m` | `2 ≤ n, m ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input        Output
4            12 6
3 4          2 2
2 2          612 171
19 18        109552 28077
42 1337
```

In the `3 × 4` grid the ball needs 12 steps to return yet stands on
only 6 cells — it retraces one short diagonal track.

## 2. What is really being asked

**Two independent triangle waves, again.** As in problem 01, the row
is a wave of period `2a` with `a = n−1` and the column a wave of period
`2b` with `b = m−1`. The ball is back at `(1,1)` exactly when both
waves are back at phase 0, so the cycle is `lcm(2a,2b) = 2·lcm(a,b)`.

**The hard half is "distinct".** The ball revisits cells: in the
`3 × 4` sample, 12 steps but 6 cells, and `(2,2)` alone is stood on
four times. The answer is *not* the step count, *not* half of it, and
*not* guessable from the samples. You must characterise the set.

**Reframe as a lattice question.** Let `x = row − 1`, `y = col − 1`,
so `x ∈ [0,a]`, `y ∈ [0,b]`. The row at time `t` is the fold of `t` mod
`2a`, i.e. `t ≡ +x` **or** `t ≡ −x (mod 2a)`; same for the column. Cell
`(x,y)` is visited iff some `t` satisfies one congruence from each
pair, and CRT makes that solvable iff the two right-hand sides agree
modulo `gcd(2a,2b) = 2·gcd(a,b)`. "Trace a bouncing ball" has become
"count lattice points on a union of two congruence classes".

## 3. Brute force

Simulate one cycle, pushing every visited cell into a `HashSet`.

**Cost.** Time `O(t · lcm(a,b))`, space `O(cells)`.

```
n = 10⁹,  m = 10⁹ − 1   ⇒  gcd(a,b) = 1
cycle = 2·(10⁹−1)·(10⁹−2) ≈ 2·10¹⁸ steps
Java does ~10⁸ simple ops/s  ⇒  ~6·10⁸ years  ⇒  TLE
```

**Read it as:** one test alone is astronomical, and the `HashSet`
would want `~5·10¹⁷` entries — memory dies before the clock does.

**The plausible shortcut is wrong.** "Each cell is hit twice, so
`cells = steps/2`" matches `3 4 → 12, 6` and then dies on `2 2 → 2, 2`
and `19 18 → 612, 171`. Cells on the track are visited **1, 2 or 4**
times depending on where they sit relative to the folds, and that
pattern depends on `gcd(a,b)`. Count cells directly, not visits.

## 4. Optimal approach

Write `g = gcd(a,b)` and `M = 2g`. From §2, cell `(x,y)` is visited iff

```
x ≡ y (mod M)      or      x + y ≡ 0 (mod M)
```

**Read it as:** the visited cells are the lattice points of
`[0,a] × [0,b]` on the down-right diagonals spaced `M` apart, together
with those on the down-left anti-diagonals spaced `M` apart.

- `x`, `y` — zero-based row and column, `x = r−1`, `y = c−1`
- `M = 2·gcd(a,b)` — the diagonal spacing; the two families are the
  `+x` and `−x` branches of the fold

Left: `n=3, m=4` gives `M = 2`, so the rule collapses to "`x+y` even"
— a checkerboard. Right: `n=5, m=7` gives `M = 4` and the two diagonal
families finally separate. That second picture is the real structure.

```
  3 x 4   M = 2            5 x 7   M = 4
     1  2  3  4               1  2  3  4  5  6  7
  1  #  .  #  .            1  #  .  .  .  #  .  .
  2  .  #  .  #            2  .  #  .  #  .  #  .
  3  #  .  #  .            3  .  .  #  .  .  .  #
                           4  .  #  .  #  .  #  .
  12 steps, 6 cells        5  #  .  .  .  #  .  .
  track (1,1)(2,2)(3,3)
  (2,4)(1,3)(2,2)(3,1)...  24 steps, 12 cells
                           ╲ = x ≡ y    ╱ = x+y ≡ 0
```

**The steps.**

1. `a = n−1`, `b = m−1`, `g = gcd(a,b)`, `M = 2g`.
2. `steps = 2 · lcm(a,b) = 2 · (a/g) · b`.
3. `D` = lattice points with `x ≡ y (mod M)`.
4. `S` = lattice points with `x + y ≡ 0 (mod M)`.
5. `B` = points in both. `x ≡ y` and `x ≡ −y` force `2y ≡ 0 (mod 2g)`,
   i.e. `y` is a multiple of `g`. Writing `p = a/g`, `q = b/g`:

```
B = (⌊q/2⌋+1)(⌊p/2⌋+1) + ⌈q/2⌉·⌈p/2⌉
```

**Read it as:** walk `y` over the `q+1` multiples of `g` in `[0,b]`;
an even multiple forces `x ≡ 0 (mod 2g)`, an odd one forces
`x ≡ g (mod 2g)`, and each case's count reads straight off `p`.

6. `cells = D + S − B`.

**Counting `D` and `S` in `O(1)`.** For `S`, group by `s = x + y`. The
number of points on the line `x + y = s` inside `[0,a] × [0,b]` is a
trapezoid in `s`:

```
f(s) = min(a,s) − max(0, s−b) + 1
     = s+1        for  s ≤ min(a,b)
     = min(a,b)+1 for  min < s ≤ max
     = a+b−s+1    for  s > max(a,b)
```

**Read it as:** the anti-diagonals grow, plateau, then shrink, so
summing `f(M·j)` over `j = 0 .. ⌊(a+b)/M⌋` is three arithmetic series
— closed form. `D` is the same shape with `d = x − y` over `[−b, a]`.

**Invariant.** At every step the row is the fold of `t` mod `2a` and
the column the fold of `t` mod `2b`; the visited set is therefore
exactly the CRT-compatible pairs, whatever order the walk takes.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long t = io.nextLong();
        while (t-- > 0) {
            long n = io.nextLong();
            long m = io.nextLong();
            long a = n - 1, b = m - 1;
            long g = gcd(a, b);
            long steps = 2 * (a / g * b);   // 2 * lcm(a,b)
            long mod = 2 * g;
            long p = a / g, q = b / g;
            long both = (q / 2 + 1) * (p / 2 + 1)
                      + ((q + 1) / 2) * ((p + 1) / 2);
            long cells = diag(a, b, mod)
                       + anti(a, b, mod) - both;
            io.print(steps); io.print(' ');
            io.println(cells);
        }
        io.flush();
    }

    // points of [0,a]x[0,b] with (x - y) % mod == 0
    static long diag(long a, long b, long mod) {
        long lo = Math.min(a, b), hi = Math.max(a, b);
        long j = lo / mod;
        long r = (lo + 1) * (j + 1) - mod * (j * (j + 1) / 2);
        long k1 = (hi - lo) / mod, k2 = hi / mod;
        r += (lo + 1) * k1;                 // full-width band
        if (k2 > k1) {                      // shrinking band
            long c = k2 - k1;
            r += (hi + 1) * c - mod * ((k1 + 1 + k2) * c / 2);
        }
        return r;
    }

    // points of [0,a]x[0,b] with (x + y) % mod == 0
    static long anti(long a, long b, long mod) {
        long lo = Math.min(a, b), hi = Math.max(a, b);
        long jm = (a + b) / mod;             // largest index
        long j1 = Math.min(jm, lo / mod);    // growing band
        long r = (j1 + 1) + mod * (j1 * (j1 + 1) / 2);
        long j2 = Math.min(jm, hi / mod);    // plateau
        if (j2 > j1) r += (lo + 1) * (j2 - j1);
        long c = jm - j2;                    // shrinking band
        if (c > 0) {
            r += (a + b + 1) * c
               - mod * ((j2 + 1 + jm) * c / 2);
        }
        return r;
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
| Simulate + `HashSet` | `O(t·lcm)` | `O(cells)` | `2·10¹⁸` — TLE + MLE |
| Per-diagonal loop | `O(t·(a+b)/M)` | `O(1)` | `10⁹`/test — TLE |
| Closed-form counting | `O(t log n)` | `O(1)` | `~10⁴` ops — AC |

The middle row is the trap: with the congruence in hand it is tempting
to just loop over diagonals — `10⁹` iterations per test, 1000 tests.

## 7. Gotchas

- **`steps` reaches `≈ 2·10¹⁸`.** It fits a `long` (`9.2·10¹⁸`), but
  an `int` anywhere on the path wraps silently — read `n, m` as `long`.
- **Compute `lcm` as `a / g * b`, then double.** `2 * a * b / g`
  overflows before the divide when `a = b ≈ 10⁹`.
- **`⌈p/2⌉` in Java is `(p + 1) / 2`, not `p / 2 + 1`.** They differ on
  even `p`, and that one character is the gap between `28077` and a
  wrong answer on the `42 1337` line.
- **Divide before multiplying in the series sums.**
  `mod * (j * (j+1) / 2)` is safe; `mod * j * (j+1) / 2` is not, since
  `j` reaches `5·10⁸`. `cells` itself reaches `~5·10¹⁷`.
- **Check `n = m` by hand.** Then `g = a`, `mod = 2a`, only the main
  diagonal and anti-diagonal survive, and the answer is `cells = n`.
  That case has `p = q = 1`, which exercises both `⌈·⌉` branches.

## 8. Interview angle

- Nobody asks this cold. What they *do* ask is the first half: "a ball
  bounces in a box — when does it return to the start?" Answer: the
  `lcm` of the two unfolded periods. The signal is being able to say
  **why** unfolding is legal — a reflection is a relabelling of the
  line, not a different motion.
- The separating follow-up is the second half: "and how many squares
  does it touch?" Do not guess. Say: *a fold means `t ≡ ±x (mod 2a)`,
  so the visited set is `x ≡ ±y` modulo `2·gcd(a,b)` by CRT.* Then
  count.
- **Name the reusable primitive:** "count lattice points of a rectangle
  on an arithmetic progression of diagonals". The trapezoid `f(s)`
  recurs in tiling counts and every `gcd`-flavoured grid problem, and
  is worth more than this specific answer.
