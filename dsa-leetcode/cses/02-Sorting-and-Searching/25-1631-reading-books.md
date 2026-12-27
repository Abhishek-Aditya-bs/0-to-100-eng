# 25. Reading Books

> **CSES 1631** · [Task page](https://cses.fi/problemset/task/1631)
> **Difficulty** ★★★☆☆ · **Pattern** Lower bounds: sum vs 2·max
> **LeetCode cousin** Task Scheduler — LC 621
> **Harness** FastIO required

## 1. The problem

There are `n` books. Book `i` takes `tᵢ` time to read. Kotivalo and
Justiina must **each** read all `n` books. A book is always read
beginning to end without interruption, and the two of them can never
read the same book at the same time. They may read different books
simultaneously, and either may idle. Find the minimum total elapsed
time until both have finished everything.

**Input.** First line `n`. Second line `n` integers `t₁ … tₙ`.

**Output.** One integer: the minimum total time.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `tᵢ` | `1 ≤ tᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3
2 8 3

Output:
16
```

The sum of all reading times is `13`, but the 8-unit book must be read
twice back to back by two different people, so nobody finishes before
time `16`. And `16` is achievable.

## 2. What is really being asked

**There is no schedule to search — there is a number to justify.** The
answer is a single formula in two statistics of the input, the total
`S = Σtᵢ` and the maximum `M = max tᵢ`. All the work is proving it.

- `Σ` (sigma) — sum over all `n` books
- `S` — total reading time of one full pass through the library
- `M` — the length of the single longest book

**Two independent obstacles set the clock.** Each reader personally
reads every book, so each needs `S` units of *their own* reading time;
they work in parallel, so the finish time is at least `S`. Separately,
the longest book is occupied by one reader at a time, so its two
readings sit in disjoint intervals and the finish time is at least
`2M`.

**The whole problem is whether `max(S, 2M)` is attainable, and it
always is.** This is the two-machine open-shop scheduling problem, and
Gonzalez and Sahni proved in 1976 that the optimum equals the larger of
the machine load and the longest job. You are re-deriving a named
theorem — which is exactly why it is a good interview question.

## 3. Brute force

**The honest first idea.** A schedule is an order for Kotivalo and an
order for Justiina, plus idle gaps. Enumerate both orders, then greedily
place each reading as early as the constraints allow, and keep the best
finish time.

**Cost.** Time `O((n!)² · n)`, space `O(n)`.

```
n = 8   ⇒  (8!)² · 8 ≈ 1.3·10⁹ ops  ⇒  ~13 s already
n = 2·10⁵ ⇒ not a number worth writing down
```

**The plausible wrong answer people submit.** "Two readers, `2S` total
work, so the answer is `S`." That is the first lower bound mistaken for
the answer. The sample refutes it immediately: it prints `13` where the
truth is `16`.

**The other plausible wrong answer.** "One reader reads forwards, the
other backwards, so the answer is `2M`." That prints `16` on the
sample — right for the wrong reason — and then prints `2` on input
`n = 5, t = 1 1 1 1 1` where the answer is `5`.

Both near-misses are single lower bounds. The answer is the larger of
them, and neither alone survives testing.

## 4. Optimal approach

**The formula.**

```
answer  =  max( S , 2·M )     where S = Σtᵢ  and  M = max tᵢ
```

**Read it as:** the finish time is pushed up by two separate forces —
the amount of reading each person owes, and the fact that the fattest
book has to be read twice in a row — and the winner of that contest is
the exact answer.

**Lower bound, part 1.** Each reader must spend `S` units reading. No
reader can read two books at once, so neither can finish before `S`.

**Lower bound, part 2.** Let `B` be a longest book. Kotivalo's reading
of `B` and Justiina's reading of `B` are two intervals of length `M`
that cannot overlap. Two disjoint intervals of length `M` need a window
of at least `2M`.

**Construction when `2M ≥ S` — the sample, with `1 char = 1 time unit`.**
Here `a` is the 2-book, `C` the 3-book, `B` the 8-book, `.` is idle.

```
  clock    0    5    10   15
           |....|....|....|
  K:       BBBBBBBBaaCCC          finishes at 13
  J:       aaCCC...BBBBBBBB       finishes at 16
                   ▲
                   J waits here until K releases book B
```

**Read it as:** Kotivalo takes the big book first and the small ones
after; Justiina does the reverse, idling if the small ones run out
early. The big book is held by K on `[0, M]` and by J on `[M, 2M]` —
disjoint. The small books total `S − M ≤ M`, so J's block `[0, S−M]`
finishes before K's block `[M, S]` starts. Nobody collides, and the
clock stops at `2M`.

**Construction when `S > 2M`.** Now no single book is longer than
`S/2`. Lay the books end to end on a circle of circumference `S`.
Kotivalo walks the circle starting at position `0`; Justiina walks the
same circle starting at position `S/2`, wrapping around.

```
        ┌────────── circumference S ──────────┐
   K →  │ t₁ │ t₂ │ t₃ │ … │ tₙ │             │
   J →  │         starts here (S/2) →  …  ─┐  │
        └──────────────────────────────────┴──┘
   gap between the two readers is always exactly S/2
```

Since every arc has length `tᵢ ≤ M ≤ S/2`, an arc and the same arc
shifted by `S/2` never overlap. So the two readers are never on the
same book, both walk the full circle, and both stop at time `S`.

**The steps.**

1. Read `n`, then stream the `tᵢ` without storing them.
2. Accumulate `S` in a `long`; track `M`.
3. Print `max(S, 2·M)`.

**Invariant.** After reading `i` values, `S` is their sum and `M` their
maximum — the only two facts the answer depends on.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long sum = 0, max = 0;
        for (int i = 0; i < n; i++) {
            int t = io.nextInt();
            sum += t;               // up to 2e5 * 1e9 = 2e14
            if (t > max) max = t;
        }
        // one full pass each, vs the longest book read twice
        io.println(Math.max(sum, 2 * max));
        io.flush();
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

No array is allocated: the two statistics are computed in the read
loop, so memory is `O(1)` regardless of `n`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Enumerate both orders | `O((n!)² n)` | `O(n)` | dies past n ≈ 8 |
| Print `S` only | `O(n)` | `O(1)` | fast, **wrong** (13 ≠ 16) |
| `max(S, 2M)` | `O(n)` | `O(1)` | ~0.05 s, clean AC |

## 7. Gotchas

- **`sum` must be `long`.** `2·10⁵ · 10⁹ = 2·10¹⁴`, five orders of
  magnitude past `int` (toolkit trap 3). The failure is silent: an
  `int` sum wraps to a small or negative number and `max(S, 2M)` then
  returns `2M`, which is right often enough to pass your own tests.
- **`2 * max` overflows if `max` is an `int`.** `2 · 10⁹` is above
  `Integer.MAX_VALUE = 2 147 483 647`. Declaring `max` as `long` fixes
  both this and the comparison.
- **`n = 1` is not a special case — check it anyway.** With one book of
  length `t`, `S = t` and `2M = 2t`, so the answer is `2t`: the two
  readers must take turns. Code that returns `S` gets this wrong.
- **Equal-length books are the case that kills `2M` alone.** For
  `t = 1 1 1 1 1`, `2M = 2` but `S = 5`. Always test a flat array.
- **Do not store the array.** Streaming keeps memory at `O(1)` and
  avoids a pointless `2·10⁵`-element allocation; there is nothing to
  sort here despite the category name.

## 8. Interview angle

- **What is probed:** can you produce *lower bounds* and then a
  matching construction? That two-part shape — "no schedule can beat
  `X`; here is one that achieves `X`" — is the standard proof pattern
  for optimality, and it is what separates a guess from an argument.
- **The follow-up they always ask:** "print an actual schedule, not
  just the time." Then you need the two constructions from §4
  explicitly: big-book-first for `2M ≥ S`, and the `S/2` circular shift
  otherwise. Being able to name which case you are in is the answer.
- **The second follow-up:** "what about three readers?" The bounds
  generalise to `max(S, 3M)`… and the generalisation is *false* for
  three or more machines — open-shop scheduling becomes NP-hard at
  `m = 3`. Knowing the theorem stops at two machines is senior signal.
- **Transfers to:** LC 621 Task Scheduler, whose answer is likewise the
  max of "total tasks" and a bottleneck expression in the most frequent
  task, and LC 1953 Maximum Number of Weeks, which is the same
  sum-versus-max tug of war with the inequality flipped.
