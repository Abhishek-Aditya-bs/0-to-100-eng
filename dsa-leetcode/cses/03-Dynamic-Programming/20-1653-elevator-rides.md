# 20. Elevator Rides

> **CSES 1653** · [Task page](https://cses.fi/problemset/task/1653)
> **Difficulty** ★★★★☆ · **Pattern** Bitmask DP with a paired state
> **LeetCode cousin** Find Minimum Time to Finish All Jobs — LC 1723
> **Harness** BufferedReader is fine (FastIO shown, per toolkit §3)

## 1. The problem

`n` people are waiting in the lobby. Person `i` weighs `wᵢ`. The
elevator carries any group whose total weight is at most `x`. Everyone
must get upstairs. Find the **minimum number of rides**.

**Input.** Line 1: `n` and `x`. Line 2: `n` integers `w₁ … wₙ`.

**Output.** One integer — the fewest rides.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 20` |
| `x` | `1 ≤ x ≤ 10⁹` |
| `wᵢ` | `1 ≤ wᵢ ≤ x` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input:
4 10
4 8 6 1

Output:
2
```

Two rides suffice: `4 + 6 = 10` exactly fills one, and `8 + 1 = 9`
fills the other. One ride is impossible — the four people weigh 19
together, which is more than `x = 10`.

## 2. What is really being asked

**This is bin packing.** Items with weights, bins of capacity `x`,
minimise the bin count. Bin packing is NP-hard, so there is no clever
polynomial algorithm hiding here — and the constraint `n ≤ 20` is the
statement telling you so out loud.

**`n ≤ 20` means "subset DP".** Read the toolkit's ops budget table:
`n = 20` licences `O(2ⁿ)` and `O(2ⁿ · n)`. A subset of people is an
`int` bitmask, and `2²⁰ = 1 048 576` states is a small array.

**The subtle part is what to store per state.** The obvious state is
`dp[mask] = fewest rides for the people in mask`, but that loses the
information you need: two packings can both use 3 rides while leaving
different amounts of room in the ride that is still open.

**The fix is a lexicographic pair.** Store `(rides, load)` and always
prefer fewer rides, breaking ties by the lighter open ride. Fewer
rides never hurts, and at equal ride count a lighter open ride
dominates because it accepts a strict superset of future people. That
pair collapses a would-be second dimension into one number.

## 3. Brute force

**The honest first idea.** Try every order in which people board and
pack greedily along that order. That is correct — some permutation
realises the optimum — but it is `O(n! · n)`.

```
n = 20  ⇒  20! ≈ 2.4·10¹⁸ permutations
Java does ~10⁸ simple ops/s  ⇒  ~7·10¹⁰ s  ⇒  heat death
```

**The respectable second idea**, worth saying in an interview: subset
DP with submask enumeration. `ride[mask] = 1 + min ride[mask \ s]`
over every submask `s` of `mask` whose weight fits in one ride.
Enumerating all submasks of all masks costs `O(3ⁿ)`.

```
n = 20  ⇒  3²⁰ ≈ 3.5·10⁹ submask steps
Java does ~10⁸ simple ops/s  ⇒  ~35 s  ⇒  TLE (limit 1.00 s)
```

Close, but a factor of 35 short. The paired state kills the extra
`(3/2)ⁿ` by never enumerating groups — it adds one person at a time.

## 4. Optimal approach

**The ride the DP is tracking** is the one still standing open at the
bottom; earlier rides are sealed and forgotten.

```
       prev = mask without person i
       ┌───────────────────────────┐
       │ rides = 2 · load = 6      │   room left = x − 6
       └───────────────────────────┘
                   │  person i boards, weight w
       ┌───────────┴───────────┐
   w ≤ room                 w > room
       ▼                        ▼
 ┌───────────────┐      ┌───────────────┐
 │ rides = 2     │      │ rides = 3     │
 │ load  = 6 + w │      │ load  = w     │
 └───────────────┘      └───────────────┘
   same ride              a new ride opens
```

**The DP, stated flat:**

| Piece | Definition |
|---|---|
| State | `dp[mask]` = pair `(rides, load)` for the people in `mask` |
| Transition | add one person `i ∈ mask` to `dp[mask ^ (1<<i)]` |
| Base case | `dp[0] = (1, 0)` — one empty ride is already open |
| Answer | `dp[2ⁿ − 1].rides`, the all-ones cell |
| Order | `mask` ascending, `0 → 2ⁿ − 1` |

**Read it as:** `rides` counts how many rides the people in `mask`
need, and `load` is the lightest achievable weight inside the last of
those rides, given that ride count is already minimal.

- `rides` — number of elevator trips, including the open one
- `load` — kilograms already committed in the open trip
- `mask` — bit `i` set means person `i` has been placed

**Why ascending `mask` order is legal.** Clearing a bit makes the
number strictly smaller, so `mask ^ (1<<i) < mask` always. Every
predecessor is finished before `mask` is touched. No recursion, no
memo table, no sorting.

The steps:

1. Set `dp[0] = (1, 0)`.
2. For each `mask ≥ 1`, seed it as "worse than anything real".
3. For each set bit `i`, read the predecessor. If `load + wᵢ ≤ x` the
   candidate is `(rides, load + wᵢ)`; otherwise it is `(rides + 1, wᵢ)`.
4. Keep the lexicographically smallest candidate.
5. Print `dp[full].rides`.

**Invariant.** `dp[mask]` is the lexicographically smallest
`(rides, load)` over every way of seating exactly the people in `mask`.

**The table filled in for the sample** (`x = 10`, weights `4 8 6 1`,
bit 0 = the person weighing 4):

```
mask   people      rides  load     mask   people      rides  load
0000   {}            1      0      1000   {1}           1      1
0001   {4}           1      4      1001   {4,1}         1      5
0010   {8}           1      8      1010   {8,1}         1      9
0011   {4,8}         2      4      1011   {4,8,1}       2      4
0100   {6}           1      6      1100   {6,1}         1      7
0101   {4,6}         1     10      1101   {4,6,1}       2      1
0110   {8,6}         2      6      1110   {8,6,1}       2      6
0111   {4,8,6}       2      8      1111   {4,8,6,1}     2      9
```

Read `1101` — people weighing 4, 6 and 1. Two rides, and the open one
holds just 1 kg, because `4 + 6` exactly fills the first. That light
open ride is what lets the last person (weight 8) join at `1111`
without a third trip: `1 + 8 = 9 ≤ 10`. Store only `rides` and the
answer becomes 3.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int x = io.nextInt();
        int[] w = new int[n];
        for (int i = 0; i < n; i++) w[i] = io.nextInt();

        int full = 1 << n;
        int[] rides = new int[full];
        int[] load = new int[full];
        rides[0] = 1;                 // one empty ride already open
        load[0] = 0;
        for (int mask = 1; mask < full; mask++) {
            rides[mask] = n + 1;      // worse than any real answer
            load[mask] = Integer.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if ((mask & (1 << i)) == 0) continue;
                int prev = mask ^ (1 << i);
                int r = rides[prev];
                long l = (long) load[prev] + w[i];   // may hit 2e9
                if (l > x) { r++; l = w[i]; }   // new ride
                if (r < rides[mask]
                        || (r == rides[mask] && l < load[mask])) {
                    rides[mask] = r;
                    load[mask] = (int) l;
                }
            }
        }
        io.println(rides[full - 1]);
        io.flush();
    }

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
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 20 |
|---|---|---|---|
| All boarding orders | `O(n! · n)` | `O(n)` | never finishes |
| Submask subset DP | `O(3ⁿ)` | `O(2ⁿ)` | ~35 s, TLE |
| Paired bitmask DP | `O(2ⁿ · n)` | `O(2ⁿ)` | ~0.1 s, AC |

`2²⁰ × 20 ≈ 2·10⁷` inner steps, each a compare and two array writes.
Memory is two `int[1 << 20]` arrays — 8 MB against a 512 MB limit.

## 7. Gotchas

- **`load[prev] + w[i]` overflows `int`.** Both can be `10⁹`, so the
  sum reaches `2·10⁹` and wraps negative — which then looks like it
  fits. Compute in `long` (toolkit trap 3), or test `w[i] <= x - load`.
- **`dp[0]` must be `(1, 0)`, not `(0, 0)`.** With zero rides open the
  first person boards a ride that was never counted and the answer
  comes out one too small.
- **Minimising rides alone is wrong.** Drop the tie-break on `load`
  and the sample prints 3. The second component is not an optimisation
  — it is required for correctness.
- **Seed `load[mask]` to `Integer.MAX_VALUE`**, not `0`. A zero seed
  makes the tie-break reject every legitimate candidate if the ride
  count ever ties the sentinel.
- **Do not build `dp[mask][rides]`.** `2²⁰ × 21` ints is 88 MB and
  buys nothing; the paired state is the point of the problem.
- **No impossible case.** `wᵢ ≤ x` is guaranteed, so everyone fits
  alone and the answer is always between 1 and `n`.

## 8. Interview angle

- The interviewer is checking that you **recognise `n ≤ 20` as a
  licence for `2ⁿ`**. Say the state count out loud — "a million states,
  twenty transitions each" — before writing anything.
- The deep probe is **"why is a second value enough?"** Answer with the
  domination argument: at equal ride count, a lighter open ride accepts
  every group the heavier one would, so the heavier one is never
  needed. That "carry a tie-break instead of a dimension" trick is the
  transferable idea, far more than the elevator story.
- The follow-up is **"now `n = 40`"** — subset DP is dead, so reach for
  meet-in-the-middle or branch-and-bound with a first-fit-decreasing
  upper bound. Saying "bin packing is NP-hard, so I would switch to
  search with pruning" is the right answer, not a dodge.
- Transfers to LC 1723 Find Minimum Time to Finish All Jobs, LC 698
  Partition to K Equal Sum Subsets, and LC 847 Shortest Path Visiting
  All Nodes — all `dp[mask]` over subsets of at most 20 items.
