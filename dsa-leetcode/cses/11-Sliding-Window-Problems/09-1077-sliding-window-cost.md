# 09. Sliding Window Cost

> **CSES 1077** · [Task page](https://cses.fi/problemset/task/1077)
> **Difficulty** ★★★★☆ · **Pattern** Window median + split sums
> **LeetCode cousin** Min Moves to Equal Array Elements II — LC 462
> **Harness** FastIO required

## 1. The problem

For every window of `k` consecutive elements, report the **minimum
total cost** of making all `k` values equal, where raising or lowering
one element by `d` costs `d`. Print one cost per window.

**Input.** Line 1: `n` and `k`. Line 2: `x₁ x₂ … xₙ`.

**Output.** The `n − k + 1` minimum costs, in window order.

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 2 · 10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8 3
2 4 3 5 8 1 2 1

Output:
2 2 5 7 7 1
```

The first window `[2 4 3]` levels to `3` for `1 + 1 + 0 = 2`; the
fourth, `[5 8 1]`, levels to `5` for `0 + 3 + 4 = 7`.

## 2. What is really being asked

**The window invariant, in one sentence:** the window's values are held
so that one `O(log n)` query returns the median **and** the count and
sum of everything below it — which is exactly the data the cost formula
needs.

**Shape: two-heap / multiset for order statistics** — the same shape as
[08 Sliding Window Median](08-1076-sliding-window-median.md), with one
extra aggregate carried alongside the counts. If you have done 08, the
only new work here is the cost algebra.

**The costume comes off in one line.** "Make them equal at minimum
cost" is "minimise `Σᵢ |xᵢ − t|` over the target `t`", and the
minimiser of a sum of absolute deviations is the **median**. So this is
"sliding window median, then evaluate a sum" — say that in the first
thirty seconds and spend the rest on the aggregate.

**The number is big.** `k = 2·10⁵` elements, each up to `10⁹` away from
the target: the cost reaches `~5·10¹³`. Every accumulator here is a
`long` (toolkit trap 3).

## 3. Brute force

**The honest first idea.** Per window, sort the `k` values, take the
middle one, then sum the absolute differences.

**Cost.** Time `O(n · k log k)`, space `O(k)`.

```
n = 2·10⁵, k = 10⁵  ⇒  2·10¹⁰ · log k comparisons
Java does ~10⁸ simple ops/s  ⇒  hours  ⇒  TLE (limit 1.00 s)
```

**The half-fix that is still wrong.** Get the median cheaply with 08's
structure, then re-sum `Σ|xᵢ − med|` by walking the window. The median
is now `O(log k)`, but the **sum** is still `O(k)` — `2·10¹⁰` additions.
The sum has to become a query, not a scan.

## 4. Optimal approach

**Why the median.** Write `f(t) = Σᵢ |xᵢ − t|`. Nudging `t` right by
one unit costs `+1` for every element already below `t` and saves `1`
for every element above it, so

```
 slope of f at t  =  (# elements < t)  −  (# elements > t)
```

**Read it as:** `f` falls while fewer than half the elements are to the
left, and rises once more than half are. The turning point is the
median.

- `# elements < t` — how many window values sit strictly left of `t`
- the slope is a step function, so `f` is convex and piecewise linear

On the window `{1, 5, 8}`:

```
   t   :   0     1     3     5     7     8    10
  f(t) :  14    11     9     7     9    10    16
            \____\____ \     /     /____/
   slope:  -3      -1        +1       +3
                             ▲
                     minimum at t = 5 = the median
```

For even `k` the slope is `0` across the gap between the two middle
values, so every `t` in it is optimal — the lower median included. The
`⌈k/2⌉`-th-smallest query from 08 is reused unchanged.

**The formula, once the median is known.** Split the window at the
median `v`:

```
 cost = ( v·cntLo − sumLo )  +  ( sumHi − v·cntHi )
        └── raise the low ones ──┘ └─ lower the high ones ─┘
```

- `cntLo`, `sumLo` — count and sum of values **strictly below** `v`
- `cntHi = k − cntLo`, `sumHi = total − sumLo`, with `total` a running
  window sum maintained in `O(1)` per slide

**The trick that makes it free.** Run two Fenwick trees over the same
compressed ranks — one of counts (`bc`), one of value sums (`bs`). The
descent that locates the median already walks the prefix `[1 … pos]`,
so accumulating `bs[pos]` beside `bc[pos]` on every step down leaves
you holding `cntLo` and `sumLo` when you land. **One traversal, three
answers, no extra prefix query.**

Checked on window `[5 8 1]`, where `total = 14` and the median is `5`:
only the `1` lies strictly below, so `cntLo = 1`, `sumLo = 1`, and
`cost = (5·1 − 1) + ((14 − 1) − 5·2) = 4 + 3 = 7` — the sample's fourth
answer.

**The reasoning, in steps.**

1. Compress the values to ranks `1 … m` (sort a shuffled copy, dedupe,
   binary-search — toolkit trap 4).
2. Build Fenwick `bc[]` of counts and `bs[]` of sums over those ranks;
   insert the first `k`, tracking `total` as a plain `long`.
3. Per slide `+1` the arriving rank with its value, `−1` the departing
   one, and adjust `total`.
4. Descend for the `⌈k/2⌉`-th smallest, collecting `cntLo` and `sumLo`
   on the way, then evaluate the two-term cost formula.

**Invariant.** After every slide `bc` holds the window's rank histogram
and `bs` the matching value sums, so `total`, the median and both split
aggregates always describe the same `k` elements.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int m, LOG;
    static int[] bc;    // Fenwick of counts over ranks 1..m
    static long[] bs;   // Fenwick of value sums over the same ranks
    static int[] srt;   // distinct values, ascending
    static int accCnt;  // count strictly below median (set by kth)
    static long accSum; // their sum (set by kth)

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        srt = a.clone();
        shuffle(srt);
        Arrays.sort(srt);
        m = 1;
        for (int i = 1; i < n; i++)
            if (srt[i] != srt[m - 1]) srt[m++] = srt[i];
        int[] rk = new int[n];
        for (int i = 0; i < n; i++)
            rk[i] = Arrays.binarySearch(srt, 0, m, a[i]) + 1;

        bc = new int[m + 1];
        bs = new long[m + 1];
        LOG = Integer.highestOneBit(m);
        int half = (k + 1) / 2;
        long tot = 0;

        for (int i = 0; i < k; i++) {
            upd(rk[i], +1, a[i]);
            tot += a[i];
        }
        io.print(cost(k, half, tot));
        for (int r = k; r < n; r++) {
            upd(rk[r], +1, a[r]);
            upd(rk[r - k], -1, a[r - k]);
            tot += a[r] - a[r - k];
            io.print(" ");
            io.print(cost(k, half, tot));
        }
        io.println();
        io.flush();
    }

    // cost = sum |x - median| over the current window
    static long cost(int k, int half, long tot) {
        long med = srt[kth(half) - 1];
        long lower = med * accCnt - accSum;
        long upper = (tot - accSum) - med * (k - accCnt);
        return lower + upper;
    }

    static void upd(int i, int d, long v) {
        for (; i <= m; i += i & -i) { bc[i] += d; bs[i] += d * v; }
    }

    // Fenwick descent: t-th smallest + the prefix aggregates
    static int kth(int t) {
        int pos = 0; accCnt = 0; accSum = 0;
        for (int pw = LOG; pw > 0; pw >>= 1)
            if (pos + pw <= m && bc[pos + pw] < t) {
                pos += pw;
                t -= bc[pos];
                accCnt += bc[pos];
                accSum += bs[pos];
            }
        return pos + 1;
    }

    // toolkit trap 4: shuffle before Arrays.sort(int[])
    static void shuffle(int[] x) {
        Random rnd = new Random();
        for (int i = x.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = x[i]; x[i] = x[j]; x[j] = t;
        }
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in
                = new DataInputStream(System.in);
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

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
        void print(Object o) { sb.append(o); }
        void println()       { sb.append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Sort window, then sum | `O(n·k log k)` | `O(k)` | ~10¹¹ ops — TLE |
| Heap median + rescan sum | `O(n·k)` | `O(n)` | `2·10¹⁰` adds — TLE |
| Two Fenwicks + one descent | `O(n log n)` | `O(n)` | ~10⁷ ops — 0.2 s |

## 7. Gotchas

- **`long` everywhere on the cost path.** The answer reaches `5·10¹³`.
  `med * accCnt` with `med` declared `int` overflows silently — declare
  `med` as `long` so the multiplication promotes.
- **Ties belong to the high side.** Elements equal to the median
  contribute `x − v = 0` either way, and the descent's `accCnt` is
  naturally the strict prefix — leave it alone.
- **The lower median is fine for even `k`** (zero slope across the gap).
  Do not "improve" it to the average of the two middles: the mean is
  optimal for *squared* cost, not absolute cost.
- **Keep `total` in step with the Fenwick.** Do `tot += a[r] - a[r-k]`
  in the same block as the two `upd` calls, or a window reads a stale
  sum. `k = 1` must print `n` zeros — a wrong `half` shows up there
  first.

## 8. Interview angle

- **What is probed:** whether you can prove the median is optimal, not
  just recall it. The slope argument above is the whole proof and takes
  twenty seconds at a whiteboard — say "the derivative is
  `#below − #above`, so the minimum is where they balance".
- **The follow-up they ask next:** "what if the cost is squared?" Then
  the optimum is the **mean**, and the window answer becomes
  `Σx² − (Σx)²/k` — two running sums and no order statistic at all. It
  is a good check that you understand *why* the structure was needed.
- **Transfers to:** LC 462 Minimum Moves to Equal Array Elements II
  (this cost function over the whole array), LC 1478 Allocate Mailboxes
  (the same median cost inside a DP), LC 480 for the window half. The
  classic twist — "equal *and* strictly increasing" — is the same
  problem after subtracting `i` from `xᵢ`.
