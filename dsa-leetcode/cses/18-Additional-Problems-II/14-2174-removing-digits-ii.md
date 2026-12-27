# 14. Removing Digits II

> **CSES 2174** · [Task page](https://cses.fi/problemset/task/2174)
> **Difficulty** ★★★★★ · **Pattern** Greedy + memoised digit-block recursion
> **LeetCode cousin** Numbers At Most N Given Digit Set (902) — digit machinery only
> **Harness** BufferedReader is fine

## 1. The problem

You are given an integer `n`. On each step you look at the digits that
currently appear in `n` and subtract one of them. Repeat until `n` is
`0`. Print the **minimum** number of steps.

**Input.** One integer `n`.

**Output.** One integer: the minimum number of steps.

| Symbol | Meaning | Range |
|---|---|---|
| `n` | the starting number | `1 ≤ n ≤ 10¹⁸` |

**Example**

```
Input    Output
27       5
```

The path is `27 → 20 → 18 → 10 → 9 → 0`: subtract `7`, then `2`, then
`8`, then `1`, then `9`. Five steps, and no shorter path exists.

**This is the hard version.** Removing Digits (CSES 1637) is the same
question with `n ≤ 10⁶`, where a flat `O(n · 19)` DP is the answer.
Here `n` is a *million million million*, so the DP table does not exist
and **the answer itself is around 10¹⁷** — you cannot even afford to
take the steps, only to count them.

## 2. What is really being asked

**Two independent problems wearing one coat.** First: *which* digit
should you subtract? Second: *how do you count* ~10¹⁷ steps in under a
second? Solve them separately.

**Part one is a greedy.** Always subtract the largest digit present.
That is not obvious — subtracting a big digit now may land you on an
ugly number with small digits — but it is provably optimal, and the
proof is in section 4. It rests on `g` (the minimum step count) being
**non-decreasing**: if smaller numbers are never harder, then jumping
as far down as you can is never wrong.

**Part two is the real work.** Once the rule is fixed, the trajectory
is a deterministic sequence, and you need its length without walking
it. The saving observation is that the high-order digits barely move.
While the value stays inside a fixed block of `10ᵏ` consecutive
integers, every digit above position `k` is frozen, so the rule
degenerates to "subtract `max(M, max digit of the low k digits)`" for
one fixed constant `M`. Blocks with the same `(k, M)` and the same
entry offset behave **identically**, so you count one and memoise it.

## 3. Brute force

**The honest first idea** (and the correct answer to CSES 1637):
`dp[v] = 1 + min over digits d of v of dp[v - d]`, filled from `1` up.

**Cost.** Time `O(n · 19)`, space `O(n)` ints.

```
n = 10¹⁸  ⇒  table of 10¹⁸ ints = 4·10¹⁸ bytes = 4 exabytes
                      (memory limit is 512 MB, off by 10¹⁰×)
```

**The second idea — just simulate the greedy.** Correct, and `O(1)`
memory, but:

```
each step removes at most 9, so steps ≥ 10¹⁸ / 9 ≈ 1.1·10¹⁷
Java does ~10⁸ simple ops/s  ⇒  ~1.1·10⁹ s  ⇒  ~35 years
```

The measured answer for `n = 10¹⁸` is `113 502 443 819 651 915`. That
number is the whole difficulty of the problem: **the output has 18
digits, so any algorithm that touches one value per step is dead.**
Only a counting argument survives.

## 4. Optimal approach

### 4a. Why "subtract the largest digit" is optimal

Write `g(v)` for the minimum number of steps from `v` to `0`.

**Lemma.** `g` is non-decreasing: `a ≤ b ⇒ g(a) ≤ g(b)`.

Induct on `b`. Let `d*` be the digit an optimal path subtracts from
`b`, and `c = b - d*`, so `g(b) = 1 + g(c)`.

- If `a ≤ c`: by the induction hypothesis `g(a) ≤ g(c) < g(b)`. Done.
- If `c < a < b`: let `e` be the largest digit of `a` and
  `t = b - a ≥ 1`. Certainly `g(a) ≤ 1 + g(a - e)`. If `a - e ≤ c` we
  are done again by the hypothesis. So assume `a - e > c = b - d*`,
  i.e. `t + e < d*`. Now look at `b = a + t`:
  - **no carry** (last digit of `a` plus `t` is `≤ 9`): then every
    digit of `b` is `≤ e + t < d*`, so `d*` is not a digit of `b` —
    contradiction.
  - **carry**: then `(a mod 10) + t ≥ 10`, and `a mod 10 ≤ e`, so
    `t ≥ 10 - e`. But `t < d* - e ≤ 9 - e`. Contradiction.

  The awkward case cannot occur. ∎

**Consequence.** `g(v) = 1 + min over digits d of g(v - d)`, and by the
lemma the minimum sits at the *smallest* `v - d`, i.e. at the largest
digit. Greedy proved. (Checked mechanically against the exact DP for
every `v` up to `2·10⁶`: zero disagreements.)

### 4b. Counting the steps without taking them

Fix a level `k`. A **block** is an interval `[B, B + 10ᵏ)` where `B` is
a multiple of `10ᵏ`. Inside it the digits above position `k` are
frozen; call their maximum `M`. The rule inside the block is therefore
`subtract max(M, largest digit of the low k digits)`.

```
 level 2 block, B = 500, M = 5 (the frozen digit '5')
 ┌──────────────── 500 .. 599 ─────────────────┐
 │ sub-block 5 │ ... │ sub-block 1 │ sub-block 0│
 │  550..559   │     │  510..519   │  500..509  │
 └─────────────┴─────┴─────────────┴────────────┘
        ▲                                 │
     enter here                           │ falls out
                                          ▼  at 500 - u
```

Define `rec(k, M, r)` = run the greedy from `B + r` (with `0 ≤ r < 10ᵏ`)
until the value drops below `B`; return the number of steps and the
**underflow** `u`, meaning we landed on `B - u`. The special value
`u = 0` means we hit exactly `0` and the whole process stopped.

```
rec(0, M, 0) = (0, 0)  if M = 0     // the value IS zero
rec(0, M, 0) = (1, M)  otherwise    // one step, land M below
```

**Read it as:** a level-0 block is a single number; the only digits are
the frozen ones, so you subtract `M` and fall `M` below the base.

For `k ≥ 1`, split `r = q·10ᵏ⁻¹ + s` and walk the sub-blocks downwards:

1. Recurse into sub-block `q` with frozen max `max(M, q)` and offset
   `s`. Add its steps.
2. If it reports `u = 0`, we are finished — propagate `u = 0`.
3. Otherwise the new value is `B + q·10ᵏ⁻¹ - u`. If that is below `B`,
   this whole block is done: propagate underflow `u - q·10ᵏ⁻¹`.
4. Otherwise set the offset to `q·10ᵏ⁻¹ - u` and loop.

For `k ≥ 2` each turn of the loop drops `q` by exactly one (because
`10ᵏ⁻¹ ≥ 10 > u`); for `k = 1` it drops `q` by `u ≥ 1`. Either way at
most **10 iterations per level**.

**Invariant — and the reason this is fast.** Every block you *re-enter*
is entered at offset `10ᵏ - u` for some `u ∈ 1..9`. Only nine possible
entry offsets, ten possible `M`, nineteen levels: **1710 distinct
states**, each costing ten child lookups. The only calls that do not
fit the pattern are the ones on the initial descent through the digits
of `n` — exactly one per level.

Pack the return value as `(steps << 4) | u`; `steps ≤ 1.2·10¹⁷` so the
shift stays inside a `long`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final long[] P = new long[19];
    // packed = (steps << 4) | u ; u = 0 means "landed exactly on 0"
    static final long[][][] memo = new long[20][10][10];
    static final boolean[][][] hit = new boolean[20][10][10];

    static long rec(int k, int m, long r) {
        if (k == 0) return m == 0 ? 0L : (1L << 4) | m;
        int key = 0;              // memo only for r = 10^k - u
        if (k <= 18) {
            long d = P[k] - r;
            if (d >= 1 && d <= 9) key = (int) d;
        }
        if (key != 0 && hit[k][m][key]) return memo[k][m][key];
        long p = P[k - 1], total = 0, cur = r;
        int out = 0;
        while (true) {
            long q = cur / p;
            long res = rec(k - 1, Math.max(m, (int) q), cur % p);
            total += res >> 4;
            int u = (int) (res & 15);
            if (u == 0) break;             // reached zero, done
            long nxt = q * p - u;          // still inside this block?
            if (nxt < 0) { out = (int) -nxt; break; }
            cur = nxt;
        }
        long packed = (total << 4) | out;
        if (key != 0) {
            hit[k][m][key] = true;
            memo[k][m][key] = packed;
        }
        return packed;
    }

    public static void main(String[] args) throws IOException {
        P[0] = 1;
        for (int i = 1; i < 19; i++) P[i] = P[i - 1] * 10;
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        long n = Long.parseLong(br.readLine().trim());
        int d = 1;
        while (d < 19 && P[d] <= n) d++;   // d = number of digits
        System.out.println(rec(d, 0, n) >> 4);
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10¹⁸ |
|---|---|---|---|
| Flat DP over all values | `O(19n)` | `O(n)` | 4 EB of RAM — no |
| Simulate the greedy | `O(answer)` | `O(1)` | ~35 years |
| Memoised block recursion | `O(19·10·9·10)` | `O(1900)` | under 1 ms |

## 7. Gotchas

- **`long` everywhere, and `Long.parseLong`.** `n = 10¹⁸` overflows
  `int` by nine orders of magnitude, and so does the answer.
- **The packed return must not overflow.** `steps ≤ 1.2·10¹⁷`, so
  `steps << 4 ≈ 1.9·10¹⁸`, comfortably under `9.2·10¹⁸`. Shift by more
  than 4 bits and it breaks.
- **Do not build `P[19]`.** `10¹⁹` overflows `long`. The top level can
  be `k = 19` (for `n = 10¹⁸`), which is why the memo arrays are sized
  `[20]` while `P` stops at `P[18]` and the memo check is gated on
  `k ≤ 18`.
- **`k = 1` is the case that breaks a sloppy implementation.** There a
  sub-block is a single integer, so an underflow of `u` skips `u - 1`
  sub-blocks instead of stepping to the neighbour. Compute
  `q·10ᵏ⁻¹ - u` generically rather than assuming `q` drops by one.
- **`M = 0` is the terminator.** It only happens when every digit above
  is zero, i.e. the value is `0`. Conflating "no digits left" with
  "subtract 0" gives an infinite loop.

## 8. Interview angle

- The interviewer is testing whether you **separate the policy from
  the counting**. State the greedy, say "I will prove `g` is monotone",
  and only then attack the 10¹⁷ steps. Candidates who mix the two
  never finish.
- The expected follow-up is **"prove the greedy"**. The monotonicity
  induction above is short enough to say aloud; the carry / no-carry
  case split is the part they are listening for.
- Second follow-up: "now allow subtracting any digit you like, not
  just one that appears". That collapses to `⌈n/9⌉` and is a one-liner
  — a good sanity check that you understand where the difficulty is.
- The transferable skill is **digit-block memoisation**: freeze the
  high digits, notice the low part re-enters in only a handful of
  states, memoise on `(level, frozen max, entry offset)`. Same shape as
  digit DP on LC 902 / LC 233, with a carry channel instead of a
  tight-bound flag.
