# 10. Next Prime

> **CSES 3396** · [Task page](https://cses.fi/problemset/task/3396)
> **Difficulty** ★★★★☆ · **Pattern** Miller-Rabin + upward scan
> **LeetCode cousin** Count Primes — LC 204 (the sieve cousin)
> **Harness** BufferedReader is fine

## 1. The problem

For each query integer `n`, print the smallest prime **strictly
greater** than `n`. There are up to 20 queries and `n` reaches `10¹²`,
which is far past any sieve you can build.

**Input.** First line: `t`. Then `t` lines, one integer `n` each.
**Output.** For each test, the next prime after `n`, one per line.

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 20` |
| `n` | `1 ≤ n ≤ 10¹²` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5
1
2
3
42
1337

Output:
2
3
5
43
1361
```

Note `n = 2` answers `3`, not `2` — "next" means strictly larger, so
a prime input never answers itself. And `1337 = 7 · 191`, with `1361`
the first prime above it.

## 2. What is really being asked

**Two questions hide in one:** how far do I walk, and how do I test
one number? They have very different costs, and conflating them is
what sinks the first attempt.

**The walk is free.** Prime gaps near `10¹²` are tiny — the largest
gap below `10¹²` is `540`, the average is `ln(10¹²) ≈ 27.6`. Scanning
up from `n + 1` costs a few hundred tests at worst.

**The test is the whole problem.** `√(10¹²) = 10⁶`, so trial division
is a million operations *per candidate*. You need a primality test
that never looks for a factor — one costing `O(log n)` multiplies.
That is Miller-Rabin.

## 3. Brute force

**The honest first idea.** Walk `c = n+1, n+2, …`; for each, trial
divide by `2` and then odd `d` up to `√c`; stop at the first survivor.

**Cost.** Time `O(gap · √n)` worst case, space `O(1)`.

```
√(10¹²) = 10⁶ divisions for the prime itself
plus every candidate whose smallest factor is large
worst gap 540  ⇒  ~5·10⁶ – 2·10⁷ divisions per query
× 20 queries   ⇒  10⁸ – 4·10⁸ divisions  ⇒  1–4 s
```

**This is the dangerous kind of brute force: it almost works.** Most
composites die on their first few divisors, so a casual test on
`n = 42` looks instant. The adversarial input is 20 queries sitting
just below large primes, where each pays the full `10⁶` scan plus its
semiprime neighbours. It TLEs only on the tests that matter.

## 4. Optimal approach

**Step 1 — Fermat, and why it is not enough.** Fermat's little
theorem says: if `p` is prime and `p ∤ a`, then

```
a^(p−1) ≡ 1  (mod p)
```

**Read it as:** raising any non-multiple of a prime `p` to the power
`p−1` lands back on `1`. The contrapositive is a test: if
`a^(n−1) ≢ 1 (mod n)`, then `n` is definitely composite.

The converse is false. `561 = 3 · 11 · 17` satisfies
`2⁵⁶⁰ ≡ 1 (mod 561)` while being composite — a **Carmichael number**,
and there are infinitely many. Fermat alone is unsafe.

**Step 2 — the theorem Miller-Rabin adds.** If `p` is an odd prime,
the only square roots of `1` mod `p` are `+1` and `−1` — because
`x² ≡ 1` means `p | (x−1)(x+1)`, and a prime dividing a product must
divide a factor. So write

```
n − 1 = 2ˢ · d        with d odd
```

and compute `a^d`, then square it `s` times to reach `a^(n−1)`. For a
prime that chain must either start at `1` or hit `−1` on the way. If
it reaches `1` **without** passing through `−1`, you have caught a
square root of `1` that is neither `±1` — proof `n` is composite.

- `s` — how many factors of 2 sit in `n − 1`; `d` — the odd remainder
- `−1` means the residue `n − 1`

**Worked numeric example — `n = 561`, base `a = 2`.**
`560 = 2⁴ · 35`, so `s = 4`, `d = 35`.

```
┌──────────────┬───────────┬───────────────────────────┐
│ step         │ value     │ verdict                   │
├──────────────┼───────────┼───────────────────────────┤
│ 2^35  mod n  │ 263       │ not 1, not 560 → keep on  │
│ square → 2^70│ 166       │ not 560                   │
│ square →2^140│  67       │ not 560                   │
│ square →2^280│   1       │ reached 1 from 67!        │
└──────────────┴───────────┴───────────────────────────┘
```

`67² = 4489 = 8 · 561 + 1`, so `67` is a square root of `1` mod `561`
and `67 ≢ ±1`. Impossible for a prime → `561` is composite. Fermat
saw `2⁵⁶⁰ ≡ 1` and shrugged; Miller-Rabin saw *how* it got there.

**Step 3 — making it deterministic.** Miller-Rabin is normally
randomised, but for bounded `n` there are known exact base sets:

```
n < 3 215 031 751          bases {2, 3, 5, 7}
n < 3 474 749 660 383      bases {2, 3, 5, 7, 11, 13}
```

Candidates stay under `10¹² + 600`, well inside the second row, so
**six fixed bases give a proof, not a probability**.

**Step 4 — the multiplication problem.** `00-Java-Toolkit.md` §6 says
`mul(a,b) = a*b % MOD` is safe because `MOD < 10⁹` and the product
fits a `long`. Here the modulus is `10¹²`, so `a · b` reaches `10²⁴`
and overflows. Split `a` at 21 bits instead:

```
a = hi·2²¹ + lo,  hi < 2²⁰, lo < 2²¹
a·b mod m = ((hi·b mod m)·2²¹ + lo·b mod m) mod m
```

**Read it as:** do the big multiply in two halves that each stay under
`2⁶²`. Valid while `m < 2⁴¹ ≈ 2.2·10¹²`, which covers this problem
with room to spare.

**Invariant.** After each round, `c` is the smallest integer `> n`
that has survived every witness tried so far; once all six bases pass,
`c` is prime by the deterministic bound.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    // deterministic for every n < 3.47 * 10^12
    static final int[] BASES = {2, 3, 5, 7, 11, 13};
    static final int[] SMALL =
            {2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37};

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int t = Integer.parseInt(br.readLine().trim());
        StringBuilder sb = new StringBuilder();
        while (t-- > 0) {
            long n = Long.parseLong(br.readLine().trim());
            long c = n + 1;
            while (!isPrime(c)) c++;
            sb.append(c).append('\n');
        }
        System.out.print(sb);
    }

    static boolean isPrime(long n) {
        if (n < 2) return false;
        for (int p : SMALL) {
            if (n % p == 0) return n == p;  // cheap filter
        }
        long d = n - 1;
        int s = 0;
        while ((d & 1) == 0) { d >>= 1; s++; }
        for (int a : BASES) {
            if (!passes(a, d, s, n)) return false;
        }
        return true;
    }

    // one Miller-Rabin round with witness a
    static boolean passes(long a, long d, int s, long n) {
        long x = power(a, d, n);
        if (x == 1 || x == n - 1) return true;
        for (int i = 1; i < s; i++) {
            x = mulmod(x, x, n);
            if (x == n - 1) return true;
        }
        return false;                 // hit 1 without -1
    }

    // toolkit section 6 power, but every multiply goes
    // through mulmod: m is ~10^12 here, so a*b overflows
    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = mulmod(r, b, m);
            b = mulmod(b, b, m);
            e >>= 1;
        }
        return r;
    }

    // exact a*b % m for m < 2^41; split a at 21 bits so
    // both halves stay below 2^62
    static long mulmod(long a, long b, long m) {
        long hi = a >>> 21;
        long lo = a & ((1L << 21) - 1);
        return ((hi * b % m << 21) + lo * b % m) % m;
    }
}
```

## 6. Complexity

| Approach | Time per query | Space | Verdict at n = 10¹² |
|---|---|---|---|
| Trial division | `O(gap · √n)` | `O(1)` | 1–4 s total, TLE |
| Segmented sieve | `O(√n / ln√n + g)` | `O(√n)` | ~10⁶, passes |
| Miller-Rabin | `O(gap · k log n)` | `O(1)` | ~4·10⁵ ops, 20 ms |

`k = 6` bases, `log n ≈ 40` squarings. The scan costs `gap/2` odd
candidates, nearly all rejected by the `SMALL` filter in a few `%`.

## 7. Gotchas

- **`a * b % m` silently overflows.** With `m ≈ 10¹²` the product is
  `10²⁴` and a `long` tops out at `9.2·10¹⁸`. You get a plausible
  wrong answer, not a crash. This is *the* bug in this problem.
- **"Next" is strict.** Scan from `n + 1`, never `n`. The sample line
  `2 → 3` exists precisely to catch that off-by-one.
- **Fermat alone WA's on Carmichael numbers.** `561`, `1105`, `1729`
  pass every base coprime to them; only the square-root check saves
  you, and the CSES tests include them.
- **The `x == n-1` early exit is correctness, not speed.** Once `x`
  reaches `n−1` every later square is `1`; without the exit you would
  declare a genuine prime composite.
- **Guard the small primes.** For `n` in `{2, 3, 13}` some base has
  `a % n == 0`, so `a^d ≡ 0` and every check fails. The `SMALL` trial
  loop returns before that can happen.

## 8. Interview angle

- **What is probed:** do you know primality testing and factoring are
  different problems? Miller-Rabin decides primality in `O(log n)`
  multiplies while saying nothing about the factors. Reaching for a
  sieve means you have not made that separation.
- **The follow-up:** "make it work for `n ≤ 10¹⁸`." Two changes: use
  the 12-base set `{2,3,5,…,37}` (exact below `3.3·10²⁴`), and replace
  the 21-bit split with `Math.multiplyHigh` or a binary Russian-peasant
  `mulmod`, since `m` now exceeds `2⁴¹`.
- **The alternative they may want:** a segmented sieve — sieve to
  `10⁶` once, then mark composites in `[n+1, n+1000]`. Same
  asymptotics, more code, but it generalises to "all primes in a
  range", which Miller-Rabin does not.
- **Transfers to:** LC 204 (Count Primes), and any crypto question —
  RSA key generation is this loop with 1024-bit numbers.
