# 19. Counting Necklaces

> **CSES 2209** · [Task page](https://cses.fi/problemset/task/2209)
> **Difficulty** ★★★★☆ · **Pattern** Burnside lemma over rotations
> **LeetCode cousin** none — pure CP (group-theoretic counting)
> **Harness** BufferedReader is fine — FastIO inlined for uniformity

## 1. The problem

A necklace is `n` pearls in a circle, each painted one of `m` colours.
Two necklaces are the *same* necklace if one can be rotated into the
other. Count the distinct necklaces mod `10⁹ + 7`.

**Input.** One line with two integers `n` and `m` — pearls and colours.

**Output.** One integer — the number of distinct necklaces, mod
`10⁹ + 7`.

| Quantity | Range |
|---|---|
| `n` (pearls) | `1 ≤ n ≤ 10⁶` |
| `m` (colours) | `1 ≤ m ≤ 10⁶` |
| symmetry | rotation only (no flips) |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:
4 3

Output:
24
```

There are `3⁴ = 81` painted circles, but rotation glues them into 24
classes — e.g. `RGBY`, `GBYR`, `BYRG`, `YRGB` are one necklace.

## 2. What is really being asked

**"Up to rotation" is the whole problem.** Without it the answer is
`mⁿ` and this is not a question. The difficulty is that rotation
classes have *different sizes*: `RRRR` is alone in its class, `RGRG`
has 2 members, `RGBY` has 4. You cannot divide `mⁿ` by `n`.

**Burnside's lemma is the tool for exactly that.** For a group `G`
acting on a set `X`, the number of orbits equals the *average* number
of fixed points over the group. Here `G` is the `n` rotations and `X`
is the `mⁿ` colourings.

**Why averaging works.** Each orbit contributes exactly `|G|` to the
double count of (rotation, colouring it fixes) pairs — orbit-stabiliser
again — so the total counts every orbit `n` times and dividing is
exact. All that is left is `Fix(k)`, and cycles answer that in a line.

## 3. Brute force

Generate all `mⁿ` colourings, and for each one compute a canonical
form (the lexicographically smallest of its `n` rotations), then count
distinct canonical forms in a hash set.

**Cost.** Time `O(mⁿ · n²)`, space `O(mⁿ · n)`.

```
n = 4, m = 3  ⇒  3⁴ = 81 colourings  — instant
n = 20, m = 2 ⇒  2²⁰ ≈ 10⁶            — still fine
n = 10⁶, m = 10⁶ ⇒ (10⁶)^(10⁶) colourings
Java does ~10⁸ ops/s ⇒ heat death of the universe ⇒ TLE
```

This is not a baseline you tune — the answer itself has ~10⁶ digits
before reduction. Anything that touches individual colourings is dead;
you must count without enumerating.

## 4. Optimal approach

**Step 1 — what does a rotation fix?** Rotation by `k` sends position
`i` to `i + k (mod n)`. Follow one position around: it returns after
`n / gcd(n,k)` hops, so the `n` positions split into exactly
`gcd(n, k)` cycles. A colouring is fixed iff it is **constant on every
cycle** — so there are `m^gcd(n,k)` fixed colourings.

**Worked example, the sample (n = 4, m = 3).**

```
 k   permutation                cycles       fixed
───────────────────────────────────────────────────
 0   0→0 1→1 2→2 3→3              4          3⁴ = 81
 1   0→1→2→3→0                    1          3¹ =  3
 2   0→2→0 , 1→3→1                2          3² =  9
 3   0→3→2→1→0                    1          3¹ =  3
───────────────────────────────────────────────────
                             total          96
                             96 / 4      =  24   ✓
```

**Step 2 — Burnside, written out.**

```
necklaces = (1/n) · Σ  m^gcd(n,k)     for k = 0 .. n−1
```

**Read it as:** average the number of colourings each rotation leaves
untouched, and that average *is* the number of necklaces.

- `Σ` — sum over all `n` rotations
- `gcd(n,k)` — number of cycles rotation `k` breaks the circle into

**Step 3 — that loop is `O(n log n)` and in Java it is a coin flip.**
`n = 10⁶` iterations, each a `gcd` plus a `power` of ~20 modular
multiplies, is roughly `3·10⁷` multiplies on a 1.00 s limit. It often
passes and sometimes does not. Collapse it instead.

**Step 4 — group the `k` by their gcd.** `gcd(n,k)` is always a
divisor `d` of `n`, and the count of `k ∈ [0, n)` with `gcd(n,k) = d`
is exactly `φ(n/d)` — write `k = d·j`, then `gcd(n,k) = d` iff `j` is
coprime to `n/d`.

```
necklaces = (1/n) · Σ  φ(n/d) · m^d      over d dividing n
```

- `φ(x)` (phi) — Euler's totient, how many of `1..x` are coprime to `x`

**Check it against the sample.** Divisors of 4: `d = 1, 2, 4`.

```
 d=1 : φ(4)·3¹ = 2·3  =  6
 d=2 : φ(2)·3² = 1·9  =  9
 d=4 : φ(1)·3⁴ = 1·81 = 81
                 sum   = 96   →  96/4 = 24   ✓
```

`n ≤ 10⁶` has at most 240 divisors, so this is a few hundred `power`
calls — microseconds instead of a gamble.

**Step 5 — divide by `n` mod p.** `n ≤ 10⁶ < 10⁹+7`, so `n` is never
a multiple of the modulus and `inv(n) = n^(p−2)` exists (Fermat,
00-Java-Toolkit.md §6).

**Invariant.** Every partial `sum` is the Burnside numerator reduced
mod `10⁹+7`; the single `inv(n)` at the end is the only division in
the whole program.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();
        long sum = 0;
        for (int d = 1; (long) d * d <= n; d++) {
            if (n % d != 0) continue;
            sum = (sum + term(n, m, d)) % MOD;
            int e = n / d;                 // the paired divisor
            if (e != d) sum = (sum + term(n, m, e)) % MOD;
        }
        long ans = sum * power(n, MOD - 2, MOD) % MOD;
        io.println(ans);
        io.flush();
    }

    // phi(n/d) * m^d, the Burnside term for divisor d
    static long term(int n, int m, int d) {
        return phi(n / d) * power(m, d, MOD) % MOD;
    }

    // Euler totient by trial division; x <= 10^6 so p <= 1000
    static long phi(int x) {
        long r = x;
        for (int p = 2; (long) p * p <= x; p++) {
            if (x % p == 0) {
                while (x % p == 0) x /= p;
                r -= r / p;                // drop multiples of p
            }
        }
        if (x > 1) r -= r / x;             // leftover prime factor
        return r;
    }

    static long power(long b, long e, long m) {
        long r = 1; b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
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
| Canonicalise all | `O(mⁿ · n²)` | `O(mⁿ)` | absurd — TLE |
| Burnside, all `k` | `O(n log n)` | `O(1)` | ~3·10⁷ mults — risky |
| Burnside by divisor | `O(√n · √n)` | `O(1)` | microseconds — AC |

## 7. Gotchas

- **Do not divide `mⁿ` by `n`.** Orbits have unequal sizes; that
  shortcut is right only when every colouring is aperiodic, which is
  false the moment `n` is composite or a colour repeats.
- **The modular division must use Fermat.** `sum / n` in `long`
  arithmetic is nonsense after reduction — `96 mod p` divided by 4 is
  only 24 by luck; with a real modulus the numerator is a residue.
- **Pair divisors carefully.** In the `d·d ≤ n` loop, skip the partner
  when `d·d == n` or a perfect square double-counts (`n = 4` would add
  the `d = 2` term twice and print 30).
- **`phi` must strip the leftover prime.** After trial division up to
  `√x`, whatever remains above 1 is one large prime factor; forgetting
  `r -= r / x` silently inflates φ for every `n` with a big prime.
- **`long` for the product.** `phi ≤ 10⁶` times a residue `< 10⁹` is
  `10¹⁵` — an `int` wraps. And `n = 1` must print `m`, the case an
  off-by-one in the divisor loop breaks first.

## 8. Interview angle

- The probe is **"why can't you just divide by n?"** Answer with
  `RRRR` versus `RGBY`: orbit sizes differ, so Burnside averages fixed
  points instead of assuming a free action.
- The follow-up is **"now allow reflections too"** — the group becomes
  the dihedral group of size `2n`, and you add `n` reflection terms:
  `m^((n+1)/2)` each for odd `n`, and `m^(n/2) + m^(n/2+1)` split over
  the two reflection types for even `n`.
- The other follow-up is **"count only necklaces with no rotational
  symmetry"** (Lyndon words) — that is Mobius inversion on the same
  divisor sum: `(1/n) Σ μ(n/d) · m^d`.
- Burnside plus Polya is the standard "does this candidate know
  discrete maths" probe, and it recurs in colouring and tiling counts.
