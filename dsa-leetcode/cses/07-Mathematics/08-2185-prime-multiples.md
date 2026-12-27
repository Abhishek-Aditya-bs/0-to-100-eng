# 08. Prime Multiples

> **CSES 2185** · [Task page](https://cses.fi/problemset/task/2185)
> **Difficulty** ★★★☆☆ · **Pattern** Inclusion-exclusion over subsets
> **LeetCode cousin** Ugly Number III (LC 1201) — the same
> inclusion-exclusion count, hard-wired to exactly three divisors
> **Harness** BufferedReader is fine (two lines of input)

---

## 1. The problem

Given `n` and `k` distinct primes `a₁ … a_k`, count how many integers
in `1, 2, …, n` are divisible by at least one of the primes.

**Input.** First line `n` and `k`; second line the `k` primes.
**Output.** One integer: the count.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10¹⁸` |
| `k` | `1 ≤ k ≤ 20` |
| `aᵢ` | `2 ≤ aᵢ ≤ n`, distinct primes |
| Time limit | 1.00 s |

**Example.**

```
Input
20 2
2 5

Output
12
```

The twelve are `2,4,5,6,8,10,12,14,15,16,18,20`. Note `10` and `20`
are divisible by both primes but are counted once each — that
double-counting is the entire problem.

---

## 2. What is really being asked

**`n = 10¹⁸` means you never iterate over the numbers.** But `k ≤ 20`
means `2²⁰ ≈ 10⁶`, a number *begging* to be iterated over. One
quantity out of reach, another suspiciously at the edge of a million:
the algorithm is a subset enumeration over the small one.

**Counting multiples of one prime is free:** exactly `⌊n/p⌋` of them
in `[1, n]`. So is counting several — `x` is divisible by every prime
in `S` exactly when `∏S` divides `x`, since distinct primes are
coprime.

```
⌊20/2⌋ = 10      ⌊20/5⌋ = 4      ⌊20/(2·5)⌋ = 2
10 + 4 = 14, but the answer is 12
```

**Read it as:** adding the per-prime counts double-counts exactly the
numbers divisible by both — `10` and `20` — so the two must be
subtracted back out once.

**Inclusion-exclusion is the exact correction, at every depth.**

```
|A₁ ∪ … ∪ A_k| = Σ (−1)^(|S|+1) · ⌊n / ∏S⌋   over all S ≠ ∅
```

**Read it as:** add every single prime's count, subtract every pair's,
add back every triple's, and so on — the sign alternates with the size
of the subset.

- `A_i` — the set of multiples of `aᵢ` inside `[1, n]`
- `∏S` — the product of the primes chosen in subset `S`
- `|S|` — how many primes are in `S`; odd sizes add, even sizes
  subtract

---

## 3. Brute force

**The honest first idea: test every integer.** Loop `x` from `1` to
`n`, count it if any `aᵢ` divides it — twenty `%` per number.

**Cost.** Time `O(n · k)`, space `O(1)`.

```
n · k = 10¹⁸ × 20 = 2 × 10¹⁹ modulo operations
Java does ~10⁸ simple ops/s  ⇒  ~6·10¹¹ s  ⇒  ~20 000 years
                              ⇒  TLE (limit 1.00 s)
```

**Read it as:** not "slow" — physically impossible. Any solution whose
cost mentions `n` at all is finished before it starts; the cost may
only mention `k`.

**The near-miss is what people actually submit.** Adding `⌊n/aᵢ⌋` and
subtracting every pair `⌊n/(aᵢaⱼ)⌋` is right for `k = 2` and wrong
from `k = 3`: a number divisible by three primes is added three times,
subtracted three times, and counted zero. The sum must run to depth
`k`.

---

## 4. Optimal approach

Two primes, drawn as sets, is the whole idea in miniature:

```
      multiples of 2 (10)          multiples of 5 (4)
      ┌────────────────────────┐
      │  2  4  6  8  12  14    │
      │  16  18    ┌───────────┼──────────┐
      │            │  10   20  │   5  15  │
      │            └───────────┼──────────┘
      └────────────────────────┘
          10  +  4  −  2  =  12
                     ▲
                 |A ∩ B| = ⌊20 / (2·5)⌋
```

**Every non-empty subset is one term.** Enumerate them with a
depth-`k` recursion that takes or skips each prime; the leaves of that
binary tree are the `2ᵏ − 1` subsets.

**The product is what overflows, and the guard is a division.** With
20 primes near `10¹⁸` each, `∏S` blows past a `long` instantly. Never
multiply first and check afterwards:

```
   take a[i] only if   prod ≤ n / a[i]      (integer division)
   because             prod ≤ ⌊n/a⌋  ⟺  prod · a ≤ n
```

**Read it as:** ask whether the multiplication *would* stay under `n`
before doing it. If it would not, the subset contributes `⌊n/∏S⌋ = 0`
— and so does every superset of it, so the whole subtree is pruned.

- the equivalence holds because `⌊n/a⌋ · a ≤ n < (⌊n/a⌋ + 1) · a`
- pruning is also the speed story: real inputs visit far fewer than
  `2²⁰` nodes

**The steps.**

1. Recurse over primes `0 … k−1` carrying `prod` and `bits`, the
   count of primes taken so far.
2. At depth `k`, if `bits > 0`, add `⌊n/prod⌋` when `bits` is odd and
   subtract it when `bits` is even.
3. Branch "skip" always; branch "take" only when `prod ≤ n / a[i]`.

**Invariant.** Every node of the recursion has `prod ≤ n`, so `prod`
never overflows and `⌊n/prod⌋ ≥ 1` — the pruned branches are exactly
the terms that are zero.

**Worked trace, `n = 20`, primes `2, 5`:**

```
  {}      bits 0            skipped, not a term
  {5}     prod 5   → +4
  {2}     prod 2   → +10
  {2,5}   prod 10  → −2
                      ans = 4 + 10 − 2 = 12  ✓
```

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static int k;
    static long n;
    static long[] a;
    static long ans;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringBuilder all = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null)
            all.append(line).append(' ');
        StringTokenizer st = new StringTokenizer(all.toString());
        n = Long.parseLong(st.nextToken());
        k = Integer.parseInt(st.nextToken());
        a = new long[k];
        for (int i = 0; i < k; i++)
            a[i] = Long.parseLong(st.nextToken());

        dfs(0, 1, 0);
        System.out.println(ans);
    }

    // take or skip each prime; prune once the product passes n
    static void dfs(int i, long prod, int bits) {
        if (i == k) {
            if (bits > 0) {
                long t = n / prod;                // multiples of prod
                ans += (bits & 1) == 1 ? t : -t;  // odd +, even −
            }
            return;
        }
        dfs(i + 1, prod, bits);                   // skip a[i]
        if (prod <= n / a[i])                     // prod*a[i] <= n
            dfs(i + 1, prod * a[i], bits + 1);    // take a[i]
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Test every integer | `O(n k)` | `O(1)` | 2·10¹⁹ ops, TLE |
| Pairs only | `O(k²)` | `O(1)` | fast and wrong from k=3 |
| Inclusion-exclusion | `O(2ᵏ)` | `O(k)` | ≤ 10⁶ nodes, AC |

`2²⁰ ≈ 10⁶` leaves, one division each, depth `20` — measured at
0.05 s on the worst case. `n` never appears in the cost.

---

## 7. Gotchas

- **`prod * a[i]` overflows silently — guard with division.** Two
  primes near `10¹⁸` already overflow a `long`, and Java wraps to a
  negative that then *passes* a naive `prod <= n` test. Test the
  quotient, never the product.
- **The sign depends on subset size, not tree depth.** Carry a `bits`
  counter (or `Integer.bitCount(mask)` in the loop version); a flipped
  parity inverts the answer.
- **Skip the empty subset:** `bits > 0` is not cosmetic, since the
  empty product is `1` and would add a spurious `⌊n/1⌋ = n`.
- **`long` everywhere, the accumulator included.** The answer is
  `≤ 10¹⁸`, but the positive terms can total ~`5·10¹⁸` before the
  subtractions land — inside a signed `long`, with less headroom than
  you would guess (toolkit trap 3).
- **Recursion depth is `k ≤ 20`** — no stack trick needed; trap 5
  only bites at `10⁵`-deep recursion.

---

## 8. Interview angle

- **What is probed:** whether `k ≤ 20` instantly reads as "`2ᵏ`
  subsets". That constraint is a signature shared by bitmask DP,
  meet-in-the-middle and inclusion-exclusion.
- **The follow-up:** "what if they are not primes?" Replace the
  product with `lcm(S)`, since `x` is divisible by all of `S` exactly
  when `lcm(S) | x`. The overflow guard matters even more there.
- **The deeper follow-up:** "count integers coprime to all of them" —
  that is `n` minus this answer, and for `S = primes of n` it is
  Euler's totient `φ(n) = n ∏ (1 − 1/p)`. The same alternating sum is
  Mobius inversion in a hat: `Σ μ(d)·⌊n/d⌋`.
- **Transfers to:** LC 1201, LC 878, and every "at least one of"
  count whose events overlap.
