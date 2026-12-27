# 26. Sum of Four Squares

> **CSES 3355** · [Task page](https://cses.fi/problemset/task/3355)
> **Difficulty** ★★★★☆ · **Pattern** Two-square lookup table
> **LeetCode cousin** Perfect Squares (LC 279), but constructive
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

For each of `t` test cases you are given a non-negative integer `n`.
Print any four non-negative integers `a, b, c, d` with
`n = a² + b² + c² + d²`. Lagrange guarantees such a quadruple exists.

**Input.** Line 1: `t`. Then `t` lines, one `n` each.

**Output.** One line per test case: four integers.

| Quantity | Range |
|---|---|
| `t` (test cases) | `1 ≤ t ≤ 1000` |
| `n` | `0 ≤ n ≤ 10⁷` |
| Σ `n` over all tests | `≤ 10⁷` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
3
5
30
322266

Output:
2 1 0 0
1 2 3 4
314 159 265 358
```

`4+1 = 5`; `1+4+9+16 = 30`; `314² + 159² + 265² + 358² = 322266`. The
last line is the digits of π, which tells you something important: this
task has a **special judge** and any correct quadruple scores.

## 2. What is really being asked

**Three classical theorems, stacked.** Each one shrinks the search.

```
Lagrange (1770)  every n ≥ 0 is a sum of FOUR squares
Legendre         n is a sum of THREE squares
                 ⇔ n is NOT of the form 4^k · (8m + 7)
Fermat / Euler   n is a sum of TWO squares
                 ⇔ every prime p ≡ 3 (mod 4) divides n
                   to an even power
```

**Read it as:** four always works, three works unless `n` has that one
forbidden shape, and two is rare and has a clean factorisation test.

- `4^k · (8m + 7)` — e.g. `7, 15, 23, 28 (= 4·7), 112 (= 16·7)`
- `p ≡ 3 (mod 4)` — the primes `3, 7, 11, 19, 23, …`

**Why this is a lookup problem, not a factorisation problem.** Fix the
first two squares `a` and `b`. What is left, `s = n − a² − b²`, only
needs to be a sum of **two** squares — and "is `s` a sum of two squares,
and which two" is a question you can answer for *every* `s ≤ 10⁷` at
once, by simply enumerating all pairs `(c, d)` with `c² + d² ≤ 10⁷` and
writing the answer into an array.

**The constraint "Σ n ≤ 10⁷" is the whole design brief.** It says: an
`O(n)` routine per test case is affordable, because the total is capped.
It also caps `max n` at `10⁷`, so one shared table of that size serves
every query.

## 3. Brute force

**The honest first idea.** Loop `a`, `b`, `c` each up to `√n ≈ 3163`
and check that the leftover is a perfect square. Only three loops are
free — the fourth value is forced.

**Cost.** Time `O(n^1.5)` per test, space `O(1)`.

```
(√n)³ = 3163³ ≈ 3.2 × 10¹⁰ triples for ONE test
Java does ~10⁸ simple ops/s  ⇒  ~320 s  ⇒  TLE
```

**The obvious repair, and why it is still not enough.** Loop `a` and `b`
(that is `(π/8)·n ≈ 4·10⁶` pairs at `n = 10⁷`), then test whether the
remainder `s` is a sum of two squares by looping `c` up to `√s` and
checking `s − c²` for squareness.

```
pairs × inner sqrt scan = 4·10⁶ × 3163 ≈ 1.2 × 10¹⁰  ⇒  TLE
```

The third loop is the problem. It re-derives, from scratch and for every
`(a, b)`, a fact about `s` that does not depend on `a` or `b` at all.
That is the signal to precompute.

## 4. Optimal approach

**Step 1 — build the two-square table once.** Walk every pair `(c, d)`
with `0 ≤ c ≤ d` and `c² + d² ≤ maxN`, and record `c` at that index.

```
c=0: 0,1,4,9,16,25,...      (0²+d²)
c=1: 1,2,5,10,17,26,...     (1²+d²)
c=2: 8,13,20,29,...         d starts at c, so no duplicates
c=3: 18,25,34,...

rep[ 0]=0   rep[ 5]=1   rep[13]=2   rep[25]=3  (3²+4², last write
rep[ 1]=0   rep[ 8]=2   rep[18]=3               beats 0²+5²)
rep[ 3]=-1  (3 is not a sum of two squares at all)
```

Storing only `c` is enough: `d = √(s − c²)` recovers the partner, and
`c ≤ 3163` fits a `short`, so the table is `2 · 10⁷` bytes = **20 MB**.

```
pairs with c ≤ d and c² + d² ≤ N  ≈  (π/8)·N
                                  =  3.9 × 10⁶ at N = 10⁷
```

**Read it as:** the lattice points under a quarter-circle of radius `√N`
number `(π/4)·N`; halving for `c ≤ d` gives `(π/8)·N`. One pass, four
million writes, about seven milliseconds.

- `rep[s] = -1` — sentinel for "`s` is not a sum of two squares";
  `rep[s] = 0` is a *valid* answer (`s = 0² + d²`), so `-1` it is

**Step 2 — per query, scan `(a, b)` and stop at the first hit.**

```
n = 30

a=0 ┐  b=0 → s=30, rep[30] = -1   (30 = 2·3·5, the 3 is odd-power)
    │  b=1 → s=29, rep[29] =  2   ✓  29 = 2² + 5²
    ┘        ⇒  30 = 0² + 1² + 2² + 5²
```

Sanity: `0 + 1 + 4 + 25 = 30`. ✓ A different, equally valid answer from
the sample's `1 2 3 4`.

**Step 3 — why the scan usually stops immediately.** Two facts:

1. Legendre says `a = 0` already succeeds whenever `n` is a sum of three
   squares — every `n` outside a density-`1/6` set.
2. Landau-Ramanujan: sums of two squares up to `N` have density
   `≈ 0.7642 / √(ln N)` ≈ **0.19** at `N = 10⁷`. One in five values of
   `s` is a hit, so the expected probe count is about five.

```
measured over ALL n in [0, 10⁷]:
  average probes   ≈ 400
  worst n          = 7 340 032 = 4¹⁰ · 7   ⇒  1 248 308 probes
```

The worst case is a `4^k(8m+7)` number whose neighbours `n−1, n−4, n−9,
…` are *also* `4^k(8m+7)` — so no small `a` rescues it. Even that costs
about ten milliseconds, and since probes are `O(n)` in the limit, the
total over all queries is `O(Σ n) = O(10⁷)`.

**Step 4 — the total budget.**

```
table build   ≈ (π/8) · 10⁷  =  3.9 × 10⁶  writes
all searches  ≤ (π/8) · Σn   =  3.9 × 10⁶  probes
memory        =  2 bytes × 10⁷ = 20 MB      (limit 512 MB)
```

Measured: **~60 ms** for the worst single query, **~70 ms** for a
thousand adversarial ones. Both are array scans, so the `~10⁸ ops/s`
row of the 00-Java-Toolkit.md §5 budget is the right one to cost
against — not the boxed-collection row.

**Invariant.** After the build loop, `rep[s] ≥ 0` if and only if `s` is
a sum of two squares, and when it is, `rep[s]` is a valid smaller
member of such a pair.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        int[] q = new int[t];
        int max = 0;
        for (int i = 0; i < t; i++) {
            q[i] = io.nextInt();
            if (q[i] > max) max = q[i];
        }

        // rep[s] = some c with s = c*c + d*d and d >= c, else -1
        short[] rep = new short[max + 1];
        Arrays.fill(rep, (short) -1);
        for (int c = 0; c * c <= max; c++) {
            int cc = c * c;
            for (int d = c; cc + d * d <= max; d++)
                rep[cc + d * d] = (short) c;
        }

        for (int i = 0; i < t; i++) {
            int n = q[i];
            search:
            for (int a = 0; a * a <= n; a++) {
                int r = n - a * a;
                for (int b = a; b * b <= r; b++) {
                    int s = r - b * b;
                    int c = rep[s];
                    if (c >= 0) {                 // s = c*c + d*d
                        int d = (int) Math.round(
                                Math.sqrt(s - (double) c * c));
                        io.println(a + " " + b + " " + c + " " + d);
                        break search;
                    }
                }
            }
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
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
| Three nested loops | `O(n^1.5)` | `O(1)` | `3·10¹⁰` — TLE |
| Two loops + sqrt scan | `O(n^1.5)` | `O(1)` | `1.2·10¹⁰` — TLE |
| Table + `(a,b)` scan | `O(N + Σn)` | `O(N)` | `8·10⁶` ops, ~70 ms |

## 7. Gotchas

- **`rep[s] = 0` is a real answer, not "absent".** `s = 0² + d²` gives
  `c = 0`. Initialise the table to `-1`, never to `0`, or every perfect
  square silently becomes "not representable".
- **`short`, not `int`.** `int[10⁷]` is 40 MB and doubles the traffic on
  a memory-bound scan; `c ≤ 3163` fits a `short` twice over. Size the
  table to `max n` after reading all queries, not to `10⁷` blindly.
- **Recover `d` with `Math.round`, not a cast.** `(int) Math.sqrt(x)`
  can land on `d − 1` when the double lands a hair under the integer.
  `Math.round` on an exact square is safe up to `2⁵³`.
- **`n = 0` must print `0 0 0 0`.** The lower bound is zero, not one;
  a loop written `for (a = 1; ...)` silently prints nothing for it.
- **Any valid quadruple is accepted, in any order.** Do not waste effort
  matching the sample's exact numbers — `0 1 2 5` and `1 2 3 4` both
  score on `n = 30`.

## 8. Interview angle

- The probe is **"which theorem are you leaning on, and where?"** Name
  Lagrange for existence, Legendre's `4^k(8m+7)` for why the first
  square is usually zero, and Fermat's two-square criterion for what the
  table encodes. Naming them is the difference between "I precomputed
  something" and "I know why four is the right number".
- The follow-up is **"now `n ≤ 10¹⁸`"** — the table dies and you switch
  to the randomised Rabin-Shallit algorithm: strip `4^k`, pick random
  `a, b` until `n − a² − b²` is a prime `≡ 1 (mod 4)`, then solve that
  prime with Cornacchia's algorithm. Expected `O(log² n)` after
  factoring. Knowing the *name* is enough here.
- A cheaper follow-up is **"minimum number of squares"** — LC 279, where
  the answer is 1/2/3/4 decided by exactly the theorems above instead of
  the classic `O(n √n)` DP.
- The transferable instinct: **when an inner loop recomputes a fact
  independent of the outer loops, hoist it into a table.** Same move as
  memoising a pure function in a service; the algebra just makes the win
  four orders of magnitude.
