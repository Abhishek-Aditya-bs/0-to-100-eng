# 11. Binomial Coefficients

> **CSES 1079** · [Task page](https://cses.fi/problemset/task/1079)
> **Difficulty** ★★★☆☆ · **Pattern** Factorial table + Fermat inverse
> **LeetCode cousin** Unique Paths — LC 62
> **Harness** FastIO required

## 1. The problem

Answer `n` independent queries. Each gives `a` and `b`, and asks for
the binomial coefficient

```
C(a, b) = a! / (b! · (a−b)!)
```

modulo `10⁹ + 7`. The true value is astronomical — `C(10⁶, 5·10⁵)`
has about 300 000 digits — so the modulus is the only reason an answer
fits in a machine word.

**Input.** First line: `n`. Then `n` lines, each with `a` and `b`.
**Output.** For each query, `C(a, b) mod 10⁹+7`, one per line.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `a`, `b` | `0 ≤ b ≤ a ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3
5 3
8 1
9 5

Output:
10
8
126
```

`C(5,3) = 10`, `C(8,1) = 8`, `C(9,5) = 126` — all small enough that
the modulus never bites, which is exactly why this sample cannot
catch an overflow bug.

## 2. What is really being asked

**Can you divide modulo a prime?** The formula contains a division,
and `/` does not exist in `ℤ/pℤ` the way you expect. Writing
`fact[a] / fact[b] % MOD` is wrong twice: the numerator already
wrapped, and integer division discards what made the quotient exact.

**The fix is the modular inverse.** `x⁻¹` is the value with
`x · x⁻¹ ≡ 1 (mod p)`; dividing means multiplying by it. Because
`10⁹+7` is prime, Fermat hands you that inverse for free.

**The second half is amortisation.** `10⁵` queries over a shared value
range `≤ 10⁶` is the classic "precompute once, answer in `O(1)`"
shape. All the work belongs in a table built before query one.

- `ℤ/pℤ` — the integers `0 … p−1` with arithmetic wrapped mod `p`

## 3. Brute force

**The honest first idea.** Pascal's triangle, the identity every
interview starts from:

```
C(a, b) = C(a−1, b−1) + C(a−1, b)
```

Fill a table row by row. No division, no inverses, no number theory —
the first thing you would say out loud, and correct.

**Cost.** Time `O(a²)`, space `O(a)` with a rolling row.

```
a = 10⁶  ⇒  a²/2 = 5·10¹¹ table cells to fill
Java does ~10⁸ simple ops/s  ⇒  ~5000 s  ⇒  TLE (limit 1.00 s)
```

**The multiplicative formula is also too slow.**

```
C(a, b) = (a/1)·((a−1)/2)·((a−2)/3)·…·((a−b+1)/b)
```

That is `b` terms per query, each needing an inverse. With `b` up to
`10⁶` and `10⁵` queries: `10¹¹` multiplications. Dead.

Both die because they redo work per query, while `a` and `b` are drawn
from a shared range of only `10⁶`. That is the opening.

## 4. Optimal approach

**Step 1 — Fermat's little theorem.** For a prime `p` and any `x` not
divisible by `p`:

```
x^(p−1) ≡ 1  (mod p)        so     x · x^(p−2) ≡ 1
```

**Read it as:** `x^(p−2) mod p` **is** the inverse of `x`. One binary
exponentiation, `O(log p) ≈ 30` multiplications, and division mod `p`
becomes multiplication.

- `p` — here `10⁹ + 7`, prime, which is the only reason this works
- `x⁻¹` — written `inv(x)` in `00-Java-Toolkit.md` §6

**Worked numeric example — `C(5,3)` mod 13**, checkable by hand:

```
5!  = 120 ≡ 120 − 9·13 = 3   (mod 13)
3!  = 6,    2! = 2,   6·2 = 12
12 ≡ −1 (mod 13),  so inv(12) = −1 ≡ 12
answer = 3 · 12 = 36 ≡ 36 − 2·13 = 10   (mod 13)
```

And `C(5,3) = 10` exactly — the inverse did the division that `/`
could not.

**Step 2 — build the tables once.** Two arrays of length `10⁶ + 1`:

```
fact[0] = 1
fact[i] = fact[i−1] · i           mod p     forward
invFact[A−1] = inv(fact[A−1])               ONE power call
invFact[i−1] = invFact[i] · i     mod p     backward
```

**Read it as:** `1/(i−1)! = i/i!`, so walking the inverse factorials
*downwards* costs one multiplication each instead of a fresh
exponentiation.

```
┌─────────────────────────────────────────────────────┐
│ naive:  10⁶ calls to inv() = 10⁶ × 30 = 3·10⁷ mults │
│ ours:   1 call + 10⁶ mults = 1.0·10⁶ mults          │
└─────────────────────────────────────────────────────┘
```

A 30× saving on setup, and the reason every competitive template
writes this pattern the same way.

**Step 3 — each query is three lookups, two multiplications.**

```
C(a, b) = fact[a] · invFact[b] · invFact[a−b]   mod p
```

**Invariant.** After the build loops, `fact[i] ≡ i!` and
`invFact[i] ≡ (i!)⁻¹` mod `p` for every `i ≤ 10⁶`; each query reads
three already-correct cells and never touches modulus logic again.

**Why no factorial is ever zero mod p.** `p = 10⁹+7` exceeds `10⁶`,
so no factor of `10⁶!` is a multiple of `p` and every `fact[i]` is
invertible. Swap in a small modulus and this silently breaks.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int A = 1_000_001;   // exclusive bound

    public static void main(String[] args) throws IOException {
        long[] fact = new long[A];
        long[] invFact = new long[A];
        fact[0] = 1;
        for (int i = 1; i < A; i++) fact[i] = mul(fact[i - 1], i);

        invFact[A - 1] = inv(fact[A - 1]);   // one power call
        for (int i = A - 1; i > 0; i--) {
            invFact[i - 1] = mul(invFact[i], i);
        }

        FastIO io = new FastIO();
        int n = io.nextInt();
        while (n-- > 0) {
            int a = io.nextInt();
            int b = io.nextInt();
            long r = mul(fact[a], mul(invFact[b], invFact[a - b]));
            io.println(r);
        }
        io.flush();
    }

    // ---------- toolkit section 6 helpers ----------
    static long mul(long x, long y) { return x * y % MOD; }

    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;
            b = b * b % m;
            e >>= 1;
        }
        return r;
    }

    // valid because MOD is prime (Fermat)
    static long inv(long a) { return power(a, MOD - 2, MOD); }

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

| Approach | Time | Space | Verdict at a = 10⁶ |
|---|---|---|---|
| Pascal's triangle | `O(a²)` | `O(a)` | ~5000 s, TLE |
| Per-query product | `O(n·b)` | `O(1)` | ~10¹¹ mults, TLE |
| Factorial tables | `O(A + n)` | `O(A)` | ~3·10⁶ ops, ~40 ms |

Setup is `2·10⁶` multiplications plus one `power`; each query is two
multiplications. Memory is two `long[10⁶]` arrays, 16 MB.

## 7. Gotchas

- **`fact[]` must be `long`, and `mul` must reduce immediately.** Two
  values just under `10⁹` multiply to just under `10¹⁸`, which fits a
  `long` — but only if no second multiply stacks up before the `%`.
- **Never write `fact[a] / fact[b]`.** Integer division mod `p` is
  meaningless: `fact[a]` already wrapped, so the quotient is not the
  binomial coefficient. This is *the* defining mistake here.
- **`invFact[A-1]` needs `fact[A-1]` already filled.** Swap the loops
  and you call `inv(0)`, which returns `0`, and every answer prints
  `0`.
- **Guard `b > a` if you reuse this.** CSES guarantees `b ≤ a`, so
  `invFact[a-b]` is safe here — copy-paste elsewhere and it indexes
  negative and throws.
- **The sample proves nothing.** All three answers are under `130`.
  Test `a = 10⁶, b = 5·10⁵` (expect `996692777`) before trusting it.

## 8. Interview angle

- **What is probed:** do you know division mod `p` means multiplying
  by an inverse, and can you say *why* `x^(p−2)` is that inverse?
  "Fermat, because the modulus is prime" in one sentence is the
  signal.
- **The follow-up:** "what if the modulus is not prime?" Fermat dies;
  use extended Euclid (works whenever `gcd(x, m) = 1`) or Euler with
  `φ(m)`. Naming Fermat as the special case `φ(p) = p − 1` is the
  answer they want. (`φ` — Euler's totient.)
- **The second follow-up:** "`a` reaches `10¹⁸`, modulus stays small."
  That is Lucas's theorem — split `a` and `b` into base-`p` digits and
  multiply the per-digit binomials.
- **Transfers to:** LC 62 (Unique Paths) is `C(m+n−2, m−1)`, and every
  "count paths / distributions / committees mod `10⁹+7`" problem
  reuses this exact two-array preamble.
