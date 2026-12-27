# 07. Divisor Analysis

> **CSES 2182** · [Task page](https://cses.fi/problemset/task/2182)
> **Difficulty** ★★★★☆ · **Pattern** Multiplicative formulas mod p
> **LeetCode cousin** none — pure CP; closest is Super Pow (LC 372),
> for the two-modulus exponent handling
> **Harness** FastIO required

---

## 1. The problem

`N` arrives as its prime factorisation: `n` lines of `x k`, meaning
prime `x` has exponent `k`. Print, mod `10⁹+7`, how many divisors `N`
has, their sum, and their product.

**Input.** First line `n`; then `n` lines `x k`.
**Output.** One line: count, sum, product, space separated.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `x` | `2 ≤ x ≤ 10⁶`, distinct primes |
| `k` | `1 ≤ k ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input
2
2 2
3 1

Output
6 28 1728
```

`N = 2²·3¹ = 12`, divisors `1,2,3,4,6,12`: six of them, summing to
`28`, multiplying to `1728 = 12³`.

---

## 2. What is really being asked

**`N` itself is astronomical and never needed** — around `10¹⁴`
digits. Every answer is assembled from the exponents directly.

**All three answers factor across the primes.** Lay the divisors of
`12` out as a grid — one axis per prime, one row per exponent choice:

```
              3⁰     3¹
        2⁰ │   1      3
        2¹ │   2      6
        2² │   4     12
             ────────────
   3 rows × 2 cols  =  6 divisors
   (1+2+4) × (1+3)  =  7 × 4 = 28   ← the sum factors too
```

**Read it as:** a divisor is one independent exponent choice per
prime, so the grid is a Cartesian product — cell count and cell sum
both split into a product over the axes.

- count `D = ∏ (kᵢ + 1)`; sum `σ = ∏ (1 + xᵢ + … + xᵢ^kᵢ)` — expand
  that product and every divisor appears exactly once

**The product needs pairing.** `1·12 = 2·6 = 3·4 = 12`: divisors
pair as `(d, N/d)`, so `P = N^(D/2) = 12³ = 1728`.

---

## 3. Brute force

**The honest first idea: enumerate the divisors** with nested exponent
loops, then count, sum and multiply. Four lines, correct for small `N`.

**Cost.** Time `O(D)`, space `O(1)`.
```
n = 10⁵ primes, k = 10⁹ each
D = (10⁹ + 1)^(10⁵)  ≈  10^900000
Java does ~10⁸ ops/s  ⇒  heat death  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the number of divisors is not merely large, it is a
number you cannot write down — so any algorithm whose cost tracks the
answer's *size* is disqualified on sight.

---

## 4. Optimal approach

Three closed forms, one pass over the input.

**1. Count.** `D = ∏ (kᵢ + 1) mod p`. Nothing subtle.

**2. Sum.** Each axis contributes a geometric series:

```
1 + x + x² + … + x^k  =  (x^(k+1) − 1) / (x − 1)
```

**Read it as:** the standard geometric sum; the division is done mod
`p` by multiplying with `inv(x − 1) = power(x−1, p−2, p)`.

- check: `x = 3, k = 1` ⇒ `(3² − 1)/2 = 4 = 1 + 3` ✓
- `x ≤ 10⁶ < p`, so `x − 1` is never `0` mod `p`. With primes above
  `p` the formula breaks and you need a divide-and-conquer sum.

**3. Product.** `P = N^(D/2)`, and here two clocks run at once:

```
   values    live mod p     = 1e9+7     (D, σ, N)
   exponents live mod p − 1 = 1e9+6     (D/2, by Fermat)
```

**Read it as:** `D` must be built twice, under two moduli — one copy
is printed, the other is an exponent. Reducing `D` mod `p` and
exponentiating with it is the signature wrong answer.

**`D/2` also cannot use a modular inverse:** `p − 1` is even, so `2`
is not invertible modulo it. Take the two out in the integers:

```
  some (kᵢ+1) even → halve that one factor, then reduce
      D/2 = (k₁+1) · … · (kᵢ+1)/2 · … · (k_n+1)  mod (p−1)
  else every kᵢ even → N is a perfect square
      √N = ∏ xᵢ^(kᵢ/2)   and   P = (√N)^D
```

**Read it as:** pull the factor of two out of the *product* before it
is reduced; if nothing is even then `D` is odd — exactly when `N` is a
square — and the square root absorbs the halving.

- `12 = 2²·3¹` → factors `3, 2`; halve the `2` ⇒ `D/2 = 3` ⇒ `12³`
- `36 = 2²·3²` → factors `3, 3` ⇒ `D = 9`, `√36 = 6`, `P = 6⁹`

**The steps.**

1. One pass: accumulate `D`, `σ`, `N`, `√N` mod `p`, and `E` mod
   `p−1`, halving the first even `(kᵢ+1)` and recording that you did.
2. Halved ⇒ `P = power(N, E, p)`; else `E = D` and
   `P = power(√N, E, p)`.

**Invariant.** Every accumulator holds its exact value reduced by
*its own* modulus — `p` for printed values, `p−1` for exponents — and
the two are never mixed.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final long MOD = 1_000_000_007L;
    static final long PHI = MOD - 1;     // exponent clock (Fermat)

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long cnt = 1, sum = 1, num = 1, root = 1, e = 1;
        boolean halved = false;
        for (int i = 0; i < n; i++) {
            long x = io.nextInt();
            long k = io.nextInt();
            cnt = cnt * ((k + 1) % MOD) % MOD;
            long pk = power(x, k, MOD);                // x^k
            num = num * pk % MOD;                      // N
            long top = (pk * x % MOD - 1 + MOD) % MOD; // x^(k+1) - 1
            sum = sum * top % MOD * inv(x - 1) % MOD;
            root = root * power(x, k / 2, MOD) % MOD;  // k even only
            long t = k + 1;
            // take the 2 out in integers: 2 is not invertible mod PHI
            if (!halved && (t & 1) == 0) { t >>= 1; halved = true; }
            e = e * (t % PHI) % PHI;
        }
        // halved: e = D/2, base N. else: e = D, base sqrt(N)
        long prod = power(halved ? num : root, e, MOD);
        System.out.println(cnt + " " + sum + " " + prod);
    }

    // binary exponentiation + Fermat inverse (toolkit §6)
    static long power(long b, long ex, long m) {
        long r = 1;
        b %= m;
        while (ex > 0) {
            if ((ex & 1) == 1) r = r * b % m;
            b = b * b % m;
            ex >>= 1;
        }
        return r;
    }

    static long inv(long a) { return power(a, MOD - 2, MOD); }

    // --- harness, input half only: one line of output (§3) ---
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return v;
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate divisors | `O(D)` | `O(1)` | `D ≈ 10^900000`, TLE |
| Closed forms | `O(n log k)` | `O(1)` | ~10⁷ mults, AC |

Three `power` calls per prime — about `10⁷` `long` multiplications.

---

## 7. Gotchas

- **`D mod p` and `D mod (p−1)` are different numbers.** Build the
  product of `(kᵢ+1)` twice, once per modulus; reusing the printed
  residue as an exponent is the most common wrong answer here.
- **`2` has no inverse mod `p−1`** (it is even). Halve one `(kᵢ+1)`
  as an ordinary integer *before* reducing; never `e * inv(2) % PHI`.
- **When every `kᵢ` is even there is nothing to halve** — the
  perfect-square case, `D` odd, switch to `(√N)^D`. Test `1 / 3 2`
  (`N = 9` → `3 13 27`), the smallest input on that branch.
- **Subtract `1` after the `% MOD`, then add `MOD` back** — otherwise
  a zero numerator becomes `−1` (the `sub` helper, toolkit §6).

---

## 8. Interview angle

- **What is probed:** stating and using multiplicativity — "`d`, `σ`
  and the divisor product all factor over the prime powers" is the
  whole solution, and the grid proves it in 30 seconds.
- **The follow-up:** "why `N^(D/2)` when `D` is odd?" Odd `D` means
  `N` is a square and `√N` pairs with itself — hence the square root.
- **The two-modulus probe is the real filter:** "values mod `p`,
  exponents mod `p−1`, and `2` is not invertible in the second one"
  separates memorising Fermat from using it.
- **Transfers to:** any counting problem whose answer is an exponent
  built from other counts — Burnside orbit counts, `nCr mod p`.
