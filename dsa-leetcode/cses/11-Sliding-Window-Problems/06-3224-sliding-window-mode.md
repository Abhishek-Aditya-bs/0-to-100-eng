# 06. Sliding Window Mode

> **CSES 3224** · [Task page](https://cses.fi/problemset/task/3224)
> **Difficulty** ★★★★☆ · **Pattern** Segment tree on values, max-count descent
> **LeetCode cousin** Sliding Window Median (LC 480)
> **Harness** FastIO required — `n` values in, `n−k+1` values out

---

## 1. The problem

Slide a window of exactly `k` elements across `n` integers and report
the **mode** of each window — the value occurring most often, with the
**smallest** value winning any tie.

**Input.** Line 1: `n` and `k`. Line 2: `n` integers `x₁ … xₙ`.
**Output.** `n − k + 1` values: the mode of each window.

| Quantity | Bound |
|---|---|
| `n`, window `k` | `1 ≤ k ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Limits | 1.00 s, 512 MB |

**Example**

```
Input                   Output
8 3                     1 2 2 2 2 4
1 2 3 2 5 2 4 4
```

Window 1 `[1,2,3]`: everything occurs once, so the tie-break picks
`1`. Window 6 `[2,4,4]`: `4` occurs twice, so `4`.

---

## 2. What is really being asked

**This is an order-statistic window, and the order is over counts.**
Problem 05 kept one scalar. Here the query is two-level — "which key
has the largest count, and among those the smallest key" — and no
scalar answers it.

**The near-miss you must be able to refute.** The textbook `O(1)` mode
trick keeps `cnt[value]`, `bucket[c]` = the values with count `c`, and
`maxCnt`. An insert raises `maxCnt` by at most one; a delete lowers it
by at most one, and only when `bucket[maxCnt]` empties — so `maxCnt`
really is `O(1)`. **But the smallest value at that count is not**,
because `bucket[maxCnt]` is unordered. The tie-break buys the `log`.

**So put the order on the value axis.** Compress the values to ranks
`0 … m−1` *in sorted order* and build a segment tree over ranks whose
nodes store the **maximum count** in their subtree. Insert and delete
are point updates in `O(log m)`; "smallest value with the maximum
count" is a root-to-leaf descent that prefers the left child whenever
it still carries the global maximum, also `O(log m)`.

**The window invariant.** Leaf `r` holds the occurrences of rank `r`
in `v[i−k+1 … i]`, so `tree[1]` is the mode's count and the leftmost
leaf achieving it is the mode's rank.

**The shape.** Fixed-size window, **order statistic** — the family
LeetCode solves with two heaps. A heap cannot do this one: no ordered
tie-break, no cheap arbitrary delete. The value-axis tree is the
general weapon for rank / `k`-th / mode under insert and delete.

---

## 3. Brute force

Out loud: "for each window build a frequency map, then scan it for the
best `(count, −value)` pair."

**Cost.** Time `O(n · k)`, space `O(k)`.

```
n = 2·10⁵, k = 10⁵
(n − k + 1) · k ≈ 10⁵ × 10⁵ = 10¹⁰ map operations
Boxed Java does ~10⁷ such ops/s  ⇒  ~1000 s  ⇒  TLE (limit 1.00 s)
```

Keeping the map across slides and rescanning only for the maximum
drops this to `O(n · m)` — still `4·10¹⁰`, because the scan is the
expensive half, not the update.

---

## 4. Optimal approach

Build one segment tree over the sorted distinct values. Its leaves are
counts; every node is the maximum of its children.

```
ranks:   0   1   2   3   4   5   6   7     (5..7 = padding)
values:  1   2   3   4   5   –   –   –
cnt:  [  1   1   1   0   0   0   0   0 ]   window = [1, 2, 3]

                        max=1
                 ┌────────┴────────┐
               max=1             max=0
            ┌────┴────┐       ┌────┴────┐
          max=1     max=1   max=0     max=0
          ┌─┴─┐     ┌─┴─┐   ┌─┴─┐     ┌─┴─┐
          1   1     1   0   0   0     0   0

Descent: the root says the best count is 1. At every node take the
LEFT child if its max is still 1, else the right one. Left, left,
left → rank 0 → value 1.   mode = 1 ✓
```

**Why the descent lands on the smallest value.** Compression sorted
the ranks, so rank order *is* value order. Preferring the left child
whenever it can still reach the global maximum is literally "smallest
rank achieving the maximum". The tie-break costs nothing; it is a
property of the traversal.

**Trace across the sample.**

```
window      counts by value      maxCnt  leftmost  emit
[1,2,3]     1:1  2:1  3:1           1       1        1
[2,3,2]     2:2  3:1                2       2        2
[3,2,5]     2:1  3:1  5:1           1       2        2
[2,5,2]     2:2  5:1                2       2        2
[5,2,4]     2:1  4:1  5:1           1       2        2
[2,4,4]     2:1  4:2                2       4        4

output: 1 2 2 2 2 4
```

**Steps.**

1. **Compress**: clone, shuffle, sort, dedupe in place, then
   `Arrays.binarySearch` each value for its rank.
2. Round `m` up to a power of two `size`; allocate `int[2 * size]`.
   Leaf `r` sits at `r + size`, node `p`'s children at `2p`, `2p + 1`.
3. Sweep `i`: `add(r[i], +1)`, and `add(r[i−k], −1)` once `i ≥ k`.
4. From `i = k−1` on, emit `s[leftmostMax()]` — value, not rank.

**Why ranks outside the window never win.** Their counts are `0`, and
`k ≥ 1` forces `tree[1] ≥ 1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int size;    // leaf count, rounded up to a power of 2
    static int[] tree;  // tree[p] = max count in p's subtree

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();
        int[] v = new int[n];
        for (int i = 0; i < n; i++) v[i] = io.nextInt();

        int[] s = v.clone();
        shuffleSort(s);              // kills the quicksort worst case
        int m = 0;                   // dedupe in place -> s[0..m)
        for (int i = 0; i < n; i++)
            if (i == 0 || s[i] != s[i - 1]) s[m++] = s[i];
        int[] r = new int[n];        // r[i] = rank of v[i] in s
        for (int i = 0; i < n; i++)
            r[i] = Arrays.binarySearch(s, 0, m, v[i]);

        size = 1;                    // leaves padded to a power of 2
        while (size < m) size <<= 1;
        tree = new int[2 * size];

        for (int i = 0; i < n; i++) {
            add(r[i], 1);                     // element enters right
            if (i >= k) add(r[i - k], -1);    // element leaves left
            if (i >= k - 1) {
                if (i > k - 1) io.print(' ');
                io.print(s[leftmostMax()]);
            }
        }
        io.println();
        io.flush();
    }

    // cnt[leaf] += d, then repair maxima up the path to the root
    static void add(int leaf, int d) {
        int p = leaf + size;
        tree[p] += d;
        for (p >>= 1; p > 0; p >>= 1)
            tree[p] = Math.max(tree[2 * p], tree[2 * p + 1]);
    }

    // smallest rank whose count equals the global maximum
    static int leftmostMax() {
        int best = tree[1], p = 1;
        while (p < size) {
            p <<= 1;
            if (tree[p] < best) p |= 1;   // left cannot hold the max
        }
        return p - size;
    }

    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
    }

    // ---- 00-Java-Toolkit FastIO (trimmed to what is used) ----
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

        void print(Object o) { sb.append(o); }
        void println()       { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| Map rebuilt per window | `O(n·k)` | `O(k)` | `10¹⁰` — TLE |
| Kept map, rescan for max | `O(n·m)` | `O(m)` | `4·10¹⁰` — TLE |
| Count buckets, no order | `O(n)` | `O(n)` | wrong tie-break |
| Segment tree on values | `O(n log n)` | `O(n)` | ~0.34 s — accepted |

---

## 7. Gotchas

- **`tree[p] < best` sends you right; `<=` breaks everything.** The
  rule is "go left if the left child can still reach `best`".
- **Compression must sort, not hash.** The tie-break rests on rank
  order matching value order; a hash-assigned id destroys it, and the
  sample still passes.
- **Print `s[rank]`, not `rank`.** The tree speaks ranks, the judge
  wants values — indistinguishable whenever the values are `1 … m`.
- **`m = 1` is real** (all elements equal): `size = 1`, and `tree[1]`
  is root and leaf at once. Verify it before submitting.
- **Add before remove**, or with `k = 1` a count briefly hits `−1`.
- **One flush at the end** — `2·10⁵` `println` calls is toolkit trap 2
  and TLEs on its own.

---

## 8. Interview angle

- The probe is **"maintain an order statistic under insert and
  delete"**. Name all three tools: two heaps (median only, needs lazy
  deletion), an ordered multiset, and a BIT/segment tree on the
  *value* axis — the general one, covering `k`-th, rank and mode by
  descent. Reaching for the value axis is the senior move.
- **Say why the tie-break matters.** Without "smallest wins" this is
  `O(n)` with count-of-counts buckets. Spotting that one clause is
  what upgrades the solution, and it is what is being tested.
- **Expected follow-up:** "make it the median." Same tree, different
  descent — compare against the left subtree's *sum* of counts instead
  of its max. That is LC 480 without the two-heap bookkeeping.
- **Second follow-up:** "arbitrary `[l, r]` ranges, offline." Range
  mode is genuinely hard: no linear-space `O(polylog)` solution is
  known and the standard answer is `O(n√n)` sqrt decomposition.
  Knowing where the problem stops being easy is worth saying.
- **Transfers to** LC 480 Sliding Window Median, LC 239 Sliding Window
  Maximum (the cheap end of the family), and LC 315 Count of Smaller
  Numbers After Self (the same BIT-on-values idea).
