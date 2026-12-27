# 21. Two Array Average

> **CSES 3361** · [Task page](https://cses.fi/problemset/task/3361)
> **Difficulty** ★★★☆☆ · **Pattern** Binary search on the answer, λ-shift
> **LeetCode cousin** Maximum Average Subarray II (644)
> **Harness** FastIO required

---

## 1. The problem

Two arrays `a` and `b`, both of length `n`. Choose a **non-empty
prefix of each** — say the first `i` of `a` and the first `j` of `b` —
and pool all `i + j` numbers together. Maximise the average of the
pool. Print the two prefix sizes.

**Input** — line 1: `n`. Line 2: `a₁ … aₙ`. Line 3: `b₁ … bₙ`.

**Output** — two integers `i` and `j`. The judge scores the *average*
your pair produces and accepts an absolute or relative error of
`10⁻⁶`, so any pair that is optimal is accepted.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `aᵢ`, `bᵢ` | `1 ≤ aᵢ, bᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                 Output
4                     3 1
1 5 5 2
3 1 3 1
```

Prefixes `[1,5,5]` and `[3]` pool to `1+5+5+3 = 14` over `4` numbers,
average `3.5`. Nothing beats it: `(3,3)` gives `18/6 = 3`, `(4,1)`
gives `16/5 = 3.2`, `(2,1)` gives `9/3 = 3`.

---

## 2. What is really being asked

**Classification first.** This is **binary search on the answer**, the
technique from *Factory Machines* and *Array Division* in
[02 — Sorting and Searching](../02-Sorting-and-Searching/). It looks
like a two-pointer or a greedy and it is neither. The specific flavour
is **fractional programming**: maximising a ratio by turning it into a
family of yes/no questions about a difference.

**What blocks the obvious attack.** Write `PA[i]` and `PB[j]` for the
prefix sums. You want

```
 maximise  ( PA[i] + PB[j] ) / ( i + j )
```

The numerator separates cleanly into an `a` part and a `b` part. The
**denominator does not** — `i` and `j` sit in the same fraction, so
your choice on one array changes what is best on the other. That
coupling is the entire difficulty.

**The λ-shift breaks the coupling.** Instead of asking "what is the
maximum?", ask "**can the maximum reach `λ`?**". That question is an
inequality, and an inequality can be rearranged:

```
 ( PA[i] + PB[j] ) / (i + j)  ≥  λ
   ⇔  PA[i] + PB[j]  ≥  λ·i + λ·j
   ⇔  ( PA[i] − λ·i ) + ( PB[j] − λ·j )  ≥  0
```

**Read it as:** multiply out the denominator and each array gets its
own independent term. Now maximise each term separately in `O(n)` and
add them.

- `λ` (lambda) — the candidate average being tested

**And the question is monotone.** If the pool can reach `λ`, it can
reach anything smaller. So bisect on `λ`. This is the same device that
powers problems 19 and 20 in this folder — "sum minus λ times count"
is the universal way to make an average behave like a sum.

---

## 3. Brute force

**The honest first idea.** Precompute both prefix-sum arrays, then try
all `n²` pairs with `O(1)` work each.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 10⁵  ⇒  n² = 10¹⁰ pairs
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**The greedy that looks obviously right, and is wrong.** "Pick the
prefix of `a` with the best average, pick the prefix of `b` with the
best average, done." It even works on the sample: `a`'s best prefix
ratio is `11/3 ≈ 3.67` at `i = 3`, `b`'s is `3/1 = 3` at `j = 1`, and
`(3, 1)` is the answer. Now run it on ten elements:

```
 a = 1 1 1 1 1 1 1 1 1 1     every prefix has average 1 ⇒ i = 1
 b = 5 4 4 4 4 4 4 4 4 4     ratios 5, 4.5, 4.33, … ⇒ j = 1

 greedy pair (1,1) : (1 + 5) / 2        = 3.000
 true best  (1,10) : (1 + 41) / 11      = 3.818   ◀
```

**Read it as:** `b`'s later elements have ratio `4`, which is worse
than `b`'s own best of `5` but far better than the `1` that `a` drags
in — so they are worth taking. The best prefix of `b` depends on what
`a` contributed, which is exactly the coupling the greedy ignores.
Any solution that scores the two arrays independently dies here.

---

## 4. Optimal approach

Plot each array as points `(i, PA[i])`. Maximising `PA[i] − λ·i` means
sliding a line of slope `λ` down from infinity until it first touches
a point — the touched point has the largest intercept.

```
 PA[i] ▲
  13   │                        ● (4,13)
  11   │                 ● (3,11)        ╲  line of slope λ
       │                                  ╲
   6   │          ● (2,6)                  ╲
       │                                    ╲
   1   │   ● (1,1)
       └────┬─────┬─────┬─────┬──────────────▶ i
            1     2     3     4

 λ = 3.5  ⇒  intercepts PA[i] − 3.5·i = −2.5, −1.0, +0.5, −1.0
             the winner is i = 3 with +0.5
```

Do the same for `b`, add the two best intercepts, and the sign of the
total answers "is the maximum average at least `λ`?". Bisect on `λ`:

| `λ` | best of a | best of b | total | verdict |
|---|---|---|---|---|
| 3.0 | `+2.0` (i=3) | `0.0` (j=1) | `+2.0` | reachable |
| 3.5 | `+0.5` (i=3) | `−0.5` (j=1) | `0.0` | reachable |
| 3.6 | `+0.2` (i=3) | `−0.6` (j=1) | `−0.4` | too greedy |

The boundary sits at exactly `3.5`, and the argmaxes there are `i = 3`
and `j = 1` — which is the answer pair. Note that the *pair* falls out
of the search for free; you never enumerate pairs.

**The algorithm in four steps.**

1. Build `PA` and `PB` as `long` prefix sums.
2. Bisect `λ` on `[0, 2·10⁹]` for `60` rounds. Each round scans both
   arrays once computing `max(P[k] − λ·k)` over `k = 1 … n`.
3. If the two maxima sum to `≥ 0`, the average `λ` is reachable, so
   move the lower bound up; otherwise move the upper bound down.
4. At the surviving lower bound, rescan for the two argmaxes and print
   them.

**Invariant.** `lo` is always a reachable average and `hi` is always
unreachable, so the true optimum is pinned inside `[lo, hi]`, and the
interval halves every round.

**Why the final pair is safe.** `lo` is reachable, so the pair found
at `lo` has a true average of at least `lo`, and `lo` is within
`(2·10⁹)/2⁶⁰ ≈ 2·10⁻⁹` of the optimum — a thousand times tighter than
the `10⁻⁶` the judge allows.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static long[] pa, pb;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        pa = new long[n + 1];
        pb = new long[n + 1];
        for (int i = 1; i <= n; i++)
            pa[i] = pa[i - 1] + io.nextInt();
        for (int i = 1; i <= n; i++)
            pb[i] = pb[i - 1] + io.nextInt();

        double lo = 0, hi = 2e9;           // 2e9 > any average
        for (int it = 0; it < 60; it++) {
            double mid = 0.5 * (lo + hi);
            if (best(pa, mid) + best(pb, mid) >= 0) lo = mid;
            else hi = mid;
        }
        System.out.println(arg(pa, lo) + " " + arg(pb, lo));
    }

    // max over non-empty prefixes of  P[k] - lam*k
    static double best(long[] p, double lam) {
        double b = -Double.MAX_VALUE;
        for (int i = 1; i <= n; i++) {
            double v = p[i] - lam * i;
            if (v > b) b = v;
        }
        return b;
    }

    static int arg(long[] p, double lam) {
        double b = -Double.MAX_VALUE;
        int k = 1;
        for (int i = 1; i <= n; i++) {
            double v = p[i] - lam * i;
            if (v > b) { b = v; k = i; }
        }
        return k;
    }

    // ------ input half of 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

`60 × 2 × 10⁵ = 1.2·10⁷` double operations, measured at ~120 ms on the
maximum input.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pairs | `O(n²)` | `O(n)` | ~100 s, TLE |
| Greedy per array | `O(n)` | `O(n)` | fast and **wrong** |
| Bisect on λ | `O(n log(V/ε))` | `O(n)` | ~120 ms, AC |
| Convex hulls | `O(n)` | `O(n)` | AC, exact, fiddly |

The last row is the exact alternative: the argmax of `P[k] − λ·k` is
always a vertex of the **upper convex hull** of the points `(k, P[k])`,
and the ratio `y/x` is unimodal along a concave chain. Build both
hulls, merge their edge slopes, and ternary-search. Same answer, no
floating point, roughly triple the code.

---

## 7. Gotchas

- **Prefix sums must be `long`.** `10⁵ × 10⁹ = 10¹⁴`, five orders past
  `int`. Trap 3 in 00-Java-Toolkit.md.
- **Prefixes are non-empty.** Loop `k` from `1`, not `0`. Starting at
  `0` lets the search pick an empty prefix, whose `P[0] − λ·0 = 0` is
  often the best intercept, and you print `0` for one array.
- **Set `hi` above every possible average.** Values reach `10⁹`, so the
  average can too; `hi = 1e9` can leave `lo` stuck below a true
  optimum of exactly `10⁹`. Use `2e9`.
- **Keep the argmax scan at the final `lo`, not at `hi`.** `hi` is the
  unreachable side; its argmax pair can have an average below `lo`.
- **The greedy from §3 passes the sample.** If you only test the given
  example you will ship it. Test `a = 1 1 1 …`, `b = 5 4 4 …`.
- **Precision is not the risk people fear.** Prefix sums near `10¹⁴`
  lose about `0.016` of absolute resolution in `double`, but that is
  divided by a count of up to `2·10⁵` before it reaches the average —
  about `10⁻⁷`, inside the judge's `10⁻⁶`.

---

## 8. Interview angle

- The moment that matters is naming the coupling: "the numerator
  separates but the denominator does not." Everything after that is
  the standard `sum − λ·count` rewrite, and interviewers recognise it
  instantly as fractional programming.
- **Expected follow-up:** "how many iterations, and why is that
  enough?" Answer with the arithmetic, not a shrug: range `2·10⁹`,
  halved `60` times, is `2·10⁻⁹`, and the judge grants `10⁻⁶`.
- **Second follow-up:** "do it without floating point." That is the
  convex-hull row in §6 — the argmax of a linear objective over points
  lives on the hull. Mentioning it signals you know binary search on a
  real is a *choice*, not the only route.
- **Transfers to:** LeetCode 644 (Maximum Average Subarray II), 1631
  (Path With Minimum Effort), 410 (Split Array Largest Sum) — the
  whole "binary search the answer, verify in linear time" family.
