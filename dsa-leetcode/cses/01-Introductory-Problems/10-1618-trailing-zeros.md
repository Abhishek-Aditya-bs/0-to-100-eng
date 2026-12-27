# 10. Trailing Zeros

> **CSES 1618** · [Task page](https://cses.fi/problemset/task/1618)
> **Difficulty** ★★☆☆☆ · **Pattern** Legendre's formula, prime 5
> **LeetCode cousin** Factorial Trailing Zeroes — LC 172
> **Harness** BufferedReader is fine

## 1. The problem

Given `n`, report how many zeros the decimal expansion of `n!` ends
with. Nothing else about `n!` is wanted — not its digits, not its
value, just the length of its tail of zeros.

**Input.** One line with a single integer `n`.

**Output.** One integer: the number of trailing zeros in `n!`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁹` |
| Answer size | up to ~`2.5·10⁸` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
20

Output:
4
```

`20! = 2432902008176640000`, which ends in `0000` — exactly four
zeros before the first non-zero digit `4`.

## 2. What is really being asked

**A trailing zero is a factor of 10.** The number of zeros at the end
of a number is the largest `k` such that `10ᵏ` divides it. Since
`10 = 2 · 5`, the question becomes: how many disjoint `(2, 5)` pairs
can you pull out of the prime factorisation of `n!`?

**So the answer is `min(count of 2s, count of 5s)`.** And those two
counts are wildly unbalanced. Among `1…n`, every second number
contributes a `2` but only every fifth contributes a `5`. The twos are
never the constraint, so the answer is simply **the exponent of 5 in
`n!`**.

**That reduces the whole problem to one prime-counting question.** No
factorial is ever computed. This is the standard "exponent of prime
`p` in `n!`" routine — Legendre's formula — dressed up as a decimal
trivia question. It reappears in every problem that asks for a
binomial coefficient modulo a prime power.

## 3. Brute force

**The honest first idea.** Say it out loud: "compute `n!` with
`BigInteger`, turn it into a string, count trailing zeros."

**Cost.** Time `O(n)` big-integer multiplies, each on a number with
`Θ(n log n)` bits, so `O(n² log n)` bit operations. Space `O(n log n)`.

```
n = 10⁹  ⇒  n! has ~8.6·10⁹ decimal digits
         ⇒  ~3.6 GB just to store the number
Memory limit is 512 MB  ⇒  dead before the clock matters
```

It fails on memory at `n ≈ 10⁵`, long before it fails on time.

**The second idea, still too slow.** Skip the factorial; walk `i` from
`1` to `n` and divide out every factor of 5 from each `i`, summing the
count. Correct, `O(1)` memory, and it is the version most people write
first:

```
for i in 1..n:  while i % 5 == 0:  zeros++, i /= 5
```

**Cost.** Time `O(n)`, about `10⁹` loop iterations plus the modulo.

```
n = 10⁹  ⇒  ≥ 10⁹ iterations, each with a division
Java does ~10⁸ simple ops/s  ⇒  ~20 s  ⇒  TLE (limit 1.00 s)
```

This one is genuinely close — an `O(n)` scan at `n = 10⁹` is only
about 20× over budget, which is exactly the kind of gap that tempts
people into micro-optimising a doomed approach. It cannot be rescued.

## 4. Optimal approach

**Stop counting per number; count per power of five.** Ask instead:
how many of `1…n` are divisible by 5? By 25? By 125?

```
multiples of 5   in 1..n  =  ⌊n/5⌋      each gives ≥ 1 five
multiples of 25  in 1..n  =  ⌊n/25⌋     each gives 1 EXTRA five
multiples of 125 in 1..n  =  ⌊n/125⌋    each gives 1 more, …
```

**Read it as:** a number divisible by `5ᵏ` but not `5ᵏ⁺¹` is counted
once in each of the first `k` rows, so it contributes exactly `k` —
which is precisely its true exponent of 5.

- `⌊x⌋` — floor, i.e. integer division discarding the remainder
- The rows terminate as soon as `5ᵏ > n`, because `⌊n/5ᵏ⌋ = 0`

**Worked trace — `n = 30`, so `30!`:**

```
┌──────┬──────────┬───────┬──────────────────────────────┐
│ 5ᵏ   │ ⌊30/5ᵏ⌋  │ adds  │ which numbers got counted    │
├──────┼──────────┼───────┼──────────────────────────────┤
│ 5    │ 6        │ 6     │ 5 10 15 20 25 30             │
│ 25   │ 1        │ 1     │ 25  (its second five)        │
│ 125  │ 0        │ stop  │ —                            │
└──────┴──────────┴───────┴──────────────────────────────┘
                    total = 7
```

Check by hand: `5,10,15,20,30` give one five each (5 fives) and `25`
gives two, so `5 + 2 = 7` ✓. And `30!` does end in seven zeros.

**A second check where the second row matters — `n = 20`:**
`⌊20/5⌋ = 4`, `⌊20/25⌋ = 0`, total `4`, matching the sample.

**The steps.**

1. Set `zeros = 0` and `p = 5`.
2. While `p ≤ n`: add `n / p` (integer division) to `zeros`.
3. Multiply `p` by 5 and repeat.
4. Print `zeros`.

**Invariant.** After processing power `5ᵏ`, `zeros` equals the number
of `(value, level)` pairs with `level ≤ k` where `5^level` divides
that value — which converges to the exact exponent of 5 in `n!` once
`5ᵏ` exceeds `n`.

**Why `min` never bites.** The same formula for `p = 2` gives
`⌊n/2⌋ + ⌊n/4⌋ + …`, and `⌊n/2ᵏ⌋ ≥ ⌊n/5ᵏ⌋` term by term. The twos
strictly dominate, so the fives are always the binding constraint.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        long n = Long.parseLong(br.readLine().trim());

        long zeros = 0;
        // p is long on purpose: 5^14 = 6103515625 > Integer.MAX
        for (long p = 5; p <= n; p *= 5) {
            zeros += n / p;
        }
        System.out.println(zeros);
    }
}
```

The loop runs `⌊log₅ 10⁹⌋ = 12` times at the maximum `n`. There is no
array, no allocation, and no recursion — it is a dozen divisions.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁹ |
|---|---|---|---|
| BigInteger factorial | `O(n² log n)` | `O(n log n)` | MLE at n ≈ 10⁵ |
| Strip 5s from each i | `O(n)` | `O(1)` | ~20 s, TLE |
| Legendre's formula | `O(log₅ n)` | `O(1)` | 12 divisions |

## 7. Gotchas

- **`int p = 5; p *= 5` overflows.** `5¹³ = 1 220 703 125` still fits
  an `int`, but the next step wraps to a *negative* number, `p <= n`
  stays true, and the loop adds garbage forever. Declare `p` as
  `long`. This is the single bug that kills most submissions here.
- **Do not write `for (int k = 1; ; k++) zeros += n / Math.pow(5,k)`.**
  `Math.pow` returns `double`; at `5¹³` the division is no longer
  exact and you get off-by-one answers for large `n`.
- **Counting twos as well is wasted work, not a bug.** Taking
  `min(twos, fives)` gives the same answer — but it doubles the code
  for zero benefit, and an interviewer will ask you to prove the `min`
  is always the five count anyway.
- **`n = 1…4` must print `0`.** The loop body never executes because
  `5 > n`, and `zeros` stays `0`. Verify this rather than assuming it.
- **The answer can exceed `2³¹`? No — but keep `long` anyway.** At
  `n = 10⁹` the answer is about `2.5·10⁸`, safely inside `int`. Using
  `long` costs nothing and removes the need to check.

## 8. Interview angle

- **What is probed:** can you convert "trailing zeros" into "exponent
  of a prime"? The jump from a decimal-representation question to a
  prime-factorisation question is the whole interview signal. Everyone
  who gets that jump finishes; everyone who does not writes a loop.
- **The follow-up:** "how many trailing zeros does `n!` have in base
  `12`?" Now `12 = 2² · 3`, so you need
  `min(⌊e₂/2⌋, e₃)` where `e_p` is Legendre's count for prime `p`.
  That forces you to state the general formula rather than the
  memorised "divide by 5" recipe.
- **The second follow-up:** "compute `C(n, k) mod p` for huge `n`."
  Legendre's formula is how you detect whether the binomial is `0`
  mod a prime power, which is the entry point to Kummer's theorem
  and Lucas's theorem.
- **Transfers to:** LC 172 (Factorial Trailing Zeroes) and LC 793
  (Preimage Size of Factorial Zeroes Function), which binary-searches
  on exactly this function.
