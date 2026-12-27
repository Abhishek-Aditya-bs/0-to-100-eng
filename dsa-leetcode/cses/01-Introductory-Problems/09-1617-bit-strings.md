# 09. Bit Strings

> **CSES 1617** · [Task page](https://cses.fi/problemset/task/1617)
> **Difficulty** ★☆☆☆☆ · **Pattern** Modular binary exponentiation
> **LeetCode cousin** Pow(x, n) — LC 50
> **Harness** BufferedReader is fine

## 1. The problem

Count how many bit strings of length `n` exist. A bit string is a
sequence of `n` characters, each of which is `0` or `1`. The count
explodes, so the answer is reported modulo `10⁹ + 7`.

**Input.** One line with a single integer `n`.

**Output.** One integer: the number of bit strings of length `n`,
taken modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3

Output:
8
```

The eight strings of length 3 are `000 001 010 011 100 101 110 111` —
every position independently picks one of two symbols, so the count is
`2 · 2 · 2 = 8`, and `8 < 10⁹ + 7` so the modulo changes nothing.

## 2. What is really being asked

**The counting part is one line.** Each of the `n` positions is an
independent binary choice, so the multiplication principle gives `2ⁿ`.
There is no combinatorial subtlety here at all — no ordering rule, no
forbidden pattern, no adjacency constraint.

**The modulus is the actual problem.** At `n = 10⁶` the true answer
`2¹⁰⁰⁰⁰⁰⁰` has about `301 030` decimal digits. It does not fit in a
`long`, it does not fit in a `double`, and printing it is not what was
asked. The exercise is: compute `2ⁿ mod (10⁹ + 7)` without ever
building the giant number.

**So this is a modular-exponentiation problem in a counting costume.**
The whole file is really about one reusable routine — `power(b, e, m)`
— which you will paste again in every counting problem in this folder.
Learn it here, where the surrounding logic is trivial.

## 3. Brute force

**The honest first idea.** Take the statement literally: generate
every bit string and count them. Recurse over positions, at each one
branch into `0` and `1`, increment a counter at depth `n`.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)` for the recursion stack.

```
n = 30   ⇒  2³⁰ ≈ 1.07·10⁹ strings
n = 10⁶  ⇒  2¹⁰⁰⁰⁰⁰⁰ strings
Java does ~10⁸ simple ops/s
         ⇒ n = 30 already needs ~30 s  ⇒  TLE (limit 1.00 s)
```

The count itself has more digits than there are atoms in the universe,
so no amount of hardware rescues enumeration. It dies around `n = 25`.

**The next idea, which actually passes.** Do not enumerate — multiply.
Start at `1` and double `n` times, reducing mod `10⁹ + 7` after every
doubling:

```
r = 1
repeat n times:  r = r * 2 % MOD
```

That is `O(n) = 10⁶` multiplications, comfortably inside 1.00 s. **Be
honest in an interview: this linear loop is an accepted solution for
this problem.** The reason to keep reading is that it is the only
version that stops working the moment `n` grows — and `n ≤ 10¹⁸` is a
one-character edit to the statement.

## 4. Optimal approach

**The key algebraic fact.** Modular reduction commutes with
multiplication:

```
(a · b) mod m = ((a mod m) · (b mod m)) mod m
```

**Read it as:** you may take the remainder at any point during a chain
of multiplications and the final remainder is unchanged.

- `a`, `b` — any non-negative integers
- `m` — the modulus, here `10⁹ + 7`

So the numbers never need to grow past `m`, and we are free to
restructure the multiplication order however we like.

**The restructuring: square instead of step.** Write the exponent in
binary. `2¹³` with `13 = 1101₂` decomposes as

```
2¹³ = 2⁸ · 2⁴ · 2¹          (bits 3, 2 and 0 are set)
```

Each factor on the right is the previous square, so `13` doublings
collapse into `4` squarings plus `3` multiplies into the result.

**Worked trace — `2¹³`, modulus large enough that nothing wraps:**

```
┌──────┬──────┬────────────┬───────────────┬─────────┐
│ step │ bit  │ base b     │ result r      │ e left  │
├──────┼──────┼────────────┼───────────────┼─────────┤
│ init │  —   │ 2          │ 1             │ 13      │
│  1   │  1   │ 2 → 4      │ 1·2      = 2  │  6      │
│  2   │  0   │ 4 → 16     │ 2             │  3      │
│  3   │  1   │ 16 → 256   │ 2·16     = 32 │  1      │
│  4   │  1   │ 256 → …    │ 32·256 = 8192 │  0      │
└──────┴──────┴────────────┴───────────────┴─────────┘
```

`2¹³ = 8192` ✓ — four iterations instead of thirteen.

**The steps.**

1. Set `r = 1`, `b = 2`, `e = n`.
2. While `e > 0`: if the low bit of `e` is set, fold `b` into `r`.
3. Square `b` — it now represents the next power of two exponent.
4. Shift `e` right by one, consuming that bit.
5. Reduce mod `10⁹ + 7` after every single multiplication.

**Invariant.** At the top of each loop iteration,
`r · b^e ≡ 2ⁿ (mod m)`. The loop only ever moves a factor from the
`b^e` half into `r`, so when `e` hits `0` the invariant reads
`r ≡ 2ⁿ`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final long MOD = 1_000_000_007L;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        System.out.println(power(2, n, MOD));
    }

    // b^e mod m using binary exponentiation, O(log e)
    static long power(long b, long e, long m) {
        long r = 1;
        b %= m;
        while (e > 0) {
            if ((e & 1) == 1) r = r * b % m;  // bit set: fold in
            b = b * b % m;                    // next power of 2
            e >>= 1;
        }
        return r;
    }
}
```

`r` and `b` are `long` because `b * b` reaches `(10⁹)² = 10¹⁸`, which
fits a signed `long` (`< 9.2·10¹⁸`) but overflows `int` by nine orders
of magnitude.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Enumerate strings | `O(2ⁿ · n)` | `O(n)` | Hopeless past n ≈ 25 |
| Linear doubling | `O(n)` | `O(1)` | Accepted, ~10⁶ ops |
| Binary exponentiation | `O(log n)` | `O(1)` | Accepted, 20 steps |

## 7. Gotchas

- **`int` overflow in the multiply.** `r * b` with both near `10⁹`
  needs `long`. Declaring `r` as `int` and writing `r = r * b % MOD`
  silently wraps and produces a plausible-looking wrong answer.
- **`Math.pow` is a trap.** It returns `double`, which carries 53 bits
  of mantissa — exact only up to `2⁵³`. `Math.pow(2, 60)` is already a
  rounded value, and `% MOD` on a `double` is meaningless here.
- **`BigInteger.modPow` works but is slower and boxes.** It is the
  right call in production Java; in a judge context the hand-rolled
  `power` is ~20 primitive multiplies and allocates nothing.
- **Trim the input line.** CSES lines can carry a trailing `\r` on
  some setups; `Integer.parseInt` throws on it. `.trim()` is free.
- **`n ≥ 1` per the constraints,** so you never hit `2⁰`. The code
  handles `e = 0` correctly anyway — it returns `1`.

## 8. Interview angle

- **What is probed:** whether you reach for `Math.pow`. A candidate who
  writes `(long) Math.pow(2, n) % MOD` has revealed they do not think
  about floating-point precision, which matters far beyond puzzles.
- **The follow-up:** "now `n ≤ 10¹⁸`." The linear loop dies instantly;
  binary exponentiation does not change at all. That is the whole
  reason to learn the `O(log n)` version on a problem where `O(n)`
  already passes.
- **The second follow-up:** "count bit strings of length `n` with no
  two adjacent ones." That is Fibonacci, and the same squaring trick
  applied to a 2×2 matrix gives it in `O(log n)`. Binary exponentiation
  generalises to any associative operation.
- **Transfers to:** LC 50 (Pow(x, n)), LC 372 (Super Pow), and every
  modular-combinatorics problem where you need `inv(a) = a^(m-2)`.
