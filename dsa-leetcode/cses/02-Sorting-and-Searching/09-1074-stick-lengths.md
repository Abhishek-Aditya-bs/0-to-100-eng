# 09. Stick Lengths

> **CSES 1074** · [Task page](https://cses.fi/problemset/task/1074)
> **Difficulty** ★★☆☆☆ · **Pattern** Sort, then median minimises L1
> **LeetCode cousin** Minimum Moves to Equal Array Elements II — LC 462
> **Harness** FastIO required

## 1. The problem

You have `n` sticks of given lengths. You may shorten or lengthen any
stick; changing a stick of length `p` to length `t` costs `|p - t|`.
All sticks must end up the same length — you choose that length. Print
the minimum total cost.

**Input.** Line 1: the integer `n`. Line 2: `n` integers
`p₁ p₂ … pₙ`, the stick lengths.

**Output.** One integer: the minimum total cost.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2 · 10⁵` |
| `pᵢ` | `1 ≤ pᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
5
2 3 1 5 2

Output:
5
```

Target length `2`: the sticks cost `0 + 1 + 1 + 3 + 0 = 5`. Target `3`
would cost `1 + 0 + 2 + 2 + 1 = 6`, so `2` is better.

## 2. What is really being asked

**The costume:** carpentry. **The object:** minimise
`f(t) = Σ |pᵢ - t|` over all integer targets `t`. That is the L1 (sum
of absolute deviations) objective, and its minimiser is the **median**
— not the mean. Learning that one fact is the entire problem.

**Why not the mean?** The mean minimises `Σ (pᵢ - t)²`, the L2
objective, because squaring makes far-away points shout. L1 treats
every stick equally loudly, so what matters is not how far the
outliers are but **how many sticks sit on each side of `t`**. On
`1 2 2 3 5` the mean is `2.6` and costs `6`; the median `2` costs `5`.
One `5` drags the mean and cannot drag the median.

**So the algorithm is: sort, read off the middle, sum the gaps.** The
sort is the only non-trivial cost; everything after it is a single
linear pass. The transferable skill is recognising an L1 objective
hiding inside a word problem, and having the exchange argument ready
to justify the median out loud.

## 3. Brute force

**The honest first idea.** The optimal target is certainly one of the
given lengths (nudging `t` between two consecutive stick values only
moves cost linearly, so an endpoint is at least as good). So try every
`pᵢ` as the target and total the cost for each.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ absolute-difference evaluations
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

The even more naive version tries every integer `t` in `[1, 10⁹]`,
which is `10⁹ × 2·10⁵` operations — not a program, a geological
process. Both die for the same reason: you are re-deriving the answer
from scratch at every candidate instead of reasoning about *which*
candidate wins.

## 4. Optimal approach

**The exchange argument (this is what the interviewer wants).** Sit at
some target `t`. Let `a` sticks be strictly below it and `b` strictly
above it. Slide `t` up by a tiny amount `δ`:

```
cost change = (+δ) · (sticks at or below t)
            + (−δ) · (sticks strictly above t)
```

**Read it as:** every stick you move away from pays `δ` more, every
stick you move toward saves `δ`, so the net change is `δ` times the
difference in the two head counts.

- `δ` — a small step, small enough not to pass another stick value
- `a`, `b` — how many sticks lie below / above the current target

So while more sticks sit above `t` than below, sliding up strictly
helps; while more sit below, sliding down strictly helps. The only
place where neither direction improves is where the counts balance —
**the median**. With `n` even, every point between the two middle
sticks is equally optimal, so `p[n/2]` is always a safe pick.

**Picture it on the sample,** sorted `1 2 2 3 5`:

```
        1     2  2     3           5
  ──────┼─────┼──┼─────┼───────────┼──────▶ length
              ▲
              t = p[5/2] = p[2] = 2

  gaps:  1      0  0     1           3      total = 5

  slide t right to 3:  2 sticks pay more, 1 saves
      ⇒ change = +2δ − 1δ = +δ  (worse)
  slide t left to 1:   1 stick  saves,   3 pay more
      ⇒ change = +3δ − 1δ = +2δ (worse)
```

**The steps.**

1. Read the lengths into a primitive `int[]`.
2. Shuffle, then `Arrays.sort` (toolkit trap 4 — kill the quicksort
   worst case while keeping primitives).
3. Take `t = p[n / 2]`, the lower median.
4. Accumulate `Σ |pᵢ - t|` into a `long`.

**Invariant.** After sorting, the count of sticks at index `< n/2` and
the count at index `> n/2` differ by at most one, which is exactly the
balance condition the exchange argument demands.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] p = new int[n];
        for (int i = 0; i < n; i++) p[i] = io.nextInt();
        sort(p);
        long t = p[n / 2];          // lower median
        long cost = 0;
        for (int i = 0; i < n; i++) cost += Math.abs(p[i] - t);
        io.println(cost);
        io.flush();
    }

    // shuffle first: kills dual-pivot quicksort's worst case
    static void sort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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

`t` is declared `long` so `p[i] - t` is evaluated in `long` arithmetic
and `Math.abs` picks its `long` overload — no silent widening bug.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Try every integer target | `O(n · 10⁹)` | `O(1)` | Never finishes |
| Try every stick as target | `O(n²)` | `O(1)` | ~400 s — TLE |
| Sort + median | `O(n log n)` | `O(n)` | Accepted, ~3·10⁶ ops |
| Quickselect + median | `O(n)` avg | `O(n)` | Accepted, overkill |

## 7. Gotchas

- **`int` cost overflow.** `2·10⁵` sticks each off by up to `10⁹`
  gives `2·10¹⁴`. An `int` accumulator wraps and prints garbage that
  looks like a real answer. `long` is mandatory — toolkit trap 3.
- **The mean is the wrong statistic.** `Σ(pᵢ - t)²` wants the mean,
  `Σ|pᵢ - t|` wants the median. Rounding the mean also fails: on
  `1 1 1 100` the mean rounds to `26` (cost `149`) while the median
  `1` costs `99`.
- **`Arrays.sort(Integer[])` boxes** `2·10⁵` objects for no gain.
  Sort the `int[]`, and shuffle first — toolkit trap 4.
- **Even `n` has two valid medians.** `p[n/2]` and `p[n/2 - 1]` give
  the *same* cost; do not waste time deciding. `n = 1` gives cost `0`,
  which the same code produces with no special case.
- **`Math.abs(int)` on `p[i] - t` if `t` were `int`** is still safe
  here (values are positive and `≤ 10⁹`), but the accumulator is not.
  Keep `long` from the first subtraction and stop thinking about it.

## 8. Interview angle

- **What is probed:** can you name the objective? Saying "this is
  minimising the sum of absolute deviations, so it is the median" in
  the first thirty seconds is the whole signal. Sorting is assumed.
- **The follow-up, guaranteed:** "prove the median is optimal." The
  exchange argument in section 4 — count sticks on each side, slide,
  show the net change is `δ · (a - b)` — is a complete proof and takes
  twenty seconds to say.
- **The second follow-up:** "can you beat `O(n log n)`?" Yes:
  quickselect finds the median in `O(n)` expected time, so the whole
  problem is linear. You never need the array fully sorted.
- **The third follow-up:** "now each stick has a weight `wᵢ`." The
  answer becomes the *weighted* median — sort, walk the prefix of
  weights, stop where it first reaches half the total. Same argument,
  counts replaced by weight sums.
- **Transfers to:** LC 462, LC 296 (Best Meeting Point — the median
  applied independently per coordinate), and any "minimise total
  distance to a rendezvous" question.
