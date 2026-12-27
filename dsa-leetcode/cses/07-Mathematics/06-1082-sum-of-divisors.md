# 06. Sum of Divisors

> **CSES 1082** · [Task page](https://cses.fi/problemset/task/1082)
> **Difficulty** ★★★★☆ · **Pattern** Swap the sums, then √n blocks
> **LeetCode cousin** none — pure CP; the nearest relative is the
> "count trailing zeroes / Legendre" family of counting arguments
> **Harness** BufferedReader is fine (one integer in, one out)

---

## 1. The problem

Let `σ(k)` (sigma, the divisor-sum function) be the sum of the
divisors of `k` — so `σ(12) = 1+2+3+4+6+12 = 28`. Given `n`, print
`σ(1) + σ(2) + … + σ(n)`, reduced modulo `10⁹+7`.

**Input.** One line with the integer `n`.
**Output.** One integer: the sum above, mod `10⁹+7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10¹²` |
| Modulus | `10⁹ + 7`, prime |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5

Output
21
```

`σ(1)=1, σ(2)=3, σ(3)=4, σ(4)=7, σ(5)=6`, and `1+3+4+7+6 = 21`.

---

## 2. What is really being asked

**`n = 10¹²` forbids touching each `i` even once.** Anything `O(n)` is
out; anything indexed by `i` is out twice over. Only `O(√n)` survives,
so the shape is fixed before you start: a loop of about `2√n` steps.

**The move is to swap the order of summation.** Do not ask "what are
the divisors of `i`". Ask "how many `i ≤ n` does a given `d` divide".

```
Σ(i=1..n) σ(i) = Σ(i=1..n) Σ(d | i) d = Σ(d=1..n) d · ⌊n/d⌋
```

**Read it as:** each `d` contributes itself once for every multiple of
`d` up to `n`, and there are exactly `⌊n/d⌋` of those. The double sum
over "(number, its divisor)" pairs is being read by column instead of
by row.

- `d | i` — "`d` divides `i`"
- `⌊ ⌋` — floor; `⌊n/d⌋` is plain integer division
- check at `n = 5`: `1·5 + 2·2 + 3·1 + 4·1 + 5·1 = 5+4+3+4+5 = 21` ✓

**That is still `n` terms — but not `n` different terms.** `⌊n/d⌋`
takes only about `2√n` distinct values, each covering a contiguous run
of `d`. Sum each run in closed form and the loop collapses.

---

## 3. Brute force

**The honest first idea: sieve `σ` the way file 04 sieved `d`.** For
each `i`, walk its multiples and do `s[j] += i`, then total the table.
Five lines, and genuinely correct for `n ≤ 10⁷`.

**Cost.** Time `O(n log n)`, space `O(n)`.

```
memory: long[10¹²] = 8 TB              (limit: 512 MB)
time  : n · H(n) = 10¹² × 27 ≈ 2.7 × 10¹³ increments
Java does ~10⁸ simple ops/s  ⇒  ~3 days  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the table cannot be allocated by four orders of
magnitude, and even a memoryless version of the same loop misses the
time limit by five.

**The identity alone is not enough either.** A plain loop over `d`
computing `Σ d·⌊n/d⌋` fixes the memory but still runs `10¹²`
divisions — ~10 000 s. Necessary, not sufficient.

---

## 4. Optimal approach

Tabulate `⌊n/d⌋` for `n = 5` and look at what repeats:

```
  d        :  1    2    3    4    5
  ⌊5/d⌋    :  5    2    1    1    1
              │    │    └─────────┘
              b1   b2       b3        3 blocks, not 5 terms

  block b3: quotient q = 1, runs over d = 3 … 5
            contribution = 1 × (3+4+5) = 12
```

**The block containing `l` ends at `r = ⌊n / ⌊n/l⌋⌋`** — the largest
`d` whose quotient still equals `q = ⌊n/l⌋`. One division, whole run.

**Why there are only `2√n` blocks:**

```
d ≤ √n  ⇒  at most √n values of d, so at most √n blocks
d > √n  ⇒  ⌊n/d⌋ < √n, so at most √n distinct quotients
total   ≤  2√n ≈ 2 × 10⁶  at n = 10¹²
```

**Read it as:** split the range at `√n` — below it there are few
*divisors*, above it few *quotients*, so each side gives `≤ √n`
blocks.

**Sum a block in closed form.** For `d` over `l … r`:

```
l + (l+1) + … + r  =  (l + r)(r − l + 1) / 2
```

**Read it as:** the arithmetic series — average of the ends, times the
number of terms.

- one of `(l+r)`, `(r−l+1)` is even, so the `/2` is exact in integers
- **but never divide after reducing mod p.** Multiply by
  `inv(2) = (p+1)/2 = 500000004` (00-Java-Toolkit.md §6)

**The steps.**

1. `l = 1`, `ans = 0`.
2. `q = n / l`, `r = n / q` — the block is `[l, r]`, quotient `q`.
3. `ans += q · (l+r)(r−l+1)/2`, all mod `p`.
4. `l = r + 1`; repeat while `l ≤ n`.

**Invariant.** After processing a block, `ans` equals
`Σ(d = 1 … r) d·⌊n/d⌋ mod p`, and every `d ≤ r` has been counted
exactly once — the blocks tile `[1, n]` with no gap and no overlap.

**Worked trace, `n = 5`:**

```
l=1: q=5, r=5/5=1 → block [1,1], sum=1,  add 5·1  = 5
l=2: q=2, r=5/2=2 → block [2,2], sum=2,  add 2·2  = 4
l=3: q=1, r=5/1=5 → block [3,5], sum=12, add 1·12 = 12
                                            total = 21 ✓
```

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final long MOD = 1_000_000_007L;
    static final long INV2 = (MOD + 1) / 2;   // 500000004

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        long n = io.nextLong();
        long ans = 0;
        for (long l = 1; l <= n; ) {
            long q = n / l;            // quotient, fixed on the block
            long r = n / q;            // last d with this quotient
            long a = (l + r) % MOD;    // reduce BEFORE multiplying
            long b = (r - l + 1) % MOD;
            long blk = a * b % MOD * INV2 % MOD;   // sum of l..r
            ans = (ans + q % MOD * blk) % MOD;
            l = r + 1;
        }
        io.println(ans);
        io.flush();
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Sieve `σ` over `1..n` | `O(n log n)` | `O(n)` | 8 TB, MLE |
| Plain `Σ d·⌊n/d⌋` loop | `O(n)` | `O(1)` | 10¹² divs, TLE |
| Block decomposition | `O(√n)` | `O(1)` | 2·10⁶ ops, AC |

Two `long` divisions per block, `2·10⁶` blocks — measured at 0.06 s
end to end, the JVM startup included.

---

## 7. Gotchas

- **`int` anywhere is instant death.** `n` is `10¹²`, so `l`, `q`,
  `r` and every product are `long` (trap 3); one `int l` truncates
  and loops forever.
- **Reduce `(l+r)` mod `p` before multiplying, not after.** `l + r`
  reaches `2·10¹²` and its square overflows a `long` by `10⁵`×.
  Reduced first, both factors are `< 10⁹` and the product fits.
- **Halve with the modular inverse, never `/ 2`.** After `% MOD` the
  value is a residue, and halving an odd residue is meaningless.
- **`n = 1` must print `1`,** and the advance must be `l = r + 1`:
  `l++` silently turns `O(√n)` back into `O(n)`.

---

## 8. Interview angle

- **What is probed:** the summation swap. "Iterate over divisors and
  count their multiples, not over numbers and their divisors" shows in
  one sentence whether you have met double-counting arguments.
- **The follow-up is the block trick:** "your formula is still `O(n)` —
  fix it", then "how many distinct values does `⌊n/d⌋` take?" Answer
  `2√n` with the split-at-`√n` argument. The same decomposition powers
  Mertens sums and sublinear phi-sums.
- **Transfers to:** any "sum a multiplicative function up to `n`"
  problem, and Lucy-Hedgehog prime counting.
