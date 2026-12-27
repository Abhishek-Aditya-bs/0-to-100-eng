# 20. Signal Processing

> **CSES 2113** · [Task page](https://cses.fi/problemset/task/2113)
> **Difficulty** ★★★★★ · **Pattern** Cross-correlation via NTT
> **LeetCode cousin** none — pure CP. LeetCode has no FFT problem;
> the nearest relative is Multiply Strings (LC 43), which is the same
> convolution done the `O(n·m)` way.
> **Harness** FastIO required

---

## 1. The problem

You get a **signal** `a` of length `n` and a **mask** `b` of length
`m`. Slide the mask along the signal left to right; at every position
multiply the overlapping entries pairwise and add them up. The mask
starts with only its last element over `a[0]` and ends with only its
first over `a[n-1]`, so there are `n + m - 1` positions.

**Input.** Line 1: `n`, `m`. Line 2: the signal. Line 3: the mask.

**Output.** `n + m - 1` integers — the sum at each mask position.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `aᵢ`, `bᵢ` | `1 ≤ aᵢ, bᵢ ≤ 100` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 3
1 3 2 1 4
1 2 3

Output
3 11 13 10 16 9 4
```

At position 2 the mask covers `a[0], a[1]` with `b[1], b[2]`, so the
sum is `2·1 + 3·3 = 11`, which is the second number printed.

---

## 2. What is really being asked

**This is a convolution wearing a signal-processing costume.** Write
out the sliding picture and the index algebra falls out:

```
a:      1  3  2  1  4
b:   1  2  3              k=0:  3·1              =  3
b:      1  2  3           k=1:  2·1 + 3·3        = 11
b:         1  2  3        k=2:  1·1 + 2·3 + 3·2  = 13
```

At position `k` the mask element `b[j]` sits over `a[i]` exactly when
`i + (m-1-j) = k`. Substitute `j' = m-1-j` — that is just **reading
the mask backwards** — and the condition becomes `i + j' = k`:

```
b'  = reverse(b)
c[k] = Σ  a[i] · b'[j]      over all i + j = k
```

**Read it as:** reverse the mask once, and the answer array is the
plain polynomial product of `a` and `b'`.

- `b'` — the mask reversed; `b'[j] = b[m-1-j]`
- `c[k]` — coefficient `k` of the product polynomial; the sum has at
  most `min(n, m)` in-range terms

**So: multiply two polynomials of degree 2·10⁵** — the textbook job
for a Fast Fourier Transform. Every coefficient is an exact integer,
so reach for the FFT's integer twin, the **Number Theoretic
Transform**: same butterflies in `ℤ mod p`, no `double` anywhere.

---

## 3. Brute force

Two nested loops: for every mask position, walk the overlap and
accumulate. Ten lines, obviously correct, and it is what you write
first at a whiteboard.

**Cost.** Time `O(n·m)`, space `O(n + m)`.

```
n = m = 2·10⁵  ⇒  n·m = 4·10¹⁰ multiply-adds
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

No constant factor closes a 400× gap. The algorithm has to change.

---

## 4. Optimal approach

**The convolution theorem.** Evaluate both polynomials at the same
`N` points, multiply the evaluations pointwise, interpolate back. It
is fast only because, when the points are the `N`-th roots of unity,
evaluation and interpolation each cost `O(N log N)` and not `O(N²)`.

```
      a[]  ──NTT──▶  Â[]  ─┐
                           ├─ pointwise ─▶ Ĉ[] ──NTT⁻¹──▶ c[]
      b'[] ──NTT──▶  B̂[]  ─┘    Ĉ[i] = Â[i]·B̂[i]
```

**Why NTT and not FFT.** The NTT replaces the complex root
`e^(2πi/N)` with an element `ω` (omega) of order `N` in `ℤ mod p`, so
every butterfly stays an exact integer. Same code, no error budget.

**Choosing the prime is the whole trick.** Two requirements, and the
famous prime fails one of them:

```
(1) p = c·2ᵏ + 1  with  2ᵏ ≥ N,   N = 2¹⁹ = 524288
(2) p > the largest answer, so no coefficient wraps

terms in one c[k] ≤ min(n,m) = 2·10⁵, each ≤ 100·100
      ⇒ max c[k] ≤ 2·10⁵ · 10⁴ = 2·10⁹

998244353  = 119·2²³ + 1   fails (2) —  < 2·10⁹
2013265921 =  15·2²⁷ + 1   passes both, root g = 31
                           margin = 13 265 921
```

**Read it as:** the prime must contain a root of unity of order `N`
(that is what `c·2ᵏ + 1` buys) *and* exceed the true answer, so that
`mod p` changes nothing.

- `N` — transform length, next power of two `≥ n + m - 1`
- `c`, `k` — the prime's shape; `2ᵏ` caps the usable sizes
- `g` — a primitive root; `ω = g^((p-1)/N)` then has order `N`

One modulus suffices — no two-prime CRT, no `BigInteger`. All-`100`s
at `n = m = 2·10⁵` peaks at exactly `2 000 000 000`, which I ran: it
lands 13.2 million below `p`.

**The algorithm, in steps.**

1. Read `a` into a `long[]` of length `N`; read `b` **backwards** into
   a second `long[]` of length `N`. The tail stays zero.
2. Forward NTT both arrays in place.
3. Multiply pointwise mod `p`.
4. Inverse NTT — same butterflies with `ω⁻¹`, then scale by `N⁻¹`.
5. Print `c[0 … n+m-2]`.

**Invariant.** After the stage handling blocks of length `L`, each
block holds the `L`-point transform of its own original values — so
the last stage holds the `N`-point transform of everything.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    // 2013265921 = 15 * 2^27 + 1, primitive root 31.
    static final long MOD = 2013265921L;
    static final long G = 31L;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int outLen = n + m - 1;
        int sz = 1;
        while (sz < outLen) sz <<= 1;

        long[] fa = new long[sz];
        long[] fb = new long[sz];
        for (int i = 0; i < n; i++) fa[i] = io.nextInt();
        for (int j = m - 1; j >= 0; j--) fb[j] = io.nextInt();

        ntt(fa, false);
        ntt(fb, false);
        for (int i = 0; i < sz; i++) fa[i] = fa[i] * fb[i] % MOD;
        ntt(fa, true);

        StringBuilder sb = new StringBuilder(outLen * 8);
        for (int k = 0; k < outLen; k++) {
            sb.append(fa[k]);
            sb.append(k + 1 == outLen ? '\n' : ' ');
        }
        System.out.print(sb);
        System.out.flush();
    }

    static void ntt(long[] a, boolean inv) {
        int n = a.length;
        for (int i = 1, j = 0; i < n; i++) {   // bit-reversal
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { long t = a[i]; a[i] = a[j]; a[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            long w = power(G, (MOD - 1) / len);
            if (inv) w = power(w, MOD - 2);    // ω⁻¹
            int half = len >> 1;
            for (int i = 0; i < n; i += len) {
                long wn = 1;
                for (int j = 0; j < half; j++) {
                    long u = a[i + j];
                    long v = a[i + j + half] * wn % MOD;
                    long s = u + v, d = u - v;
                    a[i + j] = s >= MOD ? s - MOD : s;
                    a[i + j + half] = d < 0 ? d + MOD : d;
                    wn = wn * w % MOD;
                }
            }
        }
        if (inv) {
            long ninv = power(n, MOD - 2);
            for (int i = 0; i < n; i++) a[i] = a[i] * ninv % MOD;
        }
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

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }
    }
}
```

Measured on `n = m = 2·10⁵`, all values `100`: **0.26 s**, peak
coefficient `2 000 000 000`.

---

## 6. Complexity

`N` is the transform length, `N < 2(n+m) ≤ 8·10⁵`.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Nested loops | `O(n·m)` | `O(n+m)` | `4·10¹⁰` ops → ~400 s, TLE |
| NTT | `O(N log N)` | `O(N)` | `1.5·10⁷` butterflies → 0.26 s |

Three transforms of `N = 2¹⁹`, each `N/2 · log₂N ≈ 5·10⁶`
butterflies with two modular multiplies apiece: about `3·10⁷` `%`
operations in total.

---

## 7. Gotchas

- **The answer does not fit in `int` safely.** `2·10⁵·100·100 = 2·10⁹`
  against a 32-bit ceiling of `2.147·10⁹` — and no NTT intermediate
  fits at all. Keep the whole pipeline `long`.
- **`998244353` is too small here.** The reflex prime sits below the
  maximum answer, so coefficients wrap silently and you get a
  plausible-looking wrong array. Use `2013265921` with root `31`.
- **Reverse the mask, not the signal.** Reversing the wrong array
  returns the answer backwards — which passes on a palindromic test,
  so your own small test can lie to you.
- **`sz` must reach `n + m - 1`, not `max(n, m)`.** Under-sizing wraps
  the product's tail onto its head (that is the *cyclic* convolution)
  and only the last few outputs go wrong.
- **One `StringBuilder`, one `print`.** Up to `4·10⁵` numbers; a
  `println` each is toolkit trap 2 and costs seconds.

---

## 8. Interview angle

- **The probe is "can you recognise a convolution".** Nobody expects
  an FFT on a whiteboard, but they expect "that is a polynomial
  product, `O(n log n)` with FFT" within a minute of the picture.
- **The follow-up is precision.** "Why not floating-point FFT?" Answer
  with a bound: coefficients reach `2·10⁹`, a `double` is exact to
  `9·10¹⁵`, and FFT error grows like `max · log N · ε` (epsilon,
  machine precision) — so `double` survives; NTT removes the argument.
- **Then they ask about the prime.** Saying *why* `998244353` exists
  (`119·2²³ + 1`, roots of unity up to order `2²³`) separates
  understanding from a memorised snippet.
- **Transfers to:** big-integer multiplication (LC 43 is the `O(n·m)`
  version), wildcard string matching, counting pairs by sum.

---

Next: [21 — New Roads Queries](21-2101-new-roads-queries.md)
