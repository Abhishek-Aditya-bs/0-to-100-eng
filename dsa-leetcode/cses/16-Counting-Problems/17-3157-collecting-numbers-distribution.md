# 17. Collecting Numbers Distribution

> **CSES 3157** · [Task page](https://cses.fi/problemset/task/3157)
> **Difficulty** ★★★★☆ · **Pattern** Descent statistic → Eulerian numbers
> **LeetCode cousin** K Inverse Pairs Array — LC 629 (inversions, not descents)
> **Harness** BufferedReader in, StringBuilder out (`n` lines)

## 1. The problem

Take a permutation of `1 … n`. You collect the values in increasing
order. Each **round** scans the array once from left to right, picking up
the smallest value you still need, then the next one, and so on for as
long as they keep appearing further to the right. When the next value
you need lies behind you, the round ends and a new one begins.

For each `k = 1 … n`, count the permutations that need exactly `k`
rounds, modulo `10⁹ + 7`.

**Input.** One integer `n`.

**Output.** `n` lines: line `k` is the count for exactly `k` rounds.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5000` |
| Permutations | `n!` |
| Modulus | `10⁹ + 7` (prime) |
| Time limit | 1.00 s |

**Example.**

```
Input:
3

Output:
1
4
1
```

`[1,2,3]` takes one round. `[3,2,1]` takes three — each value is behind
the previous one. The remaining four — `[1,3,2]`, `[2,1,3]`, `[2,3,1]`,
`[3,1,2]` — take two.

## 2. What is really being asked

**The simulation is a red herring.** You never have to run it. A new
round starts exactly when the next value you need sits to the *left* of
the value you just collected. So, writing `pos(v)` for the index of
value `v`:

```
rounds  =  1  +  #{ i ∈ [1, n-1] : pos(i+1) < pos(i) }
```

**Read it as:** one round to begin with, plus one extra every time the
value ladder steps backwards in the array.

**Now flip the permutation over.** The sequence `pos(1), pos(2), …,
pos(n)` is exactly the **inverse permutation** `q`. The condition
`pos(i+1) < pos(i)` is a **descent** of `q`, and `p ↦ p⁻¹` is a
bijection on permutations — so counting permutations by rounds is
counting permutations by descents.

**Which makes the answer a table you can name.** The number of
permutations of `n` elements with exactly `d` descents is the
**Eulerian number** `⟨n, d⟩`, and the answer for `k` rounds is
`⟨n, k−1⟩`. The whole problem is: print row `n` of the Eulerian
triangle.

## 3. Brute force

Generate all `n!` permutations, simulate the collection process on each,
and tally.

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
n =  8  ⇒ 8!·8  ≈ 3·10⁵          instant
n = 12  ⇒ 12!·12 ≈ 5.7·10⁹       ~1 min
n = 5000                          10^16325, give or take
```

**The obvious DP is no better.** "Count sequences by which values have
been collected" needs the *set* of placed values as state — `2ⁿ` of
them. The escape is not a smarter state; it is noticing the statistic is
a classical one with a two-term recurrence.

## 4. Optimal approach

### 4.1 Why rounds = 1 + descents

Work the process on `p = [3, 1, 2]` (positions are 1-based):

```
p        =  3   1   2
value       1   2   3
pos(value)  2   3   1

round 1: take 1 at pos 2, then 2 at pos 3   (pos 2 → 3, up)
round 2: take 3 at pos 1                    (pos 3 → 1, DOWN)

pos(2) > pos(1)  ascent  → same round
pos(3) < pos(2)  DESCENT → new round
                            rounds = 1 + 1 = 2
```

The argument is one line in either direction. Inside a round the
collected positions strictly increase, because a single left-to-right
scan cannot go backwards; and whenever `pos(i+1) > pos(i)` the scan that
just took `i` will reach `i+1` before it ends, so no round boundary can
be inserted there. Every descent forces a break, every ascent forbids
one.

### 4.2 The Eulerian recurrence

Build row `n` from row `n − 1` by inserting the largest element `n` into
a permutation `σ` of `1 … n−1` that already has `d` descents. A sequence
of length `n − 1` has `n` insertion slots, and `n` is larger than
everything, so each slot is easy to classify:

```
slot type                    effect on descent count
-------------------------------------------------------
inside an existing descent    ...a n b...  a<n>b  → stays d
                              (a>b, so "n b" is still one descent)
at the very end               ...z n       ascent → stays d
inside an existing ascent     ...a n b...  new descent → d + 1
at the very front             n z...       new descent → d + 1
```

Row `n − 1` has `n − 2` internal gaps, `d` of them descents. So `d + 1`
slots keep the count (the `d` descents plus the tail) and
`(n − 2 − d) + 1 = n − 1 − d` slots raise it by one:

```
 ⟨n, d⟩  =  (d + 1) · ⟨n-1, d⟩  +  (n - d) · ⟨n-1, d-1⟩
```

**Read it as:** a permutation with `d` descents either came from one
that already had `d` (insert `n` into a descent or at the end) or from
one with `d − 1` (insert `n` into an ascent or at the front).

- `⟨n, d⟩` — Eulerian number: permutations of `n` items, `d` descents
- the `(n − d)` coefficient is `n − 1 − (d − 1)`, the raise-count for
  the source row's `d − 1`

**Worked trace, row 3 → row 4:**

```
row 3 :  1   4   1

⟨4,0⟩ = 1·1                 = 1
⟨4,1⟩ = 2·4 + (4-1)·1       = 8 + 3  = 11
⟨4,2⟩ = 3·1 + (4-2)·4       = 3 + 8  = 11
⟨4,3⟩ = 4·0 + (4-3)·1       = 0 + 1  =  1
                        sum = 24 = 4!   ✓
```

**Invariant.** After processing size `i`, `e[d]` holds `⟨i, d⟩` for every
`d`, the row is symmetric (`⟨i,d⟩ = ⟨i, i−1−d⟩`), and it sums to `i!`.
Both facts are free correctness checks at runtime.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        long[] e = new long[n + 1];   // e[d] = Eulerian <i, d>
        e[0] = 1;                     // row i = 1 is just <1,0> = 1
        for (int i = 2; i <= n; i++) {
            // walk d downwards so e[d-1] is still row i-1
            for (int d = i - 1; d >= 1; d--) {
                long keep = (d + 1) * e[d];       // int * long
                long lift = (i - d) * e[d - 1];
                e[d] = (keep + lift) % MOD;
            }
            // d = 0 is 1 * e[0]; it never changes
        }

        StringBuilder sb = new StringBuilder();
        for (int k = 1; k <= n; k++)
            sb.append(e[k - 1]).append('\n');
        System.out.print(sb);
    }
}
```

**Verified.** `javac --release 11` clean; the official sample `3` prints
`1 / 4 / 1`. The reduction itself was checked by brute force: for every
permutation with `n ≤ 7`, the simulated round count equals
`1 + descents of the inverse`, and the resulting distributions match the
Eulerian rows `[1]`, `[1,1]`, `[1,4,1]`, `[1,11,11,1]`, `[1,26,66,26,1]`
— each summing to `n!`. At `n = 100` and `n = 5000` the printed rows
still sum to `n! mod p` and read the same forwards and backwards.
Runtime at `n = 5000`: `0.09 s`.

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 5000` |
|---|---|---|---|
| Enumerate + simulate | `O(n! · n)` | `O(n)` | dead by `n = 13` |
| DP over collected set | `O(2ⁿ · n)` | `O(2ⁿ)` | `n ≤ 22` |
| Eulerian recurrence | `O(n²)` | `O(n)` | `1.2·10⁷` ops, ~0.1 s |

## 7. Gotchas

- **`k` is `d + 1`, not `d`.** Rounds start at one. Printing `e[k]`
  instead of `e[k-1]` shifts the whole answer and still sums to `n!`,
  which makes it a nasty bug to spot.
- **Walk `d` downwards.** The update reads `e[d-1]` from the *previous*
  row. Going upwards clobbers it and silently computes a different
  triangle — one whose rows still sum to `n!`.
- **Never `println` in the output loop.** `n = 5000` lines through
  `System.out.println` is the classic CSES Java TLE (trap 2 in
  `00-Java-Toolkit.md`). One `StringBuilder`, one `print`.
- **The multiply needs a `long` operand.** `(d + 1) * e[d]` is fine only
  because `e` is `long[]`; with an `int[]` it overflows silently at
  `d ≈ 3`. Keep the array `long[]`.
- **Self-check with symmetry.** `⟨n,d⟩ = ⟨n, n−1−d⟩`, so the printed
  column must read the same forwards and backwards. Free assertion, and
  it catches the off-by-one above instantly.
- **`n = 1` prints a single `1`.** The `i` loop never runs; `e[0] = 1`
  from initialisation is the whole answer.

## 8. Interview angle

- **The probe is "stop simulating, find the statistic".** A candidate
  who writes the `O(n)` round counter for CSES 1626 and then says "and
  the count of permutations by that statistic is the descent
  distribution" has shown the exact move the question is testing.
- **The follow-up is the inverse permutation.** Expect "descents of
  what, exactly?" — of `pos(1), …, pos(n)`, and the reason the answer is
  still a plain Eulerian number is that inversion is a bijection on the
  symmetric group.
- **The contrast worth knowing** is Eulerian versus Mahonian: LC 629
  counts permutations by **inversions** (Mahonian, a different
  triangle), this one counts by **descents**. Interviewers like asking
  you to tell them apart.
- **Transfers to** CSES 1626/1627 (Collecting Numbers I and II), where
  the same formula is maintained under swaps in `O(1)` per query — the
  statistic view is what makes the update local.
