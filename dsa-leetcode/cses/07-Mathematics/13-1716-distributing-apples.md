# 13. Distributing Apples

> **CSES 1716** · [Task page](https://cses.fi/problemset/task/1716)
> **Difficulty** ★★★☆☆ · **Pattern** Stars and bars, one binomial
> **LeetCode cousin** Dice Rolls With Target Sum — LC 1155 (bounded)
> **Harness** BufferedReader is fine

## 1. The problem

There are `n` children and `m` identical apples. Count the ways to
hand out **all** `m` apples. Apples are indistinguishable, children
are distinguishable, and a child may receive zero.

**Input.** One line: two integers `n` and `m`.
**Output.** The number of ways, modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` (children) | `1 ≤ n ≤ 10⁶` |
| `m` (apples) | `1 ≤ m ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3 2

Output:
6
```

With three children and two apples the distributions are
`(2,0,0) (0,2,0) (0,0,2) (1,1,0) (1,0,1) (0,1,1)` — six of them.

## 2. What is really being asked

**Count the non-negative integer solutions of one equation.** Strip
the children and the fruit away and the task is:

```
how many (x₁, …, xₙ) with xᵢ ≥ 0  satisfy  x₁ + … + xₙ = m ?
```

**Order matters, values do not.** Child 1 getting 2 and child 2
getting 0 is a different outcome from the reverse, so these are
*ordered* tuples — that is why the answer is a plain binomial and not
a partition count (which has no closed form).

**The apples being identical is the whole difficulty.** If they were
labelled, the answer would be `nᵐ`: each apple independently picks a
child. Because they are not, the question becomes a placement problem,
and placement problems want a bijection.

## 3. Brute force

**The honest first idea.** A DP over children: `dp[i][j]` = ways to
give `j` apples to the first `i` children. Then

```
dp[i][j] = dp[i−1][j] + dp[i−1][j−1] + … + dp[i−1][0]
```

which collapses to `dp[i][j] = dp[i][j−1] + dp[i−1][j]` — a prefix-sum
rewrite that turns each cell into `O(1)`.

**Cost.** Time `O(n·m)`, space `O(m)` with a rolling row.

```
n = m = 10⁶  ⇒  n·m = 10¹² cell updates
Java does ~10⁸ simple ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**This brute force is worth writing anyway**, because that
`dp[i][j] = dp[i][j−1] + dp[i−1][j]` recurrence *is* Pascal's rule.
Seeing Pascal appear in your own DP table is the hint that the answer
is a single binomial coefficient, and it is the honest way to reach
the formula in an interview if you do not remember it.

## 4. Optimal approach

**Step 1 — the stars-and-bars bijection.** Write the `m` apples as
stars in a row. Insert `n − 1` dividers to cut the row into `n`
ordered groups; group `i` becomes child `i`'s share.

```
n = 3 children  ⇒  n−1 = 2 dividers │
m = 2 apples    ⇒  2 stars ★
4 slots total, choose which 2 hold stars:

  ★ ★ │ │   → (2, 0, 0)
  ★ │ ★ │   → (1, 1, 0)
  ★ │ │ ★   → (1, 0, 1)
  │ ★ ★ │   → (0, 2, 0)
  │ ★ │ ★   → (0, 1, 1)
  │ │ ★ ★   → (0, 0, 2)
                        6 rows = C(4, 2)
```

**Read it as:** every arrangement of `m` stars and `n−1` bars gives
exactly one distribution, and every distribution gives exactly one
arrangement — a bijection, so the two sets have the same size.

- A bar with nothing before it means that child gets `0`
- Two adjacent bars mean the child between them gets `0`
- Nothing is excluded, which is why `xᵢ ≥ 0` and not `xᵢ ≥ 1`

**Step 2 — count the arrangements.** There are `m + n − 1` slots in
the row; choosing which `m` of them hold stars fixes everything else:

```
answer = C(n + m − 1, m) = C(n + m − 1, n − 1)
```

The two forms are equal because choosing the stars is the same as
choosing the bars. Check the sample: `C(3 + 2 − 1, 2) = C(4, 2) = 6` ✓.

**Step 3 — a second check with different shape.** `n = 2`, `m = 3`:
`C(4, 3) = 4`, and by hand `(3,0) (2,1) (1,2) (0,3)` — four. ✓

**Step 4 — evaluate it mod p.** `10⁹+7` is prime, so Fermat's little
theorem gives the inverse and

```
answer = fact[n+m−1] · inv(fact[m]) · inv(fact[n−1])   mod p
```

Only **two** `inv` calls are needed, so unlike `11-1079` there is no
reason to build an `invFact` array — that saves 16 MB.

**Invariant.** `fact[i] ≡ i! (mod p)` for every `i ≤ n+m−1`; the
factorial table is the only state, and it is built once, forward, in
a single pass.

**If a child had to get at least one apple**, substitute `yᵢ = xᵢ − 1`
to get `y₁ + … + yₙ = m − n` with `yᵢ ≥ 0`, giving `C(m − 1, n − 1)`.
Worth rehearsing — it is the follow-up.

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
        int m = Integer.parseInt(st.nextToken());

        // need factorials up to n+m-1, so length n+m
        int size = n + m;
        long[] fact = new long[size];
        fact[0] = 1;
        for (int i = 1; i < size; i++) {
            fact[i] = mul(fact[i - 1], i);
        }

        long ans = mul(fact[n + m - 1],
                       mul(inv(fact[m]), inv(fact[n - 1])));
        System.out.println(ans);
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
}
```

Input is two integers, so `BufferedReader` is not a risk here; the
`10⁶`-step factorial loop is the entire runtime.

## 6. Complexity

| Approach | Time | Space | Verdict at n = m = 10⁶ |
|---|---|---|---|
| Pascal DP | `O(n·m)` | `O(m)` | 10¹² updates, TLE |
| Stars and bars | `O(n + m)` | `O(n + m)` | 2·10⁶ ops, ~25 ms |

Space is one `long[2·10⁶]`, 16 MB — comfortable inside 512 MB, but
note that a second array of the same size would double it.

## 7. Gotchas

- **The table must reach `n + m − 1`, not `max(n, m)`.** Sizing it at
  `10⁶ + 1` passes the sample and throws
  `ArrayIndexOutOfBoundsException` on the first big test.
- **`n = 1` makes `fact[n-1] = fact[0]`.** That must be `1`, so
  initialise `fact[0]` before the loop. The answer for one child is
  `C(m, m) = 1`, which is the cheapest sanity check you have.
- **`long` for `fact`, always.** `fact[i-1] * i` with an `int[]` wraps
  around `i = 13`, and `% MOD` on a negative `int` stays negative — a
  wrong answer with no exception.
- **Do not build an `invFact` array here.** Two inverses is `60`
  multiplications total; a second `long[2·10⁶]` costs 16 MB for
  nothing.
- **`C(n+m−1, m)` and `C(n+m−1, n−1)` are the same number.** If you
  derive one and the editorial shows the other, you have not made a
  mistake — they are complementary choices of the same `n+m−1` slots.

## 8. Interview angle

- **What is probed:** can you construct a bijection? Stars and bars is
  the canonical "map a hard set onto an easy set" argument, and being
  able to *draw* it in ten seconds is the signal — not reciting
  `C(n+m−1, m)`.
- **The follow-up:** "every child must get at least one apple."
  Substitute `yᵢ = xᵢ − 1` and the same formula gives `C(m−1, n−1)`.
  If they instead say "at most `k` apples each", the substitution
  fails and you need inclusion-exclusion over which children overflow.
- **The second follow-up:** "now the apples are distinguishable." The
  answer jumps to `nᵐ`, computed with one binary exponentiation.
  Knowing which of the two models a question means is half of most
  combinatorics interviews.
- **Transfers to:** LC 1155 (Dice Rolls With Target Sum) is the
  bounded version where the closed form dies and DP is correct — a
  useful pairing, because it shows where the formula stops working.
