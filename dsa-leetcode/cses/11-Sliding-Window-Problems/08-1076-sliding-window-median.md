# 08. Sliding Window Median

> **CSES 1076** · [Task page](https://cses.fi/problemset/task/1076)
> **Difficulty** ★★★★☆ · **Pattern** Window order statistic
> **LeetCode cousin** Sliding Window Median — LC 480 (exact match)
> **Harness** FastIO required

## 1. The problem

Given `n` integers and a window width `k`, print the median of every
window of `k` consecutive elements, left to right. The median is the
middle value after sorting; when `k` is even, **the smaller of the two
middle values** is taken.

**Input.** Line 1: `n` and `k`. Line 2: `x₁ x₂ … xₙ`.

**Output.** The `n − k + 1` medians, in window order.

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
3 4 5 5 2 1
```

Window `[2 4 3]` sorts to `2 3 4`, so its median is `3`; the last
window `[1 2 1]` sorts to `1 1 2`, median `1`.

## 2. What is really being asked

**The window invariant, in one sentence:** the window's `k` values are
held in a structure that answers "give me the `⌈k/2⌉`-th smallest" in
`O(log k)`, and every slide is one insert plus one erase into it.

**Shape: two-heap / multiset for order statistics** — the third of the
three shapes, and the one people fumble. A monotonic deque answers min
and max because those are *extremes*: one element dominates all older,
worse ones. A median is an **interior** order statistic — nothing
dominates, any element can still become the answer, so nothing may be
discarded early. That is why LC 239 is `O(n)` and LC 480 is
`O(n log k)`.

**"Lower median" is just an index.** Fix the target rank once and stop
thinking about parity: the answer is the `⌈k/2⌉`-th smallest, which is
`(k + 1) / 2` in integer arithmetic. `k = 3 → 2nd`; `k = 4 → 2nd` of
four, the smaller middle. No `k % 2` branch anywhere.

**Only the order matters.** `xᵢ` reaches `10⁹`, so compress the values
to ranks `1 … m` once up front; the sliding phase then works on small
integers and converts back only when printing.

## 3. Brute force

**The honest first idea.** Sort each window and take element
`(k − 1) / 2`.

**Cost.** Time `O(n · k log k)`, space `O(k)`.

```
n = 2·10⁵, k = 10⁵  ⇒  n · k log k ≈ 2·10¹⁰ · 17 comparisons
Java does ~10⁸ simple ops/s  ⇒  hours  ⇒  TLE (limit 1.00 s)
```

**The half-fix that is still wrong.** Keep the window in a sorted
`int[]`, binary-search the two positions per slide, `arraycopy` the
shift. The search is `O(log k)`, the shift is `O(k)` — `2·10¹⁰` moved
ints. `arraycopy` is fast per byte, not `10⁴×` fast.

## 4. Optimal approach

**The mental model: two balanced halves.** Split the window into a low
half `lo` (a max-heap or a multiset read from its top) and a high half
`hi` (a min-heap), sized so that `lo` is never smaller:

```
   window [4 3 5],  k = 3,  |lo| = ⌈3/2⌉ = 2,  |hi| = 1

        lo  (top = max)          hi  (top = min)
      ┌───────────────┐        ┌───────────────┐
      │     3   4     │        │       5       │
      └───────────────┘        └───────────────┘
              ▲
          top = 4 = the median
```

**Invariant:** `|lo| = ⌈k/2⌉`, `|hi| = ⌊k/2⌋`, and
`max(lo) ≤ min(hi)`. Those three facts force `max(lo)` to be the lower
median, for every `k`, odd or even.

**The trace across the sample** (`a = 2 4 3 5 8 1 2 1`, `k = 3`):

```
 step   window      lo (low half)   hi (high half)   median
   1   [2 4 3]        {2, 3}            {4}            3
   2   [4 3 5]        {3, 4}            {5}            4
   3   [3 5 8]        {3, 5}            {8}            5
   4   [5 8 1]        {1, 5}            {8}            5
   5   [8 1 2]        {1, 2}            {8}            2
   6   [1 2 1]        {1, 1}            {2}            1
```

Step 4 is the instructive one: `3` leaves `lo` and `1` arrives into
`lo`, so the sizes still balance — but had `1` landed in `hi` you would
have to push `min(hi)` back across. **That cross-and-rebalance dance,
plus deleting an arbitrary element from the middle of a heap, is where
the two-heap solution goes wrong under interview pressure.**

**The Java refinement: one Fenwick tree instead of two heaps.**
`PriorityQueue` cannot delete an arbitrary element, so the heap version
needs lazy deletion with a pending-removals map — boxing in the hot
loop (toolkit traps 6 and 7) and two more invariants to hold. Replace
both halves with a **count array over the compressed ranks** in a
Fenwick tree, queried by descent:

```
 values [1,2,3,4,5,8] → ranks 1..6.  Window {3,4,5} is ranks 3,4,5.
 Want the 2nd smallest, so t = 2, pos = 0.

  pw   cand=pos+pw   tree[cand]   test          action
   4        4            2        2 < 2 ? no    keep pos = 0
   2        2            0        0 < 2 ? yes   pos = 2, t = 2
   1        3            1        1 < 2 ? yes   pos = 3, t = 1
                                       answer rank = pos + 1 = 4
                                       value  = srt[4 - 1] = 4
```

**Read it as:** walk down from the largest power of two, stepping right
whenever the block you would skip does not yet contain `t` elements.
You land on the largest rank whose prefix count is still `< t`, so
`pos + 1` is the `t`-th smallest.

**The reasoning, in steps.**

1. Sort a copy, dedupe, and map each `xᵢ` to its rank `1 … m` by
   binary search. Shuffle before sorting (toolkit trap 4).
2. Fenwick tree `bit[1..m]` over rank counts, all zero.
3. Insert the first `k` ranks, print the `⌈k/2⌉`-th smallest.
4. Per slide `+1` the arriving rank, `−1` the departing rank, query
   again — two updates and one descent, each `O(log m)`.
5. Map the rank back through the deduped array to print a value.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int m;      // number of distinct values
    static int[] bit;  // Fenwick over ranks 1..m, storing counts
    static int LOG;    // highest power of two <= m

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        int[] srt = a.clone();
        shuffle(srt);
        Arrays.sort(srt);
        m = 1;
        for (int i = 1; i < n; i++)
            if (srt[i] != srt[m - 1]) srt[m++] = srt[i];
        int[] rank = new int[n];
        for (int i = 0; i < n; i++)   // every value is present: exact
            rank[i] = Arrays.binarySearch(srt, 0, m, a[i]) + 1;

        bit = new int[m + 1];
        LOG = Integer.highestOneBit(m);
        int half = (k + 1) / 2;   // lower median = half-th smallest

        for (int i = 0; i < k; i++) upd(rank[i], +1);
        io.print(srt[kth(half) - 1]);
        for (int r = k; r < n; r++) {
            upd(rank[r], +1);
            upd(rank[r - k], -1);
            io.print(" ");
            io.print(srt[kth(half) - 1]);
        }
        io.println();
        io.flush();
    }

    static void upd(int i, int d) {
        for (; i <= m; i += i & -i) bit[i] += d;
    }

    // smallest rank whose prefix count is >= t (Fenwick descent)
    static int kth(int t) {
        int pos = 0;
        for (int pw = LOG; pw > 0; pw >>= 1)
            if (pos + pw <= m && bit[pos + pw] < t) {
                pos += pw;
                t -= bit[pos];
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
| Sort each window | `O(n·k log k)` | `O(k)` | ~10¹¹ ops — TLE |
| Sorted array + shift | `O(n·k)` | `O(k)` | `2·10¹⁰` moves — TLE |
| Two heaps, lazy delete | `O(n log k)` | `O(n)` | passes, boxes heavily |
| Fenwick rank + descent | `O(n log n)` | `O(n)` | ~10⁷ ops — 0.3 s |

## 7. Gotchas

- **`(k+1)/2`, not `k/2`.** CSES wants the *lower* median on even `k`.
  `k/2` gives the upper one and fails only on even-`k` tests — the
  slowest kind of bug to find.
- **Duplicates are a multiset, not a set.** Equal values share a rank,
  so the leaf holds a **count**; a present-flag erases both copies at
  once.
- **Compress before you slide.** One sort plus `n` binary searches is
  `O(n log n)`; a `HashMap<Integer,Integer>` lookup per slide is toolkit
  trap 6. Shuffle first — `Arrays.sort(int[])` has an adversarial `O(n²)`
  case (toolkit §4.2).
- **`LOG` must be a power of two ≤ m.** Seeding the descent with `m`
  itself walks off the end of `bit[]` on the first step.
- **One `StringBuilder`, one flush** — `2·10⁵` numbers (trap 2).

## 8. Interview angle

- **What is probed:** whether you can say *why* a deque fails here. The
  crisp answer — "a deque prunes dominated elements, and for an interior
  order statistic nothing is dominated" — separates people who
  memorised LC 239 from people who understand it.
- **The follow-up they ask next:** "do it with two heaps, and delete
  the element that leaves." That pushes you into lazy deletion: a
  removal count per value, popping stale tops, and tracking *effective*
  sizes rather than physical ones.
- **Transfers to:** LC 480 (this problem verbatim), LC 295 Find Median
  from Data Stream (the same two halves with no erase), and every
  "k-th smallest in a range" problem — the Fenwick descent is the
  reusable half.
