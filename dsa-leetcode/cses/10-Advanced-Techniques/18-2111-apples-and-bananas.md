# 18. Apples and Bananas

> **CSES 2111** · [Task page](https://cses.fi/problemset/task/2111)
> **Difficulty** ★★★★★ · **Pattern** FFT polynomial convolution
> **LeetCode cousin** none — pure CP; the counting shape is LC 454 4Sum II
> **Harness** FastIO required

## 1. The problem

There are `n` apples and `m` bananas, every one with an integer weight
in `1 … k`. For **every** target weight `w` from `2` to `2k`, count the
pairs (one apple, one banana) whose weights add up to `w`.

**Input.** Line 1: `k`, `n`, `m`. Line 2: the `n` apple weights. Line 3:
the `m` banana weights.

**Output.** The `2k - 1` counts for `w = 2 … 2k`.

| Quantity | Bound |
|---|---|
| `k`, `n`, `m` | `1 ≤ k, n, m ≤ 2·10⁵` |
| `a_i`, `b_i` | `1 ≤ a_i, b_i ≤ k` |
| Max single count | `n · m = 4·10¹⁰` |
| Time / memory | 1.00 s / 512 MB |

```
Input              Output
5 3 4              0 0 1 2 1 2 4 2 0
5 2 5
4 3 2 3
```

For `w = 8` there are `4` ways: an apple of weight `5` (two of them)
with a banana of weight `3` (two of them).

## 2. What is really being asked

**Throw the items away and keep the histogram.** Nothing about an
individual apple matters, only how many apples have each weight. Let
`A[u]` be the number of apples of weight `u` and `B[v]` the number of
bananas of weight `v`. Then the answer is

```
C[w] = Σ over u + v = w of  A[u] · B[v]
```

**Read it as:** for each apple weight `u`, multiply by the number of
bananas of the complementary weight `w - u`, and add it all up.

- `A` and `B` are arrays of length `k+1`; `C` has length `2k+1`.
- That formula is the definition of a **discrete convolution**.

**Which makes it polynomial multiplication.** Put the histograms into
polynomials `A(z) = Σ A[u]·z^u` and `B(z) = Σ B[v]·z^v`. Then

```
A(z) · B(z) = Σ_w C[w] · z^w
```

**Read it as:** multiplying two polynomials *adds* the exponents of
every term pair, and "adds the weights" is precisely what the problem
asks. The coefficients of the product **are** the answer.

- `z` is a formal placeholder, not a number you ever plug in.
- So the task is: multiply two degree-`2·10⁵` polynomials, fast.

## 3. Brute force

Two honest versions, both the same cost.

1. Loop over every apple and every banana, incrementing a counter.
2. Loop over every pair of *weights* `(u, v)` and add `A[u]·B[v]`.

**Cost.** Time `O(n·m)` or `O(k²)`, space `O(k)`.

```
n · m = 2·10⁵ · 2·10⁵ = 4·10¹⁰ multiply-adds
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

Sorting, hashing and prefix sums all fail for the same reason: the
*output* has `4·10⁵` entries, each a genuine sum over up to `k` terms.
No single query is fast; the whole convolution has to fall out at once,
which is exactly what FFT does.

## 4. Optimal approach

**The one idea.** A degree-`N` polynomial is determined by its values
at `N+1` points, and **multiplying polynomials at a point is just
multiplying two numbers**. So: evaluate, multiply pointwise,
interpolate back. Evaluation at arbitrary points is slow; evaluation at
the `N` complex `N`-th roots of unity is `O(N log N)`.

```
   A[u] histogram          B[v] histogram
        │                        │
        │ FFT, size N = 2¹⁹      │ FFT
        ▼                        ▼
   Â(ω⁰) … Â(ω^{N-1})      B̂(ω⁰) … B̂(ω^{N-1})
        └──────── pointwise × ───┘
                     │
                     ▼  inverse FFT (same code, ω → ω̄, ÷N)
              C[w] — the answer
```

- `ω = e^(-2πi/N)` — a primitive `N`-th root of unity; `ω^N = 1`.
- `N` is the smallest power of two with `N ≥ 2k + 1`, here `524288`.

**Why `O(N log N)`.** Split `A(z)` into even-indexed and odd-indexed
coefficients: `A(z) = E(z²) + z·O(z²)`. Squaring the `N` roots of unity
gives only `N/2` distinct values, so both halves are the *same problem
at half the size*. One merge step costs `O(N)`:

```
      a = Ê(ω²ʲ)  ──┬──────────────►  a + ωʲ·b     (index j)
                    │        ╱
                    │      ╳
                    │    ╱
      b = Ô(ω²ʲ)  ──┴───ωʲ─────────►  a - ωʲ·b     (index j+N/2)
```

**Read it as:** one root `ωʲ` and one complex multiply produce **two**
output values at once, because `ω^(j+N/2) = -ωʲ`. That sign flip is the
whole trick, and it is why `T(N) = 2·T(N/2) + O(N) = O(N log N)`.

**Implementation shape.** Iterative, in place, three transforms:
bit-reverse, then `log N` levels of butterflies. Precompute one root
table of `N/2` entries with real `Math.cos`/`Math.sin` calls.

**The error budget (this is the part people skip).**

```
biggest coefficient  = n·m            = 4·10¹⁰
double mantissa      = 53 bits, ε     = 1.1·10⁻¹⁶
error ≈ |C|max · log₂N · ε = 4·10¹⁰ · 19 · 1.1·10⁻¹⁶ ≈ 8·10⁻⁵
rounding is safe while that stays well under 0.5
```

**Read it as:** FFT error grows like the answer's own size times the
number of levels times one machine epsilon.

- Measured worst `|x - round(x)|` over four maximal adversarial tests:
  **3.0·10⁻⁶** — five orders of magnitude of headroom. Rule of thumb:
  plain `double` FFT is safe to about `10¹⁴`; past that use NTT
  (problem 19) or split coefficients into 15-bit halves.

**Invariant.** After the forward transform, slot `i` holds the
polynomial evaluated at `ω^i`; the array never holds coefficients and
evaluations at the same time.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static double[] wr, wi;             // root table, N/2 entries

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int k = io.nextInt(), n = io.nextInt(), m = io.nextInt();
        int sz = 1;
        while (sz < 2 * k + 1) sz <<= 1;
        double[] ar = new double[sz], ai = new double[sz];
        double[] br = new double[sz], bi = new double[sz];
        for (int i = 0; i < n; i++) ar[io.nextInt()] += 1.0;
        for (int i = 0; i < m; i++) br[io.nextInt()] += 1.0;

        roots(sz);
        fft(ar, ai, false);
        fft(br, bi, false);
        for (int i = 0; i < sz; i++) {          // pointwise product
            double re = ar[i] * br[i] - ai[i] * bi[i];
            double im = ar[i] * bi[i] + ai[i] * br[i];
            ar[i] = re; ai[i] = im;
        }
        fft(ar, ai, true);

        for (int w = 2; w <= 2 * k; w++) {
            io.print(Math.round(ar[w]));        // never a (long) cast
            io.print(w == 2 * k ? '\n' : ' ');
        }
        io.flush();
    }

    static void roots(int n) {
        wr = new double[Math.max(1, n >> 1)];
        wi = new double[Math.max(1, n >> 1)];
        for (int j = 0; j < (n >> 1); j++) {
            double a = -2.0 * Math.PI * j / n;
            wr[j] = Math.cos(a);
            wi[j] = Math.sin(a);
        }
    }

    static void fft(double[] re, double[] im, boolean inv) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {    // bit reversal
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            int half = len >> 1, step = n / len;
            for (int i = 0; i < n; i += len) {
                for (int j = 0, k = 0; j < half; j++, k += step) {
                    double cr = wr[k];
                    double ci = inv ? -wi[k] : wi[k];
                    int a = i + j, b = a + half;
                    double vr = re[b] * cr - im[b] * ci;
                    double vi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - vr; im[b] = im[a] - vi;
                    re[a] += vr;        im[a] += vi;
                }
            }
        }
        if (inv) {
            double d = 1.0 / n;
            for (int i = 0; i < n; i++) { re[i] *= d; im[i] *= d; }
        }
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder(1 << 22);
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }
        void print(Object o) { sb.append(o); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

Measured **0.28 – 0.33 s** across four maximal tests.

## 6. Complexity

| Approach | Time | Space | Verdict at k = n = m = 2·10⁵ |
|---|---|---|---|
| Pair every apple/banana | `O(n·m)` | `O(k)` | ~400 s — TLE |
| Weight-pair double loop | `O(k²)` | `O(k)` | ~400 s — TLE |
| FFT convolution | `O(k log k)` | `O(k)` | 0.30 s — AC |

## 7. Gotchas

- **`Math.round`, never `(long)`.** A cast truncates: a true `4` that
  the transform returns as `3.9999999997` becomes `3`. Every entry
  would be silently one too small.
- **Size the transform before reading.** `N` must be a power of two
  with `N ≥ 2k + 1`. Using `2k` wraps the top coefficient around to
  index `0` — the classic cyclic-convolution bug, and the sample is
  too small to expose it.
- **Precompute the roots.** Updating `ω` by repeated complex
  multiplication inside the butterfly loop drifts over `2¹⁹` steps and
  starts flipping rounded values. A `Math.cos`/`sin` table of `N/2`
  entries costs ~10 ms and removes the whole class of bug.
- **One `StringBuilder` for `4·10⁵` numbers.** A `println` per value is
  toolkit trap 2 and costs several seconds on its own.
- **`int` overflow on the count.** `n·m = 4·10¹⁰` does not fit in an
  `int`; `Math.round` already returns `long`, so do not "tidy" it into
  an `int`.
- **`k = 1`** produces exactly one number, `n·m`, and `N = 4`. Check
  that your root table tolerates `N/2 = 2`.

## 8. Interview angle

- The probe is **"can you recognise a convolution?"** The tell is
  "for every target sum, count pairs". Say *convolution*, then
  *polynomial multiplication*, then *FFT* — three sentences and the
  problem is placed.
- Expect **"why roots of unity and not any `N` points?"** Because
  squaring them collapses `N` points to `N/2`, which is what makes the
  divide-and-conquer recursion self-similar. Arbitrary points give no
  such structure and evaluation stays `O(N²)`.
- The follow-up is always **precision**: "what if the coefficients were
  `10⁹` each?" Then `|C| ≈ 10²³`, `double` dies, and you move to an
  **NTT modulo a prime like `998244353`** — exact integer arithmetic,
  same butterflies, with a modular root of unity in place of `ω`.
  Two NTT primes plus CRT recover values beyond a single modulus.
- Transfers to **LC 454 4Sum II** (same "count pairs by sum" shape at
  a size where a hash map is enough) and to any "distribution of a sum
  of two random variables" question in a quant-flavoured loop.
