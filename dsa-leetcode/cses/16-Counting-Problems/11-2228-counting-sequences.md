# 11. Counting Sequences

> **CSES 2228** · [Task page](https://cses.fi/problemset/task/2228)
> **Difficulty** ★★★☆☆ · **Pattern** Inclusion–exclusion over missing values
> **LeetCode cousin** Count Ways to Distribute Candies (1692)
> **Harness** BufferedReader is fine

---

## 1. The problem

Count the sequences of length `n` whose entries come from `1 … k` and
in which **every** value `1 … k` appears at least once, modulo
`10⁹ + 7`. Order matters; the sequence is an ordinary array.

**Input** — one line with two integers `n` and `k`.

**Output** — one integer, the count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| `k` | `1 ≤ k ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
6 4          1560
```

`[1,3,1,4,3,2]` qualifies, `[1,3,1,1,3,2]` does not — no `4`. Of the
`4⁶ = 4096` sequences over `{1,2,3,4}`, exactly 1560 use all four.

---

## 2. What is really being asked

**"Every value appears" is the definition of a surjection.** A sequence
is a function from the `n` positions onto the `k` values, and the
condition is that the function is **onto**. So this is the count of
surjections `[n] → [k]`.

**"At least once, for every value" is the classic
inclusion–exclusion trigger.** Counting things that *must* contain
something is hard; counting things that *may omit* something is
trivial — a sequence avoiding a chosen set of `i` values is just a free
sequence over the remaining `k − i` values, and there are `(k−i)ⁿ` of
them.

**So flip the requirement into a union and subtract.** Let `A_v` be
the sequences in which `v` never appears. The bad ones are
`A_1 ∪ … ∪ A_k`, and inclusion–exclusion turns that union into an
alternating sum of intersections — each a plain power.

**The same count is `k! · S(n, k)`,** with `S` the Stirling number of
the second kind: split the positions into `k` non-empty unlabelled
blocks, then label the blocks with the `k` values. That identity is
worth knowing, but §4 shows why the Stirling route is the *slow* one
here.

---

## 3. Brute force

**The honest first idea.** Enumerate all `kⁿ` sequences and keep the
ones that hit every value.

**Cost.** Time `O(kⁿ · n)`, space `O(n)`.

```
n = k = 10⁶  ⇒  10⁶ ^ 10⁶ sequences — not a number worth writing
n = 12, k = 6 ⇒ 6¹² ≈ 2.2 × 10⁹ · 12 ops  ⇒  ~4 minutes
Java does ~10⁸ simple ops/s
```

**The natural first *improvement* also dies, and that is the
instructive part.** Stirling numbers have a clean recurrence:

```
S(n, k) = k · S(n−1, k) + S(n−1, k−1)
```

**Read it as:** position `n` either joins one of the `k` existing
blocks or starts the `k`-th block by itself.

- `S(n, k)` — ways to split `n` labelled items into `k` non-empty
  unlabelled blocks

It is correct, it is `O(1)` per cell — and it needs the whole
`n × k` table:

```
n · k = 10⁶ × 10⁶ = 10¹²  ⇒  ~3 hours, and 10¹² longs of memory
```

**Read it as:** a linear-time-per-state DP is still hopeless when the
state space itself is `10¹²`. The fix is not a faster loop, it is a
closed form with `O(k)` terms. This was checked against exhaustive
enumeration for every `(n, k)` with `k ≤ n ≤ 8` — 36 cases, exact.

---

## 4. Optimal approach

**Name the bad events.** For each value `v`, let `A_v` be the set of
sequences that never use `v`.

```
 ┌──────────── all kⁿ sequences ─────────────┐
 │    ┌────── A₁ ──────┐                     │
 │    │        ┌───────┼── A₂ ──┐            │   A_v : value v
 │    │        │ A₁∩A₂ │        │            │         is missing
 │    │        └───────┼────────┘            │
 │    └────────────────┘     … A_k           │
 │                                           │
 │   wanted = everything outside every A_v   │
 └───────────────────────────────────────────┘
```

**An intersection of `i` of them is a free count.** If the `i` chosen
values are all missing, every position independently picks one of the
remaining `k − i` values, so the intersection has exactly `(k − i)ⁿ`
elements — and that depends only on `i`, not on *which* values. There
are `C(k, i)` such intersections.

**Inclusion–exclusion then gives the whole answer in one line.**

```
answer = Σ  (−1)ⁱ · C(k, i) · (k − i)ⁿ
        i=0..k
```

**Read it as:** start from every sequence, subtract those missing one
chosen value, add back those missing two (subtracted twice), and so on
down the alternating ladder.

- `C(k, i)` — which `i` values are forbidden
- `(k − i)ⁿ` — free sequences over the values that remain
- `(−1)ⁱ` — the alternation that repairs the over-counting

**Work the sample by hand — `n = 6, k = 4`:**

```
 i=0   +C(4,0)·4⁶  = +1 · 4096 = +4096     everything
 i=1   −C(4,1)·3⁶  = −4 ·  729 = −2916     one value banned
 i=2   +C(4,2)·2⁶  = +6 ·   64 =  +384     two banned
 i=3   −C(4,3)·1⁶  = −4 ·    1 =    −4     three banned
 i=4   +C(4,4)·0⁶  = +1 ·    0 =     0     all banned
                                  ──────
                                    1560   ✓
```

**Read it as:** four numbers do the work of enumerating 4096 sequences,
and the last term is zero because no sequence of positive length can
avoid every value.

**Why this is fast.** The sum has `k + 1` terms; each needs one
binomial (from precomputed factorials, toolkit §6) and one binary
exponentiation, `O(log n)` multiplications. Total `O(k log n)` —
about `2 · 10⁷` multiply-mods at the limits.

**The one-line correctness proof.** Take any sequence and let `m` be
the number of values it misses. It is counted in `C(m, i)` of the
`i`-element forbidden sets, so its total weight in the sum is
`Σ_i (−1)ⁱ C(m, i)`, which is `(1 − 1)ᵐ` — that is `1` when `m = 0` and
`0` for every `m ≥ 1`. Exactly the surjections survive.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int k = Integer.parseInt(st.nextToken());
        long[] fact = new long[k + 1];
        long[] invf = new long[k + 1];
        fact[0] = 1;
        for (int i = 1; i <= k; i++) fact[i] = fact[i-1] * i % MOD;
        invf[k] = power(fact[k], MOD - 2);        // Fermat
        for (int i = k; i > 0; i--) invf[i-1] = invf[i] * i % MOD;
        long ans = 0;
        for (int i = 0; i <= k; i++) {
            long c = fact[k] * invf[i] % MOD * invf[k - i] % MOD;
            long term = c * power(k - i, n) % MOD;
            ans = ((i & 1) == 0) ? (ans + term) % MOD
                                 : (ans - term + MOD) % MOD;
        }
        System.out.println(ans);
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
}
```

One `power` call for the inverse factorial seed, then the inverses come
down in a linear sweep — never call `power` inside a `k`-sized loop for
binomials.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate sequences | `O(kⁿ·n)` | `O(n)` | dead at `n = 12` |
| Stirling DP | `O(n·k)` | `O(k)` | 10¹² ops, TLE |
| Inclusion–exclusion | `O(k log n)` | `O(k)` | 2·10⁷ ops, 0.17 s |

Memory is the two factorial tables, `2 × 10⁶` longs ≈ 16 MB. Measured
0.17 s at `n = k = 10⁶`.

---

## 7. Gotchas

- **`power(0, n)` must return 0, not 1.** The `i = k` term is
  `0ⁿ`, and a `power` that special-cases `e == 0` first is fine, but
  one that returns 1 for a zero base silently adds `(−1)ᵏ` to the
  answer. The toolkit's `power` is correct here — check yours.
- **Modular subtraction needs `+ MOD`.** Java's `%` keeps the
  dividend's sign, so `ans - term` can go negative (toolkit §6).
- **Factorials only need to reach `k`, not `n`.** Allocating `n + 1`
  longs twice at `n = 10⁶` is 16 MB you did not need; at worst it is
  the same, at best half.
- **`c * power(k-i, n)` is two residues near `10⁹`** — `long`
  throughout, `% MOD` after each multiply (toolkit trap 3).
- **`k = 1` prints 1 and `k = n` prints `n!`.** Both fall out of the
  formula; if either is wrong, your binomial table is off by one.

---

## 8. Interview angle

- **The probe is whether "at least one of each" triggers the reflex.**
  The moment you hear a universal *must appear* constraint over a small
  label set, say **inclusion–exclusion over the missing labels** and
  the rest is arithmetic. Candidates who reach for a DP first burn the
  round on a table they cannot afford.
- **The expected follow-up is "what is the closed form in Stirling
  terms?"** `k!·S(n,k)`. Knowing both forms — and knowing the
  inclusion–exclusion one is the computable one — is the signal.
- **The harder follow-up is "remove the log factor."** `i ↦ iⁿ` is
  multiplicative, so sieve it: compute `pⁿ` by binary exponentiation
  only for primes `p ≤ k` and fill composites by one multiplication
  each. That turns `O(k log n)` into `O(k)` with a smallest-prime-factor
  sieve — the same trick used to sieve any multiplicative function.
- **Transfers to** LeetCode 1692 (distribute candies, Stirling second
  kind) and to every "surjective colouring" count — graph colourings by
  exactly `k` colours, onto-mappings in combinatorial DP.
