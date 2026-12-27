# 04. Counting Divisors

> **CSES 1713** · [Task page](https://cses.fi/problemset/task/1713)
> **Difficulty** ★★☆☆☆ · **Pattern** Harmonic sieve precomputation
> **LeetCode cousin** Four Divisors (LC 1390) — same divisor-counting
> core, one-shot instead of batched
> **Harness** FastIO required

---

## 1. The problem

Given `n` integers, print how many divisors each one has. For example
`18` has six: `1, 2, 3, 6, 9, 18`.

**Input.** First line `n`; then `n` lines, one integer `x` each.
**Output.** `n` lines, the divisor count of each `x`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `x` | `1 ≤ x ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
3
16
17
18

Output
5
2
6
```

`16 = 2⁴` has divisors `1, 2, 4, 8, 16`; `17` is prime so it has only
`1` and itself; `18 = 2·3²` has the six listed above.

---

## 2. What is really being asked

**Two numbers govern this problem: `10⁵` queries against a value range
of only `10⁶`.** The queries vastly outnumber the *distinct possible
answers*. That ratio is the entire hint — answer every possible
question once, up front, and turn each query into an array read.

**The theorem, if you want the per-number version.** Write
`x = p₁^e₁ · p₂^e₂ · … · p_k^e_k`. A divisor is built by choosing an
exponent for each prime independently, anywhere from `0` to `eᵢ`:

```
d(x) = (e₁ + 1)(e₂ + 1) … (e_k + 1)
```

**Read it as:** counting divisors is a product rule over independent
choices — `eᵢ + 1` options for prime `pᵢ`, multiplied together.

- `d(18)`: `18 = 2¹·3²` ⇒ `(1+1)(2+1) = 6` ✓
- `d(16)`: `16 = 2⁴` ⇒ `(4+1) = 5` ✓
- `d(17)`: `17 = 17¹` ⇒ `(1+1) = 2` ✓

**But the batched version does not need factorisation at all.** Flip
the question round: instead of asking "which numbers divide `x`", ask
"which numbers does `i` divide". Every `i` contributes `+1` to each of
its own multiples, and one pass over all `(i, multiple)` pairs fills
the whole table.

---

## 3. Brute force

**The honest first idea: trial division per query.** Loop `i` from `1`
to `√x`; when `i` divides `x`, add `2` to the count — once for `i`,
once for `x/i` — and subtract one at the end if `x` is a perfect
square. Correct and easy to defend.

**Cost.** Time `O(n √x)`, space `O(1)`.

```
n · √x = 10⁵ × 10³ = 10⁸ iterations, each with one `%`
integer division ≈ 20–40 cycles, not 1
  ⇒  roughly 1–3 s in Java  ⇒  TLE or a coin flip (limit 1.00 s)
```

**Read it as:** this is the dangerous kind of brute force — close
enough to pass on a lucky day, which is exactly why it is worth
knowing that `%` is an order of magnitude more expensive than `+`.

Say this out loud in an interview: "`10⁸` *divisions* is not `10⁸`
*operations*." It is the sentence that separates a memorised ops
budget from an understood one.

---

## 4. Optimal approach

Do not factorise anything. Walk the multiples of each `i` and tick:

```
  i = 1 →  1  2  3  4  5  6  7  8 ...   every cell +1
  i = 2 →     2     4     6     8 ...   every 2nd cell +1
  i = 3 →        3        6       ...
  i = 4 →           4           8 ...
  i = 5 →              5          ...
  i = 6 →                 6       ...
          ────────────────────────
  d[]  =  1  2  2  3  2  4  2  4 ...
                       ▲
                       d[6] = 4  (1, 2, 3, 6)
```

**Each column ends up counting the rows that touched it — which is
exactly the number of divisors of that column index.**

**Cost of the whole table.** Row `i` writes `⌊N/i⌋` cells, so the
total is the harmonic sum:

```
Σ(i = 1 … N) N/i  =  N · H(N)  ≈  N · ln N
N = 10⁶  ⇒  10⁶ × 14.4 ≈ 1.4 × 10⁷ increments
```

**Read it as:** the nested loop looks quadratic and is not — the inner
loop shrinks like `N/i`, and the harmonic series `H(N) = 1 + 1/2 + 1/3
+ …` grows only like `ln N ≈ 14` at a million.

- `H(N)` — the `N`-th harmonic number; `ln` is the natural logarithm
- `1.4·10⁷` increments on a primitive `int[]` is ~15 ms in Java

**The steps.**

1. Allocate `int[] d` of size `10⁶ + 1`, all zero.
2. For `i = 1 … 10⁶`, for `j = i, 2i, 3i, …` up to `10⁶`: `d[j]++`.
3. Read each query `x` and print `d[x]`.

**Invariant.** After row `i` of the sieve, `d[j]` holds the number of
divisors of `j` that are `≤ i`. After the last row, every divisor of
every `j` has been counted exactly once.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MAX = 1_000_001;      // x <= 1e6, inclusive

    public static void main(String[] args) throws IOException {
        int[] d = new int[MAX];
        for (int i = 1; i < MAX; i++)
            for (int j = i; j < MAX; j += i)
                d[j]++;                    // i is a divisor of j

        FastIO io = new FastIO();
        int n = io.nextInt();
        while (n-- > 0) io.println(d[io.nextInt()]);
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

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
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
| Trial division per query | `O(n √x)` | `O(1)` | 10⁸ divisions, TLE risk |
| SPF sieve + factorise | `O(X + n log x)` | `O(X)` | AC, more code |
| Harmonic sieve | `O(X log X + n)` | `O(X)` | 1.4·10⁷ ops, AC |

`X = 10⁶` is the value bound, not the query count. The sieve pays a
fixed ~15 ms regardless of `n`, then each query is one array read.

---

## 7. Gotchas

- **Build the table before reading input, not lazily per query.** A
  memoised `HashMap<Integer,Integer>` cache looks clever and loses —
  boxing in the hot path is toolkit trap 6, and the worst case still
  factorises `10⁵` distinct values.
- **Size the array `MAX + 1`, not `MAX`.** `x` can be exactly `10⁶`;
  an array of `1_000_000` throws on the very last legal value, and
  that test exists.
- **`int` is correct here — resist widening.** The largest divisor
  count below `10⁶` is `240` (at `720720`), so `int` is generous and
  `long[]` would double the memory for nothing.
- **`d[1] = 1`, not `0`.** The sieve gets this right for free; a
  hand-rolled "count proper divisors then add one" does not.
- **One `StringBuilder`, one flush.** `10⁵` `println` calls is toolkit
  trap 2 and will eat more time than the entire sieve.

---

## 8. Interview angle

- **What is probed:** recognising that the *value range* is the size
  that matters, not the query count. "Precompute over the value
  domain, then answer in `O(1)`" is a reusable move — the same one
  behind prefix sums and sieve-of-Eratosthenes preprocessing.
- **The follow-up:** "now give me the *sum* of divisors" (file 06 —
  same sieve shape, `s[j] += i`) or "now `x ≤ 10¹²`" — which kills the
  table and forces Pollard's rho, or trial division by primes up to
  `10⁶` from a sieve.
- **The maths follow-up:** "how large can `d(x)` get?" The answer is
  `O(x^(1/log log x))`, roughly `240` at `10⁶` and `6720` at `10¹⁸` —
  useful because it bounds any algorithm that iterates over divisors.
- **Transfers to:** LC 1390 Four Divisors, LC 204 Count Primes, and
  every "answer many queries over a bounded universe" problem.
