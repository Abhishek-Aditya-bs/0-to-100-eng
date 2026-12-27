# 01. Weird Algorithm

> **CSES 1068** · [Task page](https://cses.fi/problemset/task/1068)
> **Difficulty** ★☆☆☆☆ · **Pattern** Simulate a map to a fixed point
> **LeetCode cousin** Happy Number (LC 202) — same "iterate a
> transform until you hit 1" shape
> **Harness** BufferedReader is fine

---

## 1. The problem

Start from a positive integer `n` and repeat one rule: if `n` is even,
halve it; if `n` is odd, replace it with `3·n + 1`. Stop when `n`
reaches `1`. Print every value the number takes, including the starting
value and the final `1`.

**Input.** One line with a single integer `n`.

**Output.** One line with all values of `n` during the algorithm,
separated by spaces.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |
| Values printed | at most 525 |

**Example.**

```
Input
3

Output
3 10 5 16 8 4 2 1
```

`3` is odd → `10`; `10` is even → `5`; `5` is odd → `16`; then four
halvings land on `1`. Eight values printed, first and last included.

---

## 2. What is really being asked

**This is the Collatz sequence, and the algorithm is handed to you.**
There is nothing to discover about *what* to compute — the statement is
the pseudocode. CSES puts it first in the set precisely because the
algorithm is free, so the only thing that can go wrong is engineering.

**The trap is the type, not the loop.** The starting value is capped at
`10⁶`, which fits in an `int` with room to spare, and readers pattern-
match on that cap and declare `int n`. But the sequence is not bounded
by its starting value — the `3·n + 1` branch grows, and the orbit can
climb far above `10⁶` before it collapses.

**The second trap is output volume.** Up to 525 numbers come out. That
is nothing for a `StringBuilder` and a disaster for 525 calls to
`System.out.println` on a cold JVM. Trap 2 in the toolkit.

**And there is nothing to prove.** Whether every `n` terminates is the
open Collatz conjecture. You are not asked to prove it; termination
has been machine-verified far past `10⁶`, so the loop is safe here.

---

## 3. Brute force

**The simulation *is* the intended solution.** Say that out loud in an
interview rather than hunting for a clever trick: there is no closed
form for the orbit length, no way to skip steps, and no structure to
exploit at this input size. The honest answer is a `while` loop.

What separates a good submission from a bad one is the two
naive-but-worse variants that a rushed reader writes first.

**Worse variant A — `int` arithmetic.**

```
n = 704511  ⇒  its orbit peaks at  56 991 483 520
max int                          =   2 147 483 647
ratio = 56 991 483 520 / 2 147 483 647 ≈ 26.5
```

**Read it as:** the largest value any start below `10⁶` reaches is
about 26 times the largest number an `int` can hold, so `int`
arithmetic silently wraps to a negative value and the loop either
prints garbage or never terminates.

- `704511` — the starting value with the highest peak under `10⁶`
- the wrap is silent: Java does not throw on `int` overflow

**Worse variant B — printing inside the loop.**

```
values printed   ≤ 525
System.out.println  ≈ one flushed syscall each
StringBuilder       ≈ one syscall total
```

**Read it as:** both are far under the time limit on 525 items, but the
habit is what kills you later — the same reflex on a problem with
`2·10⁵` output lines is a guaranteed TLE.

**Cost of the correct simulation.** Time `O(k)` where `k` is the orbit
length, space `O(k)` for the output buffer. Measured over every start
below `10⁶`, the worst orbit is `524` steps (start `837799`), so:

```
k_max = 524 steps
Java  ≈ 10⁸ simple ops/s  ⇒  ~5 µs of arithmetic
```

**Read it as:** the arithmetic is free; the whole runtime of this
submission is JVM startup.

---

## 4. Optimal approach

The rule is a single branch on parity, applied until the value is `1`.

```
        ┌───────────────┐
   n ──▶│   n even ?    │
        └───────┬───────┘
         yes    │    no
        ┌───────▼─────┐  ┌──────────────┐
        │   n ← n/2   │  │  n ← 3·n + 1 │
        └───────┬─────┘  └──────┬───────┘
                └───────┬───────┘
                        ▼
              append n, loop while n ≠ 1
```

A trace for `n = 3`, the sample:

| Step | `n` | Parity | Next |
|---|---|---|---|
| 0 | 3 | odd | `3·3 + 1 = 10` |
| 1 | 10 | even | `10 / 2 = 5` |
| 2 | 5 | odd | `3·5 + 1 = 16` |
| 3 | 16 | even | 8 → 4 → 2 → 1 |

**The steps.**

1. Read `n` into a `long`. Not an `int` — see variant A above.
2. While `n ≠ 1`: append `n` and a space to a `StringBuilder`, then
   apply the parity rule.
3. The loop exits *before* appending the terminal `1`, so append it
   once after the loop. This is the off-by-one that costs a wrong
   answer on the sample itself.
4. Print the buffer in one call.

**Invariant.** At the top of every iteration, the `StringBuilder`
contains exactly the values already visited, in order, and `n` holds
the current value, which is never yet `1`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        // long, not int: the orbit peaks near 5.7e10
        long n = Long.parseLong(br.readLine().trim());

        StringBuilder sb = new StringBuilder();
        while (n != 1) {
            sb.append(n).append(' ');
            n = (n % 2 == 0) ? n / 2 : 3 * n + 1;
        }
        sb.append(1).append('\n');   // loop exits before the 1

        System.out.print(sb);        // one syscall, not 525
    }
}
```

---

## 6. Complexity

`k` is the orbit length, at most `524` for `n ≤ 10⁶`.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| `int` simulation | `O(k)` | `O(k)` | **Wrong answer** (overflow) |
| `println` per value | `O(k)` | `O(1)` | Passes, bad habit |
| `long` + StringBuilder | `O(k)` | `O(k)` | **Accepted**, ~5 µs |

---

## 7. Gotchas

- **`long` is mandatory.** The cap of `10⁶` is on the *input*, not on
  the sequence. Start `704511` reaches `56 991 483 520`, which is
  26× past `Integer.MAX_VALUE`. With `int` the value wraps negative,
  `n % 2` can then be `-1`, and the loop can spin forever.
- **Print the final `1`.** A `while (n != 1)` loop never appends the
  terminating value. The sample output ends in `1` — if yours does
  not, you fail test 1.
- **`n = 1` is a legal input.** The loop body never runs and the
  output is the single line `1`. Verify that case explicitly.
- **One line, spaces between values.** A trailing space or a trailing
  newline is accepted by CSES; a newline *between* values is not.
- **No memoisation here.** Caching orbit lengths is the right move
  when you answer many queries; for one query it is pure overhead.
- **`readLine().trim()`** guards against a trailing carriage return on
  Windows-style test data; `Long.parseLong` throws without it.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you notice that the bound
  on the input does not bound the intermediate values. This is the
  exact same reflex that catches `mid = (lo + hi) / 2` overflow in
  binary search — reason about the *reachable range*, not the input
  range.
- **The follow-up they ask next.** "How do you know it terminates?"
  The honest answer wins: you do not — Collatz is open — but it is
  verified by computer far beyond `2⁶⁸`, so a bounded loop is safe
  for this input domain. Admitting the limit of the proof is the
  strong answer, not a weak one.
- **The scaling follow-up.** "Now `n ≤ 10¹⁸`." Then `3·n + 1`
  overflows `long` too, so you need `Math.multiplyHigh`, a
  `BigInteger`, or an explicit overflow check — and the output alone
  may no longer fit in memory.
- **Where the pattern transfers.** Happy Number (LC 202) is the same
  iterate-a-transform loop, except there termination is *not*
  guaranteed, so you add Floyd cycle detection. Knowing which of the
  two situations you are in is the actual skill.
