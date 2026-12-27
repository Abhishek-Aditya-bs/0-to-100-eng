# 14. Square Subsets

> **CSES 3193** · [Task page](https://cses.fi/problemset/task/3193)
> **Difficulty** ★★★★☆ · **Pattern** GF(2) rank of parity vectors
> **LeetCode cousin** Count the Number of Square-Free Subsets (2572)
> **Harness** BufferedReader is fine — `n ≤ 5000`

---

## 1. The problem

Given an array of `n` integers, count the subsets whose **product is a
perfect square**. The empty subset counts: its product is 1. Print the
answer modulo `10⁹ + 7`.

**Input** — line 1: `n`. Line 2: `n` integers `x_1 … x_n`.

**Output** — one integer.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| `x_i` | `1 ≤ x_i ≤ 5000` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
4            4
2 2 3 6
```

The four subsets are `{}` (product 1), `{x₁, x₂}` (product 4),
`{x₁, x₃, x₄}` (product 36) and `{x₂, x₃, x₄}` (product 36). Subsets
are distinguished by **index**, so the two copies of `2` give two
different answers.

---

## 2. What is really being asked

**Classify it first: this is linear algebra over GF(2) wearing a
number-theory costume.** It is not a DP problem and not a
combinatorics-formula problem. Its home is [13 — Bitwise Operations]
— the XOR-basis family — with a factorisation pre-pass borrowed from
[07 — Mathematics].

**The translation.** An integer is a perfect square exactly when every
prime in its factorisation has an **even** exponent. Multiplying
integers adds exponents. So throw away everything except the exponent
*parities*: map each `x_i` to a vector over the 669 primes below 5000,
with a `1` wherever the exponent is odd.

**Under that map, "multiply" becomes "XOR".** Adding two exponents and
keeping the parity is exactly XOR of the parity bits. The product of a
subset is a square exactly when the XOR of the chosen vectors is the
zero vector.

**Now the question has a one-line answer.** "How many subsets of a set
of GF(2) vectors XOR to zero?" is the **kernel** of a linear map, and
rank–nullity sizes it without enumerating anything.

---

## 3. Brute force

**The honest first idea.** Enumerate every subset, multiply, test
squareness with `(long) Math.sqrt(prod)`.

**Cost.** Time `O(2ⁿ · n)`, space `O(1)`.

```
n = 5000  ⇒  2⁵⁰⁰⁰ subsets
2⁵⁰⁰⁰ ≈ 10¹⁵⁰⁵ , and there are ~10⁸⁰ atoms in the universe
⇒ not a complexity problem, a physics problem
```

**Read it as:** subset enumeration is not slow here, it is impossible,
so the answer must come from structure rather than from counting.

**The natural upgrade that also fails — and this is the interesting
one.** The famous small-value cousins cap the values hard: Codeforces
895C allows `x_i ≤ 70` (19 primes) and LeetCode 2572 allows `≤ 30`
(10 primes), so both are solved by a DP over a bitmask of prime
parities. That is the reflex most people reach for here too, and it
is worth naming out loud before killing it:

```
primes below 5000 : π(5000) = 669
mask DP states    : 2⁶⁶⁹ ≈ 10²⁰¹        ⇒ dead
```

- `π(N)` — the count of primes `≤ N`

**Why it dies and what survives.** The mask DP treats the parity
vector as an opaque index. But the vectors live in a **vector space**
of dimension 669, and a subset is exactly a coefficient vector in
GF(2). You do not need to visit the `2⁶⁶⁹` points — you need the
dimension of the span, which costs a single Gaussian elimination.

---

## 4. Optimal approach

Build the parity matrix, one row per array element:

```
   value   prime:  2   3   5        parity vector
   ───────────────────────────────────────────────
     2             1   0   0   →    v₁
     2             1   0   0   →    v₂
     3             0   1   0   →    v₃
     6             1   1   0   →    v₄

   eliminate:
     v₂ ⊕ v₁ = 0          v₂ is dependent
     v₄ ⊕ v₃ ⊕ v₁ = 0     v₄ is dependent
   surviving pivots: v₁ (prime 2), v₃ (prime 3)   ⇒  rank r = 2
```

**Read it as:** two of the four vectors are redundant; the span of all
four is only 2-dimensional.

- `⊕` — XOR, i.e. addition in GF(2)
- *pivot* — the highest prime index where a basis vector has a `1`

**The counting theorem.** Let `φ : GF(2)ⁿ → GF(2)^P` send a subset's
indicator vector to the XOR of the chosen `v_i`. `φ` is linear, its
image has dimension `r` (the rank), so by rank–nullity:

```
answer = | ker φ | = 2^(n − r)
```

**Read it as:** the subsets whose product is a square are exactly the
kernel of a linear map, and a kernel of nullity `n − r` inside GF(2)ⁿ
has `2^(n − r)` elements.

- `ker φ` — the subsets mapping to the zero vector
- `r` — rank of the set of parity vectors, `r ≤ 669`
- `n − r` — the nullity

Check the sample: `2^(4−2) = 4`. Matches.

**Why this is believable without the theorem.** Pick `r` independent
vectors as a basis. The other `n − r` elements can be included or
excluded **freely** — `2^(n−r)` choices — and for each such choice
there is exactly one way to patch the result back to zero using the
basis vectors, because a basis representation is unique. One free
choice set, one forced completion: `2^(n−r)` subsets.

**The algorithm, in steps.**

1. Sieve smallest-prime-factor up to 5000 and index the 669 primes.
2. For each `x_i`, factor it with the sieve and set bit `idx[p]` when
   `p`'s exponent is odd. Store the vector as 11 `long` words.
3. Reduce the vector against the basis: while its top set bit already
   owns a basis vector, XOR them; the top bit strictly drops each
   time, so this terminates in `≤ 669` steps.
4. If the vector is non-zero, it becomes the basis vector for its top
   bit and `r` increases. If it reduced to zero, it was dependent.
5. Print `2^(n−r) mod (10⁹+7)` by binary exponentiation.

**Invariant.** After processing the first `i` elements, `basis` holds a
set of vectors with distinct top bits spanning exactly the same
subspace as `v_1 … v_i`, and `r` is that subspace's dimension.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int MAXV = 5000;

    public static void main(String[] args) throws IOException {
        int[] spf = new int[MAXV + 1];       // smallest prime factor
        for (int i = 2; i <= MAXV; i++) {
            if (spf[i] != 0) continue;
            for (int j = i; j <= MAXV; j += i) {
                if (spf[j] == 0) spf[j] = i;
            }
        }
        int[] idx = new int[MAXV + 1];       // prime -> bit position
        int p = 0;
        for (int i = 2; i <= MAXV; i++) {
            if (spf[i] == i) idx[i] = p++;
        }
        int w = (p + 63) >> 6;               // p = 669 -> w = 11

        FastIO io = new FastIO();
        int n = io.nextInt();
        long[][] basis = new long[p][];      // basis[bit], or null
        long[] v = new long[w];
        int rank = 0;

        for (int t = 0; t < n; t++) {
            int x = io.nextInt();
            Arrays.fill(v, 0L);
            while (x > 1) {                  // odd exponents only
                int q = spf[x], c = 0;
                while (x % q == 0) { x /= q; c++; }
                if ((c & 1) == 1) {
                    int b = idx[q];
                    v[b >> 6] ^= 1L << b;
                }
            }
            int top = top(v, w);
            while (top >= 0 && basis[top] != null) {
                long[] u = basis[top];
                for (int i = 0; i < w; i++) v[i] ^= u[i];
                top = top(v, w);             // strictly smaller now
            }
            if (top >= 0) {
                basis[top] = v.clone();
                rank++;
            }
        }
        io.println(power(2, n - rank));
        io.flush();
    }

    // index of the highest set bit, or -1 when the vector is zero
    static int top(long[] v, int w) {
        for (int i = w - 1; i >= 0; i--) {
            if (v[i] != 0) {
                return (i << 6) + 63
                        - Long.numberOfLeadingZeros(v[i]);
            }
        }
        return -1;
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

---

## 6. Complexity

`P = 669` primes, `W = 11` words per vector, `n ≤ 5000`.

| Approach | Time | Space | Verdict at n = 5000 |
|---|---|---|---|
| Enumerate subsets | `O(2ⁿ n)` | `O(1)` | impossible |
| Mask DP over primes | `O(n · 2^P)` | `O(2^P)` | impossible |
| GF(2) elimination | `O(n · P · W)` | `O(P · W)` | ~0.03 s, AC |

`n · P · W = 5000 · 669 · 11 ≈ 3.7·10⁷` word XORs worst case, and the
true figure is far lower because most vectors reduce to zero quickly.

---

## 7. Gotchas

- **The empty subset is in the count and the formula already has it.**
  `2^(n−r)` includes the all-zero coefficient vector. If a variant
  asks for non-empty subsets, subtract 1 — after the modulo, so
  subtract `1` and add `MOD` before reducing.
- **`2^(n−r)` needs modular exponentiation, not a shift.** `n − r` can
  be 5000; `1L << 5000` is zero.
- **Perfect squares and `x_i = 1` map to the zero vector.** They are
  always dependent, never enter the basis, and each one doubles the
  answer. That is correct, and it is the quickest sanity test: input
  `3 / 1 1 1` must print `8`.
- **Duplicates are distinct subsets.** Do not deduplicate the array —
  `2 2` contributes rank 1 but `n = 2`, giving 2, not 1.
- **Use `long[]` words, not `BitSet` or `HashSet`.** This is trap 6 of
  00-Java-Toolkit.md: 5000 × 669 operations through object machinery
  is the difference between 0.03 s and a TLE.
- **The reduction loop must recompute the top bit each pass.** XORing
  with `basis[top]` clears bit `top`, so the new top is strictly
  smaller — that strict decrease is why the loop terminates.

---

## 8. Interview angle

- **The probe is the translation step.** "Product is a perfect square"
  → "exponent parity vector" → "XOR to zero" → "kernel of a linear
  map". An interviewer wants to hear that chain in one breath; the
  Gaussian elimination afterwards is textbook.
- **The follow-up is "product is a perfect cube".** Same frame, but
  exponents live mod 3, so you are doing linear algebra over GF(3)
  instead of GF(2) — no bit tricks, real modular row reduction, and
  the answer becomes `3^(n−r)`.
- **The second follow-up is constructive**: "print one non-empty
  subset with square product." Now you must track which original
  indices combined into each basis vector — a second `long[]`
  coefficient mask per basis row, the standard XOR-basis extension.
- **Transfers to** LeetCode 2572 (Count the Number of Square-Free
  Subsets — the small-prime mask DP this problem outgrows), and the
  whole XOR-basis family: maximum XOR subset, counting subsets with a
  given XOR, and linear independence over GF(2) in general.
