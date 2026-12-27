# 19. One Bit Positions

> **CSES 2112** · [Task page](https://cses.fi/problemset/task/2112)
> **Difficulty** ★★★★★ · **Pattern** autocorrelation by NTT
> **LeetCode cousin** none — pure CP (FFT string matching family)
> **Harness** FastIO required

## 1. The problem

Given a binary string of length `n`, for **every** distance `k` from
`1` to `n-1` count the ordered pairs of positions `(i, j)` with
`i - j = k` and a one-bit at both `i` and `j`.

**Input.** One line: the string, characters `0` and `1` only.

**Output.** `n-1` integers — the count for `k = 1, 2, …, n-1`.

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 2·10⁵` |
| Answers to print | `n - 1` |
| Max single count | `n = 2·10⁵` |
| Time / memory | 1.00 s / 512 MB |

```
Input           Output
1001011010      1 2 3 0 2 1 0 1 0
```

Ones sit at positions `1, 4, 6, 7, 9`. At distance `3` the pairs are
`(4,1)`, `(7,4)` and `(9,6)` — hence the `3` in slot `k = 3`.

## 2. What is really being asked

**This is a self-overlap count.** Slide a copy of the string `k` places
to the right, `AND` it with the original, and count the surviving ones.

```
 j    :  1 2 3 4 5 6 7 8 9 10
 s[j]  :  1 0 0 1 0 1 1 0 1 0
 s[j+3]:  1 0 1 1 0 1 0           (j = 1 … 7)
 AND   :  1 0 0 1 0 1 0           → three ones → cnt[3] = 3
```

**Name the object.** Writing `a_j = s[j]` as `0/1`,

```
cnt[k] = Σ_j  a_j · a_{j+k}
```

**Read it as:** the sequence dotted with a shifted copy of itself —
the **autocorrelation** of `a`. All `n-1` values are wanted, so there
is no "answer one query fast" escape hatch.

**Autocorrelation is a convolution in disguise.** Reverse one copy.
Set `b_i = a_{n-1-i}` (0-indexed) and let `c` be the convolution
`c_t = Σ_{u+v=t} a_u · b_v`. Substituting `v = t - u`:

```
c_t = Σ_u a_u · a_{n-1-t+u} = cnt[d]   with   d = n-1-t
```

**Read it as:** reversing turns "subtract the indices" into "add the
indices", and adding indices is exactly what convolution does.

- So the answer is `cnt[k] = c[n-1-k]`, read off the product backwards.
- One polynomial multiplication answers all `n-1` questions.

## 3. Brute force

**Version 1 — the honest double loop.** For each `k`, walk the string.

```
Σ_{k=1}^{n-1} (n-k) = n²/2 = 2·10¹⁰ steps
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Version 2 — the bitset, and why Java still loses.** C++ hands you
`std::bitset` and a 64× constant-factor win. Java has no equivalent, so
you pack the bits into a `long[]` yourself and let `Long.bitCount`
compile down to the `POPCNT` instruction:

```java
// no std::bitset in Java — roll your own with long[]
int W = (n + 63) >> 6;              // 64 bits packed per long
long[] A = new long[W + 2];
for (int i = 0; i < n; i++)
    if (s.charAt(i) == '1') A[i >> 6] |= 1L << (i & 63);

for (int k = 1; k < n; k++) {
    int q = k >> 6, r = k & 63, cnt = 0;
    for (int i = 0; i + q < W; i++) {
        long sh = r == 0 ? A[i + q]         // Java shifts mod 64
                : (A[i + q] >>> r) | (A[i + q + 1] << (64 - r));
        cnt += Long.bitCount(A[i] & sh);
    }
    sb.append(cnt).append(k == n - 1 ? '\n' : ' ');
}
```

**The 64× arithmetic, and the verdict.**

```
naive           n²/2              = 2.0·10¹⁰ bit tests
word-parallel   n · (n/64)        = 6.25·10⁸ word ops   (32× fewer)
each word op    AND + POPCNT + add ≈ 3 instructions, no branch
measured on a fast laptop: 1.17 s for the loop, 1.23 s wall
```

**Read it as:** one `long` processes 64 positions per instruction, so
the whole `k`-loop shrinks from 20 billion bit tests to 625 million
word operations.

- `A[i+q+1] << (64-r)` when `r = 0` would be `<< 64`, which Java
  evaluates as `<< 0` (shift counts are taken mod 64). Hence the
  explicit `r == 0` branch — this is the bug that eats an hour.
- **Still TLE**, but only barely, on a laptop faster than the judge.
  A 64× speedup landing at 1.2 s against a 1.0 s limit is the perfect
  illustration of why constant factors do not replace algorithms.

## 4. Optimal approach

**The pipeline.**

```
   a  = the bits            b = a reversed
        │                        │
        │ NTT, size N = 2¹⁹      │ NTT
        ▼                        ▼
   â(ω⁰) … â(ω^{N-1})       b̂(ω⁰) … b̂(ω^{N-1})
        └──── pointwise × mod p ─┘
                     │
                     ▼  inverse NTT
              c[t],   answer cnt[k] = c[n-1-k]
```

**Why NTT and not the `double` FFT of problem 18.** Every count here
is at most `n = 2·10⁵`, far below the modulus, so the transform runs in
exact integer arithmetic. No rounding, no error budget, no
`Math.round` — the result *is* the answer. Whenever the true values fit
under one NTT prime, NTT is strictly the safer tool.

**The magic prime.**

```
p = 998244353 = 119 · 2²³ + 1     (prime)
g = 3 is a primitive root mod p
ω = g^((p-1)/N) mod p             has order exactly N,  for N | 2²³
```

**Read it as:** the prime was hand-picked so that `p - 1` contains a
huge power of two, which is exactly the supply of roots of unity a
radix-2 FFT consumes.

- `g` primitive root — its powers cycle through every nonzero residue,
  so `g^((p-1)/N)` has order exactly `N`.
- `N = 2¹⁹ = 524288`, the smallest power of two with `N ≥ 2n - 1`.
- The inverse transform uses `ω⁻¹ = ω^(p-2)` and a final multiply by
  `N⁻¹ mod p` — Fermat inverses, per 00-Java-Toolkit.md §6.

**Structural bonus over FFT.** The `double` FFT needs a precomputed
trig table because repeated multiplication of roots drifts. Modular
arithmetic is exact, so here the inner loop carries
`cur = cur · ω mod p` with no accumulated error at all.

**Invariant.** After the forward transform, slot `i` holds the
polynomial evaluated at `ω^i mod p`; every value stays in `[0, p)`, so
a `long` product never exceeds `p² < 10¹⁸`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 998244353, G = 3;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        char[] s = io.next();
        int n = s.length;
        int sz = 1;
        while (sz < 2 * n - 1) sz <<= 1;
        long[] a = new long[sz], b = new long[sz];
        for (int i = 0; i < n; i++) {
            long bit = s[i] - '0';
            a[i] = bit;
            b[n - 1 - i] = bit;          // reversed copy
        }
        ntt(a, false);
        ntt(b, false);
        for (int i = 0; i < sz; i++) a[i] = a[i] * b[i] % MOD;
        ntt(a, true);
        for (int k = 1; k <= n - 1; k++) {
            io.print(a[n - 1 - k]);      // the index flip
            io.print(k == n - 1 ? '\n' : ' ');
        }
        io.flush();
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

    static void ntt(long[] a, boolean inv) {
        int n = a.length;
        for (int i = 1, j = 0; i < n; i++) {     // bit reversal
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { long t = a[i]; a[i] = a[j]; a[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            long w = power(G, (MOD - 1) / len);
            if (inv) w = power(w, MOD - 2);
            int half = len >> 1;
            for (int i = 0; i < n; i += len) {
                long cur = 1;              // exact, no drift
                for (int j = 0; j < half; j++) {
                    long u = a[i + j];
                    long v = a[i + j + half] * cur % MOD;
                    a[i + j] = u + v < MOD ? u + v : u + v - MOD;
                    a[i + j + half] = u - v < 0 ? u - v + MOD : u - v;
                    cur = cur * w % MOD;
                }
            }
        }
        if (inv) {
            long ninv = power(n, MOD - 2);
            for (int i = 0; i < n; i++) a[i] = a[i] * ninv % MOD;
        }
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder(1 << 21);
        FastIO() { in = new DataInputStream(System.in); }
        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }
        char[] next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            char[] r = new char[t.length()];
            t.getChars(0, t.length(), r, 0);
            return r;
        }
        void print(Object o) { sb.append(o); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

Measured **0.34 – 0.37 s** at `n = 2·10⁵`, and byte-identical to the
bitset program on the same input.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Double loop | `O(n²)` | `O(n)` | ~200 s — TLE |
| `long[]` bitset | `O(n²/64)` | `O(n/64)` | 1.23 s — TLE, barely |
| NTT | `O(n log n)` | `O(n)` | 0.35 s — AC |

## 7. Gotchas

- **The index flip is the whole problem.** `cnt[k] = c[n-1-k]`, not
  `c[k]`. Print `c` forwards and you output a perfectly correct answer
  to a different question. Check `k = n-1` first: it must equal
  `a[0] · a[n-1]`, i.e. `1` only when both ends are ones.
- **`sz ≥ 2n - 1`, always a power of two.** Sizing at `n` makes the
  transform cyclic and the tail of the product wraps onto the head.
- **`u - v` before the modulo.** `a[i+j+half] = u - v` can be negative;
  the conditional add of `MOD` is both correct and faster than `%`,
  which is a division.
- **`long` for every modular product.** `a[i] * b[i]` reaches
  `p² ≈ 9.96·10¹⁷`, which fits a `long` but never an `int`.
- **Shift counts are taken mod 64 in Java.** In the bitset baseline,
  `x << 64` is `x`, not `0`. In C++ it is undefined behaviour; in Java
  it is defined and wrong for you. Branch on `r == 0`.
- **`n = 2` prints exactly one number** and needs `sz = 4`; make sure
  the `while (sz < 2n-1)` loop still runs.
- **Self-test:** an all-ones string of length `n` must print
  `n-1, n-2, …, 1`. It catches the index flip, the wrap-around and the
  inverse scaling in one shot.

## 8. Interview angle

- The probe is **"all shifts at once"**. The moment a problem asks for
  an answer *for every offset*, stop optimising a single offset and ask
  whether the whole vector is a convolution. That reflex is the point
  of this problem.
- Expect **"FFT or NTT?"** The answer is a size argument, not taste:
  if every output fits under one NTT prime (`< 9.98·10⁸` here), NTT is
  exact and you never argue about floating point. If outputs are huge
  and non-modular, `double` FFT or two NTT primes with CRT.
- The natural follow-up is **wildcard string matching**: match pattern
  `p` against text `t` where `?` matches anything, by minimising
  `Σ (p_i - t_j)² · p_i · t_j` — three convolutions, `O(n log n)`.
  Same machinery, and it is the standard senior follow-up.
- Worth saying out loud: **the bitset is not a wrong answer, it is an
  incomplete one.** Offer it first ("64× with `long[]` and `POPCNT`,
  ~6·10⁸ word ops"), say it is still `O(n²)`, then produce the NTT.
  Showing both, with numbers, is what staff-level sounds like.
