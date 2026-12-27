# 13. Counting Permutations

> **CSES 1075** · [Task page](https://cses.fi/problemset/task/1075)
> **Difficulty** ★★★★☆ · **Pattern** Inclusion–exclusion over glued runs
> **LeetCode cousin** K Inverse Pairs Array — LC 629
> **Harness** BufferedReader is fine (the input is one integer)

## 1. The problem

Call a permutation of `1 … n` **beautiful** when no two adjacent
*positions* hold values differing by exactly 1. Count the beautiful
permutations, modulo `10⁹ + 7`. Adjacency is about positions; the
forbidden relation is about values — `[1,3,5,2,4]` is beautiful,
`[1,3,4,2,5]` is not, because `3` and `4` sit side by side.

**Input.** One integer `n`.

**Output.** One integer — the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| Modulus | `10⁹ + 7` (prime) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5

Output:
14
```

Of the `120` permutations of `1 … 5`, exactly `14` survive — among them
`[2,4,1,3,5]` and `[3,1,4,2,5]`. Something like `[1,2,4,5,3]` dies
twice over: `1,2` and `4,5` are both adjacent consecutive pairs.

## 2. What is really being asked

**This is complement counting in a costume.** Building a beautiful
permutation directly is hopeless — no greedy rule, no clean recursion
on the array. But the *bad* set is highly structured: a permutation is
bad exactly when one of the `n − 1` value-pairs `(i, i+1)` lands side
by side.

**Name the events.** For `i = 1 … n − 1` let `Bᵢ` be the permutations
in which `i` and `i+1` are adjacent, in either order. The answer is
`n! − |B₁ ∪ … ∪ B_{n−1}|`, and a union of overlapping events is exactly
what **inclusion–exclusion** exists for.

**Why the intersections are easy.** Forcing `i` and `i+1` together is
not a soft constraint — it *fuses* them into one rigid item, and a
permutation of the fused items is still a permutation of `1 … n`. So
every intersection `|B_S|` is a factorial times a power of two.

**The one trap.** `|B_S|` does not depend only on `|S|`. It also
depends on how the chosen constraints clump — which is why the final
formula carries a second summation.

## 3. Brute force

Out loud in an interview: "generate all `n!` permutations, scan each
for an adjacent pair differing by 1, count the survivors."

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
n = 11 ⇒ 11!·11 ≈ 4·10⁸ ops ⇒ ~4 s      already TLE
n = 20 ⇒ 20!    ≈ 2·10¹⁸               heat death
```

The standard rescue is **bitmask DP**: `dp[S][last]` = ways to place the
value set `S` ending on `last`. That is `O(2ⁿ · n²)` time and `O(2ⁿ · n)`
memory, and it caps out near `n = 20`. The gap to `n = 1000` is not a
constant factor — the algorithm has to stop tracking *which* values are
used and start counting with a formula.

## 4. Optimal approach

### 4.1 The glue picture

Put `n − 1` **glue slots**, one between each pair of consecutive values.
Choosing a subset `S` of slots means "force these pairs adjacent". Take
`n = 5`, `S = {2, 3}` — glue 2–3 and glue 3–4:

```
values    1   2   3   4   5
slot        1   2   3   4       (n - 1 = 4 glue slots)
chosen      .   X   X   .       k = |S| = 2, one maximal run

        ┌───────────┐
blocks  │ 2 · 3 · 4 │  +  [1]  +  [5]
        └───────────┘
         2 readings: 234 or 432

items to arrange = 5 - 2 = 3  ⇒  3! · 2¹ = 12 permutations
```

**Two rules are encoded there.** Each glue merges two items, so `k`
glues leave `n − k` items → `(n − k)!` arrangements. And a **maximal
run** of consecutive chosen slots welds a whole chain into one block
that can be read forwards or backwards — `2` orientations **per run**,
not per glue. The run `{2,3}` gives `2`, not `4`.

So `|B_S| = (n − k)! · 2ʳ` where `r` is the number of maximal runs.

### 4.2 Counting subsets with `k` glues and `r` runs

This is the only combinatorial step:

```
slot    1   2   3   4   5   6      (n = 7, so 6 slots)
chosen  X   X   .   .   X   .      k = 3, r = 2
        └run┘           └r┘
```

- **Split `k` into `r` positive run lengths.** Compositions of `k` into
  `r` parts — **stars and bars**, `C(k − 1, r − 1)`.
- **Place the `r` runs.** After spending `k` slots, `n − 1 − k` free
  slots drop into `r + 1` gaps, and the `r − 1` internal gaps need at
  least one free slot so the runs stay maximal. Stars and bars again:
  `C(n − k, r)`.

### 4.3 The formula

```
        n-1              k
ans  =   Σ  (-1)^k (n-k)!  Σ  C(k-1, r-1) · C(n-k, r) · 2^r
        k=0             r=1
```

**Read it as:** add up every way to force `k` consecutive pairs
together, weight it by `(−1)ᵏ` so over-counted permutations cancel, and
split the `k` glues into `r` welded runs because each run — not each
glue — contributes a factor of two for its two readings.

- `k` — how many glues are forced; the `k = 0` term is plain `n!`, with
  the inner sum taken to be `1`
- `r` — how many maximal runs those glues form
- `C(a, b)` — binomial coefficient, `0` when `b > a`

**Worked trace, `n = 5`:**

```
k=0  +120 · 1                            =  120
k=1  - 24 · (C(0,0)C(4,1)2)     = -24·8  = -192
k=2  +  6 · (C(1,0)C(3,1)2
             + C(1,1)C(3,2)4)   = +6·18  = +108
k=3  -  2 · (C(2,0)C(2,1)2
             + C(2,1)C(2,2)4)   = -2·12  =  -24
k=4  +  1 · (C(3,0)C(1,1)2)     = +1·2   =   +2
                                           ------
                                              14   ✓
```

**Invariant.** After the sign-`k` term, each permutation with `m`
violated pairs has been counted `Σ_{j≤k} (−1)ʲ C(m, j)` times — which
telescopes to `1` for `m = 0` and to `0` for every `m ≥ 1` once
`k` reaches `m`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;
    static long[] fact, invf;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        build(n + 2);
        long[] pow2 = new long[n + 2];
        pow2[0] = 1;
        for (int i = 1; i <= n + 1; i++)
            pow2[i] = pow2[i - 1] * 2 % MOD;

        long ans = 0;
        for (int k = 0; k < n; k++) {
            long inner = 0;
            if (k == 0) {
                inner = 1;                 // empty glue set
            } else {
                // r = number of maximal runs of glued slots
                for (int r = 1; r <= k && r <= n - k; r++) {
                    long w = mul(c(k - 1, r - 1), c(n - k, r));
                    inner = add(inner, mul(w, pow2[r]));
                }
            }
            long term = mul(fact[n - k], inner);
            ans = ((k & 1) == 0) ? add(ans, term)
                                 : sub(ans, term);
        }
        System.out.println(ans);
    }

    // ---------- modular toolkit (00-Java-Toolkit.md §6) ----------
    static long add(long a, long b) { return (a + b) % MOD; }
    static long sub(long a, long b) { return (a - b + MOD) % MOD; }
    static long mul(long a, long b) { return a * b % MOD; }

    static long power(long b, long e, long m) {
        long r = 1; b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
    }

    static long inv(long a) { return power(a, MOD - 2, MOD); }

    static void build(int m) {
        fact = new long[m];
        invf = new long[m];
        fact[0] = 1;
        for (int i = 1; i < m; i++) fact[i] = fact[i - 1] * i % MOD;
        invf[m - 1] = inv(fact[m - 1]);
        for (int i = m - 1; i > 0; i--)
            invf[i - 1] = invf[i] * i % MOD;
    }

    static long c(int a, int b) {
        if (a < 0 || b < 0 || b > a) return 0;
        return fact[a] * invf[b] % MOD * invf[a - b] % MOD;
    }
}
```

**Verified.** `javac --release 11` clean; the official sample `5` prints
`14`. The formula was also checked against brute-force enumeration of
all `n!` permutations for `n = 1 … 9` — `1, 0, 0, 2, 14, 90, 646, 5242,
47622` — every value matched.

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 1000` |
|---|---|---|---|
| Enumerate permutations | `O(n! · n)` | `O(n)` | dies past `n ≈ 11` |
| Bitmask `dp[S][last]` | `O(2ⁿ · n²)` | `O(2ⁿ · n)` | `n ≤ 20` only |
| IE over runs | `O(n²)` | `O(n)` | `~5·10⁵` ops, ms |

## 7. Gotchas

- **The tempting wrong formula** is `Σ (−1)ᵏ C(n−1, k) (n−k)! 2ᵏ` — one
  factor of `2` per glue. It gives `24` for `n = 5`, not `14`, because a
  welded run of length `2` has two readings, not four. Answer too big?
  This is the bug.
- **Signed modulo.** Java's `%` keeps the dividend's sign: `(-3) % 7` is
  `-3`. Every subtraction goes through `sub`, which adds `MOD` first. A
  bare `ans -= term` ships a negative answer.
- **`n = 1` is `1`**, not `0` — a one-element permutation has no
  adjacent pair, and the `k = 0` term alone produces it. Do not
  special-case it.
- **`n = 2` and `n = 3` are genuinely `0`.** Correct output, not a
  crash — sanity-check against those before assuming the formula broke.
- **Binomial guard.** `c(a, b)` must return `0` for `b > a`, else
  `invf[a − b]` indexes negative; the `r ≤ n − k` loop bound is the same
  guard in a second place. Keep both, and build tables to `n + 2`.

## 8. Interview angle

- **The probe is "can you count the complement?"** This question tests
  whether you reach for inclusion–exclusion when direct construction
  stalls. Say "the bad events are the `n − 1` adjacent value-pairs"
  inside the first minute.
- **The follow-up is always the run subtlety** — "why `2ʳ` and not
  `2ᵏ`?" Answer with the `n = 5`, `S = {2,3}` picture: welding `2-3-4`
  leaves two readings, and the second glue adds no freedom.
- **The natural extension** is "forbid a difference of exactly `d`".
  The glue graph on values becomes `d` disjoint paths; run-counting is
  unchanged per path, and the paths combine by a convolution over
  `(k, r)`.
- **Transfers to** LC 629 (K Inverse Pairs) and LC 1866 (Rearrange
  Sticks) for counting permutations by structure, and to the whole
  derangement / surjection family whose answers are alternating sums
  over forced constraints.
