# 01. Counting Bits

> **CSES 1146** · [Task page](https://cses.fi/problemset/task/1146)
> **Difficulty** ★★☆☆☆ · **Pattern** per-bit column counting
> **LeetCode cousin** Number of Digit One (LC 233) — same positional count
> **Harness** BufferedReader is fine

## 1. The problem

Write every integer from `1` to `n` in binary and glue all those strings
together. How many `1` characters did you write in total?

**Input.** A single line with one integer `n`.

**Output.** One integer — the total number of one bits.

| Field | Value | Note |
|---|---|---|
| `n` | `1 ≤ n ≤ 10¹⁵` | `< 2⁵⁰`, so 50 bit columns |
| Time limit | 1.00 s | |
| Memory limit | 512 MB | |
| Answer size | up to `≈ 2.5·10¹⁶` | `long`, never `int` |

**Example**

```
Input
7

Output
12
```

The numbers `1, 10, 11, 100, 101, 110, 111` carry
`1+1+2+1+2+2+3 = 12` one bits, so the answer is `12`.

## 2. What is really being asked

**Stop counting numbers — count columns.** The naive mental model is
"visit each number, add its popcount". That model is a trap, because it
makes the work proportional to `n`. Flip the loop inside out: instead of
walking the rows of the table, walk its **50 bit columns**, and for each
column ask a single question — how many of the values `0…n` have that
bit set?

**Each column is a square wave.** Bit `b` of the counting sequence is
periodic with period `2ᵇ⁺¹`: it is `0` for `2ᵇ` consecutive values, then
`1` for `2ᵇ` consecutive values, forever. That is not a coincidence or a
pattern you have to discover — it is the definition of positional
notation. Bit `b` is exactly `⌊x / 2ᵇ⌋ mod 2`.

**So the whole problem is one division per column.** A periodic 0/1
signal, truncated at `x = n`, has a count you get from a quotient (how
many whole periods fit) and a remainder (how much of the next, partial
period we reached). Fifty columns, fifty divisions, done — the size of
`n` never enters the running time, only its bit length does.

**This is the same move as digit DP**, one level simpler. LC 233 asks
how many digit-`1`s appear in `1…n` in base 10 and is solved by exactly
this per-position quotient/remainder split. Base 2 just makes the
arithmetic prettier.

## 3. Brute force

The honest first sentence in an interview: *"Loop `x` from 1 to `n`,
add `Long.bitCount(x)`, print the sum."* It is correct, it is three
lines, and on this input size it is hopeless.

**Cost.** Time `O(n)`, space `O(1)`.

```
n            = 10¹⁵ iterations
Java         ≈ 10⁸ simple ops per second
10¹⁵ / 10⁸   = 10⁷ s ≈ 116 days      (limit is 1.00 s)
```

Even at one CPU cycle per number — which `popcnt` almost achieves — a
3 GHz core needs `3·10⁵ s ≈ 4 days`. No constant-factor tuning rescues
an `O(n)` loop when `n = 10¹⁵`. The complexity class has to change.

## 4. Optimal approach

Lay the numbers `0…7` out as **columns of bits**, one row per bit
position, and the structure is impossible to miss:

```
  x   :  0  1  2  3  4  5  6  7      every value in [0, 7]
 -----+---------------------------
  b2  :  0  0  0  0  1  1  1  1      period 8  = 4 off, 4 on
  b1  :  0  0  1  1  0  0  1  1      period 4  = 2 off, 2 on
  b0  :  0  1  0  1  0  1  0  1      period 2  = 1 off, 1 on
         └──┘                        one "half" = 2ᵇ values
         └────────┘                  one "block" = 2ᵇ⁺¹ values
```

**Read it as:** column `b` is a square wave of period `2ᵇ⁺¹` whose
second half is the `1`s. Each row is an independent counting problem.

Now count column `b` over the range `[0, n]`:

```
cnt     = n + 1                how many values are in [0, n]
half    = 2ᵇ                   ones inside one period
block   = 2ᵇ⁺¹                 one full period of column b
full    = cnt / block          whole periods that fit
rem     = cnt % block          leftover head of the next period
ones(b) = full · half + max(0, rem − half)
```

**Read it as:** every complete period contributes exactly `2ᵇ` ones, and
the ragged tail contributes only the part of itself that reaches past
the `2ᵇ` leading zeros.

- `cnt` — we count over `[0, n]`, not `[1, n]`; zero has no set bits so
  the answer is unchanged, and `n + 1` makes the periods line up
- `full`, `rem` — integer quotient and remainder of `cnt` by `block`
- `max(0, rem − half)` — stays at zero while the tail is still inside
  the all-zeros first half of the period

**Worked trace, n = 13** (so `cnt = 14`):

```
 b | half block | full rem | ones(b)
---+------------+----------+---------------------
 0 |    1     2 |    7   0 | 7·1 + max(0,-1) =  7
 1 |    2     4 |    3   2 | 3·2 + max(0, 0) =  6
 2 |    4     8 |    1   6 | 1·4 + max(0, 2) =  6
 3 |    8    16 |    0  14 | 0·8 + max(0, 6) =  6
                                       total =  25
```

Checked by hand: the popcounts of `0…13` are
`0,1,1,2,1,2,2,3,1,2,2,3,2,3`, which sum to `25`.

**The steps.**

1. Read `n` as a `long` and set `cnt = n + 1`.
2. For each bit position `b = 0, 1, 2, …` while `2ᵇ ≤ n`:
3. Compute `half = 2ᵇ` and `block = 2ᵇ⁺¹` **as longs**.
4. Add `full · half` for the whole periods, where `full = cnt / block`.
5. Add `max(0, rem − half)` for the partial period, `rem = cnt % block`.
6. Stop as soon as `2ᵇ > n` — every higher column is entirely zero.
7. Print the accumulated `long`.

**Invariant.** After the iteration for bit `b`, `total` equals the exact
number of one bits standing in positions `0…b` across all of `[0, n]`.
Columns never interact, so the loop is a plain sum of independent
answers — which is the whole reason the bit-column view pays off.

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

        long cnt = n + 1;          // values in [0, n]
        long total = 0;

        for (int b = 0; b < 63; b++) {
            long half = 1L << b;   // 1L, not 1: b reaches 49 here
            if (half > n) break;   // column b is all zeros above this
            long block = half << 1;
            long full = cnt / block;
            long rem = cnt % block;
            total += full * half + Math.max(0L, rem - half);
        }

        System.out.println(total);
    }
}
```

The input is one integer, so `BufferedReader` is not merely adequate,
it is the right tool — the FastIO harness in `00-Java-Toolkit.md` exists
for the `n = 2·10⁵` token streams, not for a single line.

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 10¹⁵` |
|---|---|---|---|
| Loop + `Long.bitCount` | `O(n)` | `O(1)` | `~10⁷ s` — hopeless TLE |
| Per-column counting | `O(log n)` | `O(1)` | ~50 divisions, instant |

`O(log n)` here is literally 50 loop iterations. The runtime is
dominated by JVM startup, not by the algorithm.

## 7. Gotchas

- **`1 << b` is an `int` shift.** Java masks the shift distance by 31,
  so `1 << 32` is `1`, not `2³²` — silently wrong, no exception. Write
  `1L << b` for every shift whose distance can exceed 30. This is the
  single most common way this problem is failed.
- **The answer overflows `int` by a factor of ten million.** It reaches
  `≈ 2.5·10¹⁶`; `int` stops at `2.1·10⁹`. Accumulate in `long`, and note
  that `full * half` is a `long × long` product by construction.
- **Count over `[0, n]`, not `[1, n]`.** Using `cnt = n` instead of
  `n + 1` shifts every period by one and quietly loses bits. Zero is
  free to include because it contributes nothing.
- **`max(0, rem − half)` is not decoration.** Drop the `max` and a tail
  that ends inside the zero half contributes a negative count. The
  smallest test that exposes it is `n = 1`: `b = 1` gives
  `rem − half = 2 − 2 = 0`, and `n = 0` would give `−1`.
- **Terminate on `2ᵇ > n`, not on a fixed 64.** Looping to 63 without
  the break still works here, but `1L << 63` is negative and any later
  comparison on it misbehaves. Break early and the question never
  arises.

## 8. Interview angle

- **What is probed:** whether you reflexively transpose a "for each
  number, for each bit" double loop into "for each bit, for each
  number", and then collapse the inner loop with arithmetic. That
  transposition is the entire skill this section trains.
- **The follow-up is always the range version:** "now answer
  `f(r) − f(l−1)` for `q` queries", or "count `1`s in position `b` only".
  Both are free once the per-column formula exists, which is why
  interviewers like this one as a warm-up before a harder bit problem.
- **The harder follow-up is base 10:** LC 233 *Number of Digit One*.
  Same quotient/remainder decomposition, but the "half" becomes "one
  digit value out of ten" and you must handle the digit being `0`, `1`,
  or `> 1` separately. Say out loud that the binary case is the easy
  special case of digit DP and you have shown the transfer.
- **Transfers to:** LC 338 *Counting Bits*, LC 191 *Number of 1 Bits*,
  and every "count elements whose bit `b` is set" subproblem in the
  linear-basis problems later in this folder — see
  `03-3191-maximum-xor-subset.md`.
