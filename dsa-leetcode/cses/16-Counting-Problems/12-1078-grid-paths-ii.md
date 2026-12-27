# 12. Grid Paths II

> **CSES 1078** · [Task page](https://cses.fi/problemset/task/1078)
> **Difficulty** ★★★★☆ · **Pattern** Binomial paths, first-obstacle DP
> **LeetCode cousin** Unique Paths II (63) — same story, tiny grid
> **Harness** BufferedReader is fine

---

## 1. The problem

Walk an `n × n` grid from `(1,1)` to `(n,n)` moving only **right** or
**down**, never stepping on any of `m` trap squares. Count the paths
modulo `10⁹ + 7`. Neither corner holds a trap and no square holds two.

**Input** — first line `n` and `m`. Each of the next `m` lines has `y`
and `x`: the **row** then the **column** of a trap.

**Output** — one integer, the number of safe paths mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| `m` | `1 ≤ m ≤ 1000` |
| `y`, `x` | `1 ≤ y, x ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
3 1          2
2 2
```

The trap sits in the middle of a `3 × 3` grid. Of the `C(4,2) = 6`
paths, the 4 that pass through the centre die, leaving the two that
hug an edge.

---

## 2. What is really being asked

**The grid is enormous and the obstacles are not.** `n` reaches `10⁶`,
so the grid holds `10¹²` squares — and there are at most 1000 traps.
Any cost that mentions `n²` is finished before it starts; the cost must
be driven by `m`.

**An unobstructed path count is a single binomial.** A path from
`(y₁,x₁)` to `(y₂,x₂)` is a word of `Δy` downs and `Δx` rights in some
order, so counting them is choosing positions:

```
paths((y₁,x₁) → (y₂,x₂)) = C(Δy + Δx, Δy),  Δy = y₂−y₁, Δx = x₂−x₁
```

**Read it as:** every path uses exactly `Δy + Δx` steps; pick which of
them are the downward ones and the path is determined.

- `Δy`, `Δx` — row and column distance; both must be `≥ 0` or the
  count is 0

**So the real question is how to subtract the bad paths.** Subtracting
"paths through trap `t`" for each `t` double-counts paths through two
traps. The clean fix is not a `2ᵐ` inclusion–exclusion — it is to
classify each bad path by the **first** trap it steps on. Those classes
are disjoint, so a single pass of subtraction is exact.

---

## 3. Brute force

**The honest first idea, and it is the LeetCode answer.** Fill the grid
with `dp[y][x] = dp[y−1][x] + dp[y][x−1]`, zeroing traps.

**Cost.** Time `O(n²)`, space `O(n)` with a rolling row.

```
n = 10⁶  ⇒  n² = 10¹² cells
Java does ~10⁸ simple ops/s  ⇒  ~10⁴ s ≈ 3 hours  ⇒  TLE
```

**Read it as:** the DP is correct and completely unusable — it pays for
every empty square, and `99.9999%` of the grid is empty.

**The other tempting idea is worse.** Inclusion–exclusion over
*subsets* of traps is `2¹⁰⁰⁰` terms. Ordering the traps instead of
subsetting them is the whole trick. The grid DP is still worth writing:
500 random grids with `n ≤ 12` and up to 10 traps were solved both ways
here, with no disagreement.

---

## 4. Optimal approach

**Classify every path by its first trap.**

```
 every path (1,1) → (n,n) is in exactly one class:

   ┌ hits no trap ........................ the answer we want
   │ first trap hit is t₁ ................ dp[1] · paths(t₁ → end)
   │ first trap hit is t₂ ................ dp[2] · paths(t₂ → end)
   └ …                                     …

 the classes are disjoint and cover everything, so

   answer = paths(start → end) − Σ dp[i] · paths(tᵢ → end)
```

**Read it as:** a bad path has a well-defined first bad square, so
grouping by that square partitions the bad paths — no path is
subtracted twice and none is missed.

- `dp[i]` — paths from the start to trap `i` touching **no** trap on
  the way, i.e. paths whose first trap is `i`

**`dp` obeys the same recurrence as the answer.** Count every path to
trap `i`, then remove those that hit an earlier trap first:

```
dp[i] = paths(start → tᵢ) − Σ  dp[j] · paths(tⱼ → tᵢ)
                             j<i
```

**Read it as:** total paths to `tᵢ`, minus, for each earlier trap `tⱼ`,
the paths that reach `tⱼ` cleanly and then wander on to `tᵢ` however
they like.

- `j < i` — in an order where any trap that can precede `tᵢ` on a path
  comes before it

**Sort by `(y, x)` lexicographically and that order is correct.** If a
path visits `tⱼ` before `tᵢ` then `yⱼ ≤ yᵢ` and `xⱼ ≤ xᵢ`, so `tⱼ` is
lexicographically earlier. Incomparable traps — one above-right of the
other — are harmless in either order, because `paths` returns 0 when a
coordinate goes backwards.

**Worked trace — the sample, `n = 3`, trap at `(2,2)`:**

```
    x=1   x=2   x=3
 y=1  S ──→ ·  ──→ ·
      │     │      │
 y=2  ·     ▓      ·          ▓ = trap
      │            │
 y=3  ·  ──→ ·  ──→ E

 paths(start → end) = C(2+2, 2) = 6
 dp[1] = paths(start → (2,2)) = C(1+1, 1) = 2
 paths((2,2) → end)           = C(1+1, 1) = 2
 answer = 6 − 2 · 2 = 2                          ✓
```

**Invariant.** When the loop reaches `i`, every `dp[j]` with `j < i`
already counts *clean* paths to `tⱼ`, so the subtraction removes each
bad path to `tᵢ` exactly once, charged to its own first trap. Cost: one
`O(m²)` double loop plus factorials to `2n`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] fact, invf;

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(new BufferedReader(
                new InputStreamReader(System.in)));
        in.nextToken(); int n = (int) in.nval;
        in.nextToken(); int m = (int) in.nval;
        long[] trap = new long[m];
        for (int i = 0; i < m; i++) {
            in.nextToken(); long y = (long) in.nval;
            in.nextToken(); long x = (long) in.nval;
            trap[i] = (y << 20) | x;       // sorts by row, then col
        }
        Arrays.sort(trap);
        buildFact(2 * n);
        long[] dp = new long[m];
        for (int i = 0; i < m; i++) {
            int yi = (int) (trap[i] >> 20);
            int xi = (int) (trap[i] & 0xFFFFF);
            long v = paths(1, 1, yi, xi);   // all paths to this trap
            for (int j = 0; j < i; j++) {
                int yj = (int) (trap[j] >> 20);
                int xj = (int) (trap[j] & 0xFFFFF);
                v -= dp[j] * paths(yj, xj, yi, xi) % MOD;
                if (v < 0) v += MOD;
            }
            dp[i] = v;                      // first trap hit is i
        }
        long ans = paths(1, 1, n, n);
        for (int i = 0; i < m; i++) {
            int yi = (int) (trap[i] >> 20);
            int xi = (int) (trap[i] & 0xFFFFF);
            ans -= dp[i] * paths(yi, xi, n, n) % MOD;
            if (ans < 0) ans += MOD;
        }
        System.out.println(ans);
    }

    static long paths(int y1, int x1, int y2, int x2) {
        if (y2 < y1 || x2 < x1) return 0;   // unreachable
        return comb(y2 - y1 + x2 - x1, y2 - y1);
    }

    static long comb(int n, int k) {
        if (k < 0 || k > n) return 0;
        return fact[n] * invf[k] % MOD * invf[n - k] % MOD;
    }

    static void buildFact(int n) {
        fact = new long[n + 1];
        invf = new long[n + 1];
        fact[0] = 1;
        for (int i = 1; i <= n; i++) fact[i] = fact[i-1] * i % MOD;
        invf[n] = power(fact[n], MOD - 2);          // Fermat
        for (int i = n; i > 0; i--) invf[i-1] = invf[i] * i % MOD;
    }

    static long power(long b, long e) {
        long r = 1; b %= MOD;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % MOD;
            b = b * b % MOD;
            e >>= 1;
        }
        return r;
    }
}
```

Traps are packed into one `long` and sorted as primitives — toolkit
trap 4, no `Comparator`, no boxing.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Grid DP | `O(n²)` | `O(n)` | 10¹² cells, TLE |
| Subset inclusion–exclusion | `O(2ᵐ)` | `O(m)` | 2¹⁰⁰⁰, absurd |
| First-trap DP | `O(n + m²)` | `O(n)` | 3·10⁶ ops, 0.13 s |

The `O(n)` space is the two factorial tables of length `2n + 1` —
about 32 MB of `long` at `n = 10⁶`, comfortably inside 512 MB.

---

## 7. Gotchas

- **Read `y` then `x`.** The input gives the row first. Swapping them
  still passes the square sample and fails everything asymmetric.
- **Factorials must reach `2n`, not `n`.** The longest path has
  `2(n−1)` steps, so `C(2n−2, n−1)` is needed. Sizing the table by `n`
  is an out-of-bounds crash on the very first full-diagonal query.
- **Sort by `(row, column)`, and keep the zero guard in `paths`.**
  The order guarantees no predecessor is missed; the `y2 < y1 ||
  x2 < x1` return of 0 is what stops incomparable traps contributing.
- **20 bits is exactly enough for the packing.** `10⁶ < 2²⁰ =
  1 048 576`. Shift by 20 and mask with `0xFFFFF`; a 16-bit shift
  silently corrupts the sort.
- **Subtract with the `+ MOD` fix inside both loops** — the running
  value dips negative constantly (toolkit §6).
- **`dp[j] * paths(...)` needs `% MOD` before subtracting**, not after
  the loop: 1000 unreduced products overflow `long`.

---

## 8. Interview angle

- **The probe is whether the input shape steers you.** `n = 10⁶`,
  `m = 1000` is a written instruction: the answer is polynomial in `m`
  and at most linear in `n`. Say that before proposing anything.
- **The expected follow-up is "why not inclusion–exclusion over
  traps?"** Because it is `2ᵐ`. The first-trap classification is the
  same idea made linear: order the bad events so each bad object is
  charged to exactly one of them. That reframing — *partition by the
  earliest violation* — shows up in counting Dyck paths, in reflection
  arguments and in "first failure" probability.
- **The harder follow-up generalises the obstacles** — rectangles
  instead of squares, or a length constraint. The path-as-binomial view
  keeps working; the obstacle DP generalises, the grid DP does not.
- **Transfers to** LeetCode 62/63 (Unique Paths, with and without
  obstacles) — the same problem at a size where the naive DP is the
  right answer, which is exactly the contrast worth being able to
  articulate.
