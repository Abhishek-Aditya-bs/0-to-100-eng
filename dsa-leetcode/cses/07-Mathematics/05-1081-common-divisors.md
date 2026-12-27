# 05. Common Divisors

> **CSES 1081** · [Task page](https://cses.fi/problemset/task/1081)
> **Difficulty** ★★★☆☆ · **Pattern** Count multiples, scan d downward
> **LeetCode cousin** Greatest Common Divisor of Strings (LC 1071) —
> shares only the gcd idea; the counting trick has no LC twin
> **Harness** FastIO required

---

## 1. The problem

Given an array of `n` positive integers, pick two **distinct
positions** so that the gcd of the two values is as large as possible,
and print that gcd.

**Input.** First line `n`; second line `n` integers `x₁ … x_n`.
**Output.** One integer: the maximum gcd over all pairs.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5
3 14 15 7 9

Output
7
```

`gcd(14, 7) = 7`. No other pair beats it: `gcd(3, 9) = 3`,
`gcd(15, 3) = 3`, and every remaining pair is coprime.

---

## 2. What is really being asked

**Stop thinking about pairs.** There are `2·10¹⁰` of them and you
cannot look at one. Turn the question inside out and ask about a
candidate answer instead:

> *For a fixed `d`, do at least two elements share `d` as a divisor?*

**That reformulation is exact, not an approximation.** The bridge in
both directions:

```
gcd(a, b) = g   ⇒  d = g divides both a and b
d | a and d | b ⇒  gcd(a, b) is a multiple of d, so gcd(a, b) ≥ d
```

**Read it as:** "some pair has gcd exactly `d`" and "some pair is both
divisible by `d`" are not the same statement, but the *largest* `d`
satisfying the second one is the answer to the first — because that
largest `d` cannot be beaten, and it is itself achieved.

- `|` means "divides": `7 | 14` reads "7 divides 14"
- the second line is why scanning `d` **downward** and stopping at the
  first hit is correct: a hit at `d` is already the maximum

**And "how many elements are divisible by `d`" is cheap in bulk.** Not
per element — per `d`, by walking `d, 2d, 3d, …` through a frequency
table of the values. That is the same harmonic sweep as file 04.

---

## 3. Brute force

**The honest first idea: every pair, Euclid on each.** Two nested
loops, `gcd(x[i], x[j])`, keep the max. Nobody will fault the logic.

**Cost.** Time `O(n² log A)`, space `O(1)`, with `A = 10⁶`.

```
pairs = n(n−1)/2 = 2·10⁵ × 2·10⁵ / 2 = 2 × 10¹⁰
each gcd ≈ 20 modulo steps
Java does ~10⁸ simple ops/s  ⇒  ~4000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** even at one nanosecond per pair — impossible — the
pair loop alone would take 20 seconds. No constant factor rescues an
`n²` scan at `2·10⁵`.

**The tempting half-fix also fails.** Deduplicating first helps only
if the array has few distinct values; the worst case has `2·10⁵`
distinct ones and the pair count barely moves.

---

## 4. Optimal approach

Build `cnt[v]` = how many array elements equal `v`. Then sweep `d`
from `10⁶` down, summing `cnt` over the multiples of `d`:

```
  values present:   3    7    9   14   15
                    ─────────────────────
  d = 15 :                        15        → 1  keep going
  d = 14 :                   14             → 1
  d = 10 :  (nothing)                       → 0
  d =  9 :            9                     → 1
  d =  8 :  (nothing)                       → 0
  d =  7 :       7           14             → 2  ◀ stop, answer 7
```

**The first `d` (going down) whose multiples hold two or more elements
is the answer.** Everything above it was already ruled out.

**Cost of the sweep.** For each `d` the inner walk is `⌊A/d⌋` steps:

```
Σ(d = 1 … A) A/d  =  A · H(A)  ≈  A · ln A
A = 10⁶  ⇒  10⁶ × 14.4 ≈ 1.4 × 10⁷ array reads
```

**Read it as:** the same harmonic bound as the divisor sieve — the
whole downward sweep costs about as much as one pass of file 04's
table build, roughly 15 ms.

- `H(A)` — the `A`-th harmonic number, `≈ ln A ≈ 14` at a million
- the worst case is an answer of `1`, which forces the full sweep;
  a large answer exits early and costs far less

**The steps.**

1. `cnt[v]++` for every array element — **counts, not flags**.
2. For `d = 10⁶` down to `1`, sum `cnt[d] + cnt[2d] + cnt[3d] + …`.
3. The moment that sum reaches `2`, print `d` and stop.

**Invariant.** When the sweep is about to test `d`, every value above
`d` has been proved to divide at most one array element — so any `d`
that passes the test is the global maximum.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int MAX = 1_000_001;      // values up to 1e6

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] cnt = new int[MAX];
        for (int i = 0; i < n; i++) cnt[io.nextInt()]++;

        int ans = 1;                       // d = 1 always works
        for (int d = MAX - 1; d >= 2; d--) {
            int seen = 0;
            // stop the walk as soon as two elements are found
            for (int m = d; m < MAX && seen < 2; m += d)
                seen += cnt[m];
            if (seen >= 2) { ans = d; break; }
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
| All pairs + Euclid | `O(n² log A)` | `O(1)` | 2·10¹⁰ pairs, TLE |
| Downward multiple sweep | `O(n + A log A)` | `O(A)` | 1.4·10⁷ ops, AC |

`A = 10⁶` is the value bound. Note the cost no longer depends on `n`
beyond the single read pass — the algorithm is driven by the value
range, not the array length.

---

## 7. Gotchas

- **Use counts, not a `boolean[] present`.** On input `4 4` the flag
  version sees one `4`, never reaches two, and prints `1`; the correct
  answer is `4`. Duplicates are legal and this is the test that
  catches a rushed submission.
- **Cap the inner walk at two.** Without `seen < 2` in the loop
  condition the sweep still passes, but you lose the early exit that
  makes large answers nearly free.
- **Array size is `10⁶ + 1`.** A value of exactly `10⁶` is legal and
  indexes the last slot.
- **Scan downward, not upward.** Upward means tracking a running
  maximum over the whole range — correct, but it throws away the
  "first hit wins" exit and always pays the full `1.4·10⁷`.
- **Start `ans = 1` and stop the loop at `d ≥ 2`.** Since `n ≥ 2`,
  `d = 1` always has two multiples, so it is the guaranteed floor.

---

## 8. Interview angle

- **What is probed:** whether you can replace "search over pairs" with
  "test a candidate answer". That inversion — fix the answer, ask a
  yes/no question about it — is the same move as binary-search-on-the-
  answer, minus the monotone search.
- **The follow-up:** "count the pairs with gcd *exactly* `g`". Now you
  need `f(d)` = pairs both divisible by `d` (a binomial `C(c, 2)`),
  then subtract the multiples: `exact(d) = f(d) − Σ exact(kd)`. That
  is Mobius inversion done by hand, sweeping `d` downward again.
- **The scaling follow-up:** "values up to `10¹²`". The table dies;
  you factorise each value and count over its `≤ 6720` divisors with
  a hash map instead.
- **Transfers to:** every "sum over divisors / multiples" problem —
  divisor sums, coprime-pair counting, and the whole Mobius family.
