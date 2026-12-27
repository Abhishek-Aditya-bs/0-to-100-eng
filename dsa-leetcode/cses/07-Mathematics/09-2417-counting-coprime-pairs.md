# 09. Counting Coprime Pairs

> **CSES 2417** · [Task page](https://cses.fi/problemset/task/2417)
> **Difficulty** ★★★★☆ · **Pattern** Möbius inversion over divisors
> **LeetCode cousin** Count Array Pairs Divisible by K — LC 2183
> **Harness** FastIO required

## 1. The problem

Given `n` positive integers, count the unordered pairs `(i, j)` with
`i < j` whose values are **coprime**: `gcd(xᵢ, xⱼ) = 1`. Equal values
are still separate elements — two copies of `5` are two indices.

**Input.** First line: `n`. Second line: `n` integers `x₁ … xₙ`.
**Output.** One integer: the number of coprime pairs.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁶` |
| Answer size | up to `C(10⁵, 2) ≈ 5·10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8
5 4 20 1 16 17 5 15

Output:
19
```

There are `C(8, 2) = 28` pairs in total; `9` of them share a common
factor (the `5/20`, `5/15`, `4/20`, `4/16`, `20/16` family), leaving
`19` coprime ones.

## 2. What is really being asked

**This is inclusion-exclusion on prime divisors, in a costume.** The
naive reading is "run Euclid on every pair". The useful reading is
"count all pairs, subtract the pairs sharing a prime, add back the
pairs sharing two primes, …".

**What makes it tractable is that `d | x` is cheap in aggregate.** You
cannot afford to ask about a pair, but you *can* afford, for every
`d ≤ 10⁶`, "how many of my numbers are divisible by `d`?" — one
harmonic-sum pass answers all `10⁶` of those questions at once.

**Möbius is the bookkeeping.** The sign pattern `+ − − + …` that
inclusion-exclusion needs *is* the Möbius function `μ` (mu), so the
alternating sum collapses into one loop over `d`.

## 3. Brute force

**The honest first idea.** Two nested loops, `gcd` from Euclid's
algorithm on every pair, increment when it returns `1`.

**Cost.** Time `O(n² log A)` where `A = 10⁶`, space `O(1)`.

```
n = 10⁵  ⇒  n²/2 = 5·10⁹ pairs
each pair ≈ 10 Euclid steps  ⇒  5·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~500 s  ⇒  TLE (limit 1.00 s)
```

**The obvious repair does not save it.** Deduping values and
weighting by multiplicity helps only if values repeat — the adversary
hands you `10⁵` *distinct* numbers and the pair count is unchanged.
That is a constant-factor trick, not an algorithm.

## 4. Optimal approach

**Step 0 — the Möbius function.** For a positive integer `d`:

```
μ(1) = 1
μ(d) = (−1)^k   if d = p₁·p₂·…·p_k, distinct primes
μ(d) = 0        if any prime appears squared in d
```

**Read it as:** squarefree numbers get `+1` or `−1` by the parity of
their prime count; anything divisible by a square gets `0`.

- `k` — the count of distinct primes in `d`
- "squarefree" — no prime divides `d` twice: `6`, `10`, `30` are in;
  `4`, `12`, `18` are out

**Step 1 — the one theorem we need.** For every integer `m ≥ 1`:

```
Σ  μ(d)  =  1  if m = 1
d|m         0  if m > 1
```

**Read it as:** summing `μ` over the divisors of `m` is a perfect
indicator for "`m` equals 1". Check it on `m = 12`:

```
┌────┬───┬───┬───┬───┬────┬────┬─────┐
│ d  │ 1 │ 2 │ 3 │ 4 │ 6  │ 12 │ Σ   │
│ μ  │+1 │−1 │−1 │ 0 │ +1 │ 0  │  0  │
└────┴───┴───┴───┴───┴────┴────┴─────┘
```

Zero, as promised. For `m = 1` the only divisor is `1`, sum `1`.

**Step 2 — swap the two sums.** Plug the indicator in and reverse the
order of summation:

```
answer = Σ  [gcd(xᵢ,xⱼ) = 1]  =  Σ    Σ      μ(d)
        i<j                     i<j  d | gcd

       = Σ  μ(d) · C(cnt[d], 2)
         d
```

**Read it as:** instead of asking each pair which divisors it shares,
ask each divisor how many pairs it covers. `cnt[d]` is how many input
values are multiples of `d`, and `C(c, 2) = c(c−1)/2`.

- `[P]` — Iverson bracket, `1` when `P` holds and `0` otherwise
- `d | gcd` — `d` runs over divisors of `gcd(xᵢ, xⱼ)`, i.e. exactly
  the `d` with `d | xᵢ` **and** `d | xⱼ`, which is `C(cnt[d], 2)`
  pairs for each `d`

**Worked numeric example — the multiset `{2, 3, 4}`.**

```
┌───┬──────┬────────┬─────────────┐
│ d │ μ(d) │ cnt[d] │ μ·C(cnt,2)  │
├───┼──────┼────────┼─────────────┤
│ 1 │  +1  │   3    │ +3          │
│ 2 │  −1  │ 2 (2,4)│ −1          │
│ 3 │  −1  │   1    │  0          │
│ 4 │   0  │   1    │  0          │
└───┴──────┴────────┴─────────────┘
                     total = 2
```

By hand: `(2,3)` coprime ✓, `(2,4)` gcd 2 ✗, `(3,4)` coprime ✓ — two
pairs. The formula agrees.

**Step 3 — computing `cnt[d]` for all `d` at once.** Bucket the input
into `freq[v]`, then for each `d`, sum
`freq[d] + freq[2d] + freq[3d] + …`. Over all `d` that is
`A/1 + A/2 + … ≈ A·ln A ≈ 1.4·10⁷` additions — the harmonic sum, the
same budget as a divisor sieve. And `μ(d) = 0` on the `≈ 39 %` of `d`
that are not squarefree, so skipping those is free speed.

**Invariant.** When the loop finishes, every pair has been counted
`Σ_{e | gcd} μ(e)` times — which is `1` for coprime pairs and `0` for
everything else.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int A = 1_000_001;   // exclusive upper bound

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] freq = new int[A];
        for (int i = 0; i < n; i++) freq[io.nextInt()]++;

        int[] mu = linearSieveMobius();

        long ans = 0;
        for (int d = 1; d < A; d++) {
            if (mu[d] == 0) continue;     // squarefree only
            long c = 0;
            for (int m = d; m < A; m += d) c += freq[m];
            ans += mu[d] * (c * (c - 1) / 2);
        }
        io.println(ans);
        io.flush();
    }

    // linear sieve: each composite is struck once, by its
    // smallest prime factor
    static int[] linearSieveMobius() {
        int[] mu = new int[A];
        int[] pr = new int[80000];    // 78498 primes below 10^6
        boolean[] comp = new boolean[A];
        int pc = 0;
        mu[1] = 1;
        for (int i = 2; i < A; i++) {
            if (!comp[i]) { pr[pc++] = i; mu[i] = -1; }
            for (int j = 0; j < pc; j++) {
                long v = (long) pr[j] * i;
                if (v >= A) break;
                int x = (int) v;
                comp[x] = true;
                if (i % pr[j] == 0) { mu[x] = 0; break; }
                mu[x] = -mu[i];       // one more distinct prime
            }
        }
        return mu;
    }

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

| Approach | Time | Space | Verdict at n = 10⁵ |
|---|---|---|---|
| Pairwise gcd | `O(n² log A)` | `O(1)` | ~500 s, TLE |
| Möbius + multiples | `O(A log A)` | `O(A)` | ~10⁷ ops, ~0.15 s |

`A = 10⁶` is the value bound, and it — not `n` — sets the cost. The
algorithm is the same speed for `n = 1` and `n = 10⁵`.

## 7. Gotchas

- **`ans` and `c` must be `long`.** `C(10⁵, 2) ≈ 5·10⁹` exceeds
  `Integer.MAX_VALUE`, and so does the intermediate `c·(c−1)`.
  Declaring `c` as `int` and writing `(c*(c-1))/2` overflows silently.
- **Value `1` is coprime with everything, including another `1`.**
  Two copies of `1` form a valid pair (`gcd(1,1) = 1`). A "skip
  duplicates" optimisation gets this wrong.
- **Size the sieve by the value bound, not by `n`.** `10⁶ + 1` slots,
  because `xᵢ` can be exactly `10⁶` and the loop indexes `freq[10⁶]`.
- **The linear sieve's `break` is load-bearing.** When
  `i % pr[j] == 0`, the number `pr[j]·i` carries `pr[j]` twice, so
  `μ = 0`; breaking there is what strikes every composite exactly once
  and keeps the sieve `O(A)`.
- **Do not build `μ` by trial-factorising each `d`.** It works but
  costs an extra `log` factor and is easy to botch under time
  pressure. The linear sieve hands you `μ` for free.

## 8. Interview angle

- **What is probed:** can you turn "property of a pair" into "sum over
  a shared structure"? Iterating over the *divisor* rather than the
  *pair* is the entire signal.
- **The follow-up:** "now count pairs with `gcd = g` for every `g`."
  Answer: `exact[g] = C(cnt[g],2) − Σ_{k≥2} exact[k·g]`, filled in
  descending `g`. That is Möbius inversion done by hand. Know both
  forms — they cost the same, and one will feel natural on the day.
- **The trap they set:** they suggest deduplicating values "to make it
  fast". Push back with `10⁵` distinct primes, where dedupe changes
  nothing.
- **Transfers to:** LC 2183 (Count Array Pairs Divisible by K) and
  LC 1819 (Number of Different Subsequences GCDs) — divisor-bucket
  problems wearing a pair-counting mask.
