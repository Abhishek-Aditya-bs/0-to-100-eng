# 19. Bit Substrings

> **CSES 2115** · [Task page](https://cses.fi/problemset/task/2115)
> **Difficulty** ★★★★☆ · **Pattern** Prefix-sum histogram + FFT self-correlation
> **LeetCode cousin** Binary Subarrays With Sum (930) — that is this problem for **one** `k`
> **Harness** FastIO required — `n ≤ 2·10⁵` in, `n+1` numbers out

---

## 1. The problem

You are given a bit string of length `n`. For **every** `k` from `0` to
`n`, count the non-empty substrings (contiguous) that contain exactly
`k` ones. Print all `n+1` counts on one line.

**Input** — one line: the bit string.

**Output** — `n+1` integers separated by spaces: the count for
`k = 0, 1, …, n`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| alphabet | `0` and `1` only |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
101          1 4 1 0
```

The substrings are `1`, `0`, `1`, `10`, `01`, `101`. One of them (`0`)
has zero ones, four have exactly one, one (`101`) has two, none has
three. The six counts sum to `3·4/2 = 6`, which is every substring.

---

## 2. What is really being asked

**Classify it first: this is a prefix-sum problem whose answer happens
to be a convolution.** Nothing about bit strings matters. Replace "ones
in a substring" by "sum of a subarray of 0/1 values" and the object
underneath is the standard `p[j] − p[i]` prefix-difference count you
already use for LeetCode 560 and 930.

**The reframing.** Let `p[0] = 0` and `p[i] = ` number of ones in the
first `i` characters. A substring `s[i+1 … j]` has exactly `k` ones iff
`p[j] − p[i] = k` with `i < j`. So the task is: over all pairs of prefix
indices, tabulate how often each difference occurs.

**Now the shape gives it away.** Bucket the prefix indices by value —
`c[v]` = how many of the `n+1` indices carry prefix value `v`. Every
pair of buckets `(v, v+k)` contributes `c[v]·c[v+k]` to answer `k`. That
sum over all `k` at once is the **self-correlation** of `c`, and the
only tool that computes a whole correlation in subquadratic time is the
FFT.

**Why one `k` is easy and all `k` is not.** Fixing `k` is one `O(n)`
sweep — LeetCode 930 stops there. Asking for all `n+1` values of `k`
multiplies that by `n`, and the escape is the transform, not a
cleverer sweep.

---

## 3. Brute force

**The honest first idea.** For each `k`, run the two-pointer / hash-map
counter from LeetCode 930 and record the answer. Or even simpler: for
each left end `i`, walk right and increment a counter per running sum.

```java
for (int i = 0; i < n; i++) {
    int ones = 0;
    for (int j = i; j < n; j++) {
        if (s.charAt(j) == '1') ones++;
        ans[ones]++;
    }
}
```

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ increments
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the double loop is off by more than two orders of
magnitude, so shaving constants is pointless — the pair structure has
to be counted in bulk.

**The tempting middle ground also fails.** "Loop over `k`, sliding
window each time" is the same `2·10¹⁰` rearranged. Any method that
touches each `(k, position)` pair individually is dead.

---

## 4. Optimal approach

Take `s = 1 0 1 1 0`. Build the prefix ladder, then the bucket
histogram:

```
 char        1   0   1   1   0
 p[i]    0   1   1   2   3   3
 index   0   1   2   3   4   5
         └───┴───┴───┴───┴───┘  n+1 = 6 indices

 bucket v :  0     1      2     3
 c[v]     :  1     2      1     2
 members  : {0}  {1,2}   {3}  {4,5}
```

**The counting identity.** For `k ≥ 1`, every index in bucket `v` pairs
with every index in bucket `v+k`, and since `p` is non-decreasing the
larger value always sits at the larger index — the pair is automatically
ordered, no `i < j` check needed:

```
ans[k]  =  Σ_v  c[v] · c[v+k]          (k ≥ 1)
```

**Read it as:** the number of substrings with exactly `k` ones is the
overlap of the histogram with a copy of itself slid `k` places.

- `c[v]` — how many prefix indices carry the value `v`
- `Σ_v` — sum over every bucket value `v` from `0` to `S`, where `S` is
  the total number of ones in the whole string

For `k = 0` the two indices land in the **same** bucket and we must not
pair an index with itself or count a pair twice:

```
ans[0]  =  ( Σ_v c[v]² − (n+1) ) / 2
```

**Read it as:** take all ordered same-bucket pairs, drop the `n+1`
self-pairs, halve to make them unordered.

Checking on `1 0 1 1 0`: `ans[1] = 1·2 + 2·1 + 1·2 = 6`,
`ans[2] = 1·1 + 2·2 = 5`, `ans[3] = 1·2 = 2`,
`ans[0] = (1+4+1+4 − 6)/2 = 2`. Total `15 = 5·6/2`. ✔

**Turning the correlation into one FFT.** A correlation is a convolution
with one operand reversed, but there is a shortcut that avoids reversing
anything. Let `C` be the DFT of `c` zero-padded to length `N`:

```
r  =  inverse-DFT( C · conj(C) )      and  r[k] = Σ_v c[v]·c[v+k]
```

**Read it as:** multiplying a spectrum by its own conjugate — that is,
by its squared magnitude — is exactly self-correlation in the index
domain.

- `conj` — complex conjugate: flip the sign of the imaginary part
- `C · conj(C) = |C|²` is **real**, so the middle step costs one
  multiply-add per bin and the inverse transform comes back real

**The steps.**

1. Count `S`, the total ones. Build `c[0 … S]` in one pass over the
   prefix ladder.
2. Pick `N` = the smallest power of two with `N ≥ 2(S+1)`. That padding
   is what stops the circular correlation from wrapping: a wrapped term
   would need `c[v]` with `v ≥ N − S ≥ S + 2`, which is zero.
3. Forward FFT of `c`, replace each bin by `re² + im²`, inverse FFT.
4. `ans[k] = round(r[k])` for `1 ≤ k ≤ S`, fix up `ans[0]` with the
   formula above, and print zeros for `k > S`.

**Invariant.** After step 3, `r[k]` holds the exact integer
`Σ_v c[v]·c[v+k]` perturbed by at most `~10⁻⁴`, so `Math.round`
recovers it exactly.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        String s = io.next();
        int n = s.length();

        int ones = 0;
        for (int i = 0; i < n; i++)
            if (s.charAt(i) == '1') ones++;

        // c[v] = how many of the n+1 prefixes equal v
        int[] c = new int[ones + 1];
        int run = 0;
        c[0]++;                       // the empty prefix p[0] = 0
        for (int i = 0; i < n; i++) {
            if (s.charAt(i) == '1') run++;
            c[run]++;
        }

        int sz = 1;
        while (sz < 2 * (ones + 1)) sz <<= 1;
        double[] re = new double[sz];
        double[] im = new double[sz];
        for (int v = 0; v <= ones; v++) re[v] = c[v];

        fft(re, im, false);
        for (int j = 0; j < sz; j++) {   // spectrum times its conj
            re[j] = re[j] * re[j] + im[j] * im[j];
            im[j] = 0;
        }
        fft(re, im, true);

        StringBuilder sb = new StringBuilder();
        long same = Math.round(re[0]);   // ordered same-bucket pairs
        sb.append((same - (n + 1)) / 2);
        for (int k = 1; k <= n; k++) {
            long v = k <= ones ? Math.round(re[k]) : 0L;
            sb.append(' ').append(v);
        }
        io.println(sb);
        io.flush();
    }

    // iterative radix-2 FFT, roots from one exact table
    static void fft(double[] re, double[] im, boolean inv) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        int half = n >> 1;
        double[] wr = new double[Math.max(1, half)];
        double[] wi = new double[Math.max(1, half)];
        for (int j = 0; j < half; j++) {
            double a = -2.0 * Math.PI * j / n;
            wr[j] = Math.cos(a);
            wi[j] = inv ? -Math.sin(a) : Math.sin(a);
        }
        for (int len = 2; len <= n; len <<= 1) {
            int h = len >> 1, step = n / len;
            for (int i = 0; i < n; i += len) {
                for (int j = 0, k = 0; j < h; j++, k += step) {
                    int p = i + j, q = p + h;
                    double xr = re[q] * wr[k] - im[q] * wi[k];
                    double xi = re[q] * wi[k] + im[q] * wr[k];
                    re[q] = re[p] - xr;
                    im[q] = im[p] - xi;
                    re[p] += xr;
                    im[p] += xi;
                }
            }
        }
        if (inv)
            for (int i = 0; i < n; i++) { re[i] /= n; im[i] /= n; }
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| Two nested loops | `O(n²)` | `O(n)` | `2·10¹⁰` ops → ~200 s, TLE |
| Sliding window per `k` | `O(n²)` | `O(n)` | same arithmetic, still TLE |
| Histogram + FFT | `O(n log n)` | `O(n)` | `N = 2¹⁹`, ~0.1 s, AC |

---

## 7. Gotchas

- **The answers overflow `int`.** `ans[0]` alone can reach
  `n(n+1)/2 ≈ 2·10¹⁰` on the all-zeros string. Every count is a `long`.
- **`k = 0` is not `r[0]`.** `r[0] = Σ c[v]²` counts each index against
  itself and counts every real pair twice. Subtract `n+1`, then halve.
- **Pad to `2(S+1)`, not `S+1`.** With too little padding the circular
  correlation wraps and small `k` picks up garbage from large `k`.
- **Build the twiddle table from `Math.cos` directly.** The common
  trick of multiplying a running root by `w` each step accumulates
  relative error over `2¹⁸` multiplications; with magnitudes near
  `4·10¹⁰` that can move a value by more than `0.5` and `Math.round`
  then lands on the wrong integer. One `cos`/`sin` per table entry costs
  ~20 ms and removes the whole risk.
- **`ones` can be `0`.** Then `c` has length 1 and `sz` must still be
  at least 2 — the `while (sz < 2*(ones+1))` guard handles it, but a
  hand-written `sz = 1` special case usually does not.
- **One line of output, `n+1` numbers.** Build it in a `StringBuilder`;
  `println` per number is trap 2 in the toolkit and TLEs by itself.

---

## 8. Interview angle

- **The probe.** An interviewer gives you LeetCode 930 ("subarrays with
  sum `k`"), you solve it in `O(n)`, and then they say "now all `k`".
  Saying the words *"that is a self-correlation of the prefix histogram,
  so FFT"* is the entire signal they are looking for.
- **The follow-up.** "What if the characters were `0/1/2`?" Then prefix
  sums still work, `c` is still a histogram, and nothing changes — the
  method depends only on prefix differences, not on the alphabet.
- **The precision question.** Expect "why not NTT?". Answer: the results
  exceed `10⁹ + 7`, so a single NTT prime would wrap and you would need
  two primes plus CRT. Doubles carry `2·10¹⁰` exactly (`< 2⁵³`) and the
  error budget above shows rounding is safe, so one real FFT is the
  cheaper correct choice.
- **Transfers to.** Every "count pairs with a given difference, for all
  differences" problem: distance-multiset problems, string matching with
  wildcards, and the `k`-sum-histogram family.
