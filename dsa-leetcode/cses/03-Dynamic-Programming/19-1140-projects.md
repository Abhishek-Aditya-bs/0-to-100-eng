# 19. Projects

> **CSES 1140** · [Task page](https://cses.fi/problemset/task/1140)
> **Difficulty** ★★★☆☆ · **Pattern** Weighted interval scheduling
> **LeetCode cousin** Maximum Profit in Job Scheduling — LC 1235
> **Harness** FastIO required

## 1. The problem

There are `n` projects. Project `i` runs from day `aᵢ` to day `bᵢ`
inclusive and pays `pᵢ`. You can work on at most one project on any
given day, so two projects clash if they share even one day. Choose a
set of non-overlapping projects that maximises total pay.

**Input.** Line 1: `n`. Then `n` lines, each with `aᵢ bᵢ pᵢ`.

**Output.** One integer — the maximum money you can earn.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ`, `bᵢ` | `1 ≤ aᵢ ≤ bᵢ ≤ 10⁹` |
| `pᵢ` | `1 ≤ pᵢ ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input:
4
2 4 4
3 6 6
6 8 2
5 7 3

Output:
7
```

Taking `(2,4)` for 4 and `(5,7)` for 3 gives 7. The single fattest
project `(3,6)` pays only 6, and nothing else fits around it — day 6
is taken, so `(6,8)` is blocked and `(5,7)` is blocked.

## 2. What is really being asked

**This is weighted interval scheduling**, the canonical exhibit for
"greedy fails, DP works". Unweighted activity selection is solved by
always taking the earliest-finishing interval. Add weights and that
greedy dies instantly: the sample punishes it, since the earliest
finisher `(2,4)` happens to be right but for the wrong reason.

**Sorting by end day gives the DP an order.** Once projects are laid
out in increasing `b`, deciding about project `k` only ever needs
answers about projects that finished before it. The future never
feeds back into the past — that is what makes it a one-dimensional DP
rather than a search.

**The one non-obvious piece is the predecessor lookup.** "Best answer
using only projects that end before day `aₖ`" is a count: how many
sorted end days are strictly below `aₖ`. Binary search answers it in
`O(log n)`, and because end days are already sorted you need no extra
structure — no segment tree, no map.

**Days are up to `10⁹`, so never index by day.** Index by project
rank. That is the difference between a `2·10⁵`-cell array and a
`10⁹`-cell one that does not fit in 512 MB.

## 3. Brute force

**The honest first idea.** Every project is in or out, so try all `2ⁿ`
subsets and keep the best clash-free one. Time `O(2ⁿ · n)` — fine for
`n = 20`, absurd at `2·10⁵`.

**The first real improvement** is the same DP with a linear
predecessor scan: sort by end day, then for each `k` walk backwards
until you find a project ending before `aₖ`.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ backward steps
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

The sort is not the problem; the scan is. Replacing that scan with a
binary search is the whole optimisation.

## 4. Optimal approach

**The timeline for the sample,** sorted by end day:

```
day:      1   2   3   4   5   6   7   8
(2,4) 4       #---#---#
(3,6) 6           #---#---#---#
(5,7) 3                   #---#---#
(6,8) 2                       #---#---#
```

`(2,4)` and `(5,7)` are the only pair with no shared column, and
`4 + 3 = 7` beats every single project on its own.

**The DP, stated flat:**

| Piece | Definition |
|---|---|
| State | `dp[k]` = best pay using only the first `k` sorted projects |
| Transition | `dp[k] = max(dp[k−1], p + dp[c])`, `c` = predecessor |
| Base case | `dp[0] = 0` — no projects, no money |
| Answer | `dp[n]`, the last cell |
| Order | `k = 1 … n`, projects sorted by increasing end day |

**Read it as:** at each project you either skip it and inherit
`dp[k−1]`, or take it, collect `p`, and jump back to the best answer
that was already complete before the project started.

- `c` = the number of projects whose end day is `< aₖ`. Because the
  end array is sorted, that is a plain lower-bound binary search.
- `dp[c]` is exactly "the best over everything that finished in time",
  so no interval bookkeeping is needed at all.

**Invariant.** After the `k`-th step, `dp[k]` is the optimum over every
clash-free subset of the first `k` projects, and `dp` is
non-decreasing in `k`.

The steps:

1. Read `a`, `b`, `p` into three primitive arrays.
2. Sort the project indices by end day by packing
   `(b << 20) | index` into one `long` — toolkit §4.2, no boxing.
3. Materialise `starts[]`, `ends[]`, `rew[]` in sorted order.
4. Sweep `k = 1 … n`. Lower-bound `starts[k−1]` inside `ends[0 … k−2]`
   to get `c`, then take the max of skip and take.
5. Print `dp[n]`.

**The table filled in for the sample.** Sorted order is
`(2,4,4), (3,6,6), (5,7,3), (6,8,2)`:

```
k   project    start  ends seen   c   skip  take   dp[k]
0   —            —    —          —    —     —        0
1   (2,4,4)      2    []         0    0     4+0=4    4
2   (3,6,6)      3    [4]        0    4     6+0=6    6
3   (5,7,3)      5    [4,6]      1    6     3+4=7    7
4   (6,8,2)      6    [4,6,7]    1    7     2+4=6    7
```

Row `k = 3` is the whole problem in one line: start day 5 pushes `c`
to 1, so taking `(5,7)` inherits `dp[1] = 4` and reaches 7.

**Note this is 0/1 knapsack in disguise.** Each project is taken at
most once, and the "remaining capacity" dimension has collapsed into a
single predecessor index because the conflict structure is an
interval, not a sum. It is the *maximise* variant, not *count*.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n], b = new int[n];
        int[] p = new int[n];
        long[] key = new long[n];        // end day high, index low
        for (int i = 0; i < n; i++) {
            a[i] = io.nextInt();
            b[i] = io.nextInt();
            p[i] = io.nextInt();
            key[i] = ((long) b[i] << 20) | i;
        }
        Arrays.sort(key);

        int[] starts = new int[n], ends = new int[n];
        long[] rew = new long[n];
        for (int k = 0; k < n; k++) {
            int i = (int) (key[k] & 0xFFFFF);
            starts[k] = a[i];
            ends[k] = b[i];
            rew[k] = p[i];               // widened to long here
        }

        long[] dp = new long[n + 1];
        for (int k = 1; k <= n; k++) {
            int s = starts[k - 1];
            int lo = 0, hi = k - 1;      // first end >= s, in [0,k-1)
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (ends[mid] < s) lo = mid + 1;
                else hi = mid;
            }
            long take = rew[k - 1] + dp[lo];
            dp[k] = Math.max(dp[k - 1], take);
        }
        io.println(dp[n]);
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All subsets | `O(2ⁿ · n)` | `O(n)` | hopeless past n=25 |
| Sort + linear scan | `O(n²)` | `O(n)` | ~200 s, TLE |
| Sort + binary search | `O(n log n)` | `O(n)` | ~0.15 s, AC |

The sort dominates. Everything after it is `2·10⁵` binary searches of
depth 18 over one cached `int[]`.

## 7. Gotchas

- **The answer overflows `int`.** `2·10⁵ × 10⁹ = 2·10¹⁴`, about `10⁵`
  times past `int` (toolkit trap 3). `dp[]` and `rew[]` are `long`;
  widen `p[i]` when you copy it, not after you have added it.
- **End days are inclusive.** A project ending on day 6 blocks another
  starting on day 6. The predecessor test is `ends[mid] < s`, strict.
  Using `<=` silently double-books a day and overpays.
- **Do not index by day.** `10⁹` days will not fit; coordinate
  compression is possible but pointless here — rank order is enough.
- **Greedy is wrong in two obvious ways.** Highest pay first fails on
  one long fat project blocking two medium ones; earliest end first is
  the *unweighted* algorithm and ignores `p` entirely.
- **Sort by end, not by start.** Sorting by start day gives a DP whose
  transition looks backwards into an unfinished region and needs a
  suffix maximum instead. It works, but end-sorted is the version to
  memorise.
- **Pack the sort key.** `b ≤ 10⁹` takes 30 bits and the index takes
  20, so `(long) b << 20 | i` is safe and avoids boxing `2·10⁵`
  comparator objects (toolkit trap 4).

## 8. Interview angle

- This is the classic "**show me that greedy fails, then fix it**"
  question. Have a two-interval counterexample ready before you write
  any code: `(1,10,10)` versus `(1,5,6)` plus `(6,10,6)`.
- The follow-up is nearly always **"which projects did you pick?"**
  Keep a `choice[k]` flag (did `take` win?) and walk back from `n`:
  when `choice[k]` is set, record project `k−1` and jump to `c`,
  otherwise step to `k−1`.
- A harder follow-up: **"you may run two projects in parallel."**
  That breaks the one-dimensional state and becomes a min-cost-flow
  or a `dp[k][machines]` problem — say so rather than guessing.
- Transfers to LC 1235 Maximum Profit in Job Scheduling (identical),
  LC 435 Non-overlapping Intervals (unweighted, greedy is optimal),
  and LC 2008 Maximum Earnings From Taxi (same DP, indexed by day
  because the day range is small).
