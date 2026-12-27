# 10. Sliding Window Inversions

> **CSES 3223** · [Task page](https://cses.fi/problemset/task/3223)
> **Difficulty** ★★★★☆ · **Pattern** Fixed window, delta-maintained BIT
> **LeetCode cousin** Count of Smaller Numbers After Self — LC 315
> **Harness** FastIO required

## 1. The problem

Given `n` integers and a width `k`, print the number of **inversions**
inside every window of `k` consecutive elements. An inversion is a pair
of positions `i < j` inside the window with `xᵢ > xⱼ` — a bigger value
standing to the left of a smaller one.

**Input.** Line 1: `n` and `k`. Line 2: `x₁ x₂ … xₙ`.

**Output.** The `n − k + 1` inversion counts, in window order.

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
1 2 3 2 5 2 4 4

Output:
0 1 1 1 2 0
```

`[1 2 3]` is sorted, so `0`. `[5 2 4]` has `(5,2)` and `(5,4)`, so `2`.
Equal values, as in `[2 4 4]`, are **not** an inversion.

## 2. What is really being asked

**The window invariant, in one sentence:** a Fenwick tree holds the
rank histogram of the current window and a `long` holds its inversion
count, and each slide repairs both with two `O(log n)` queries.

**Shape: fixed-size window with a delta-maintained aggregate.** Of the
three shapes this is the first — nothing shrinks, nothing races — but
it teaches the most transferable idea in the whole category:

> A fixed window can carry *any* aggregate cheaply, provided you can
> compute the **delta** of dropping the leftmost element and the delta
> of appending the rightmost one.

**So the real question is two counting questions.** Inversions decompose
per element:

- the element leaving, `xₗ`, is the **leftmost**, so every inversion it
  owns is a pair with something smaller to its right — it takes away
  exactly `#{x in window : x < xₗ}`;
- the element arriving, `xᵣ`, is the **rightmost**, so every inversion
  it creates is a pair with something bigger to its left — it adds
  exactly `#{x in window : x > xᵣ}`.

No other pair changes: any pair of survivors keeps both its values and
its relative order. **That is the whole algorithm** — the rest is a
structure that counts "how many below / above a value" in `O(log n)`.

**The count is big.** A reversed window of `k = 2·10⁵` has
`k(k−1)/2 ≈ 2·10¹⁰` inversions — ten times past `int` (toolkit trap 3).

## 3. Brute force

**The honest first idea.** For each window, double-loop over its pairs
and count `xᵢ > xⱼ`.

**Cost.** Time `O(n · k²)`, space `O(1)`.

```
n = 2·10⁵, k = 10⁵  ⇒  n·k²/2 = 10¹⁵ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~10⁷ s  ⇒  hopeless
```

**The half-fix that is still wrong.** Merge-sort each window from
scratch: `O(n · k log k)` ≈ `10¹¹`, still three orders over. Counting
each window *independently* is the mistake, not the method used. The
windows overlap in `k − 1` elements — carry the answer forward.

## 4. Optimal approach

**The slide, drawn.** One step from `[3 2 5]` to `[2 5 2]` on the
sample:

```
   index:   2   3   4   5
   value:   3   2   5   2
          └───────────┘            window before: inversions = 1
              └───────────┘        window after
              ▲           ▲
          3 leaves     2 arrives

  3 leaves : it was leftmost, so it loses one pair for every
             smaller value still inside {2, 5}  →  −1   (the 2)
  2 arrives: it is rightmost, so it gains one pair for every
             bigger value already inside {2, 5}  →  +1   (the 5)

  inversions: 1 − 1 + 1 = 1        ✓ matches the sample
```

**Order matters:** remove first, then add. Query "how many are smaller
than `xₗ`" while `xₗ` is still in the tree (a strict `<` query never
counts `xₗ` itself), delete it, and only then count the values bigger
than `xᵣ` — otherwise the arriving element is compared against a window
that still holds the departed one.

**The counting structure.** Compress the values to ranks `1 … m` and
keep a Fenwick tree of counts. With `pre(i)` = number of window
elements of rank `≤ i`:

```
 leaving xₗ :  minus  pre(rank(xₗ) − 1)         strictly smaller
 arriving xᵣ:  plus   (k − 1) − pre(rank(xᵣ))   strictly bigger
```

**Read it as:** the first is a prefix count below the leaving value;
the second is "everything currently present, minus everything `≤` the
arriving value".

- `k − 1` — the tree holds exactly that many elements at the moment of
  the second query, because the leaver is already out and the arriver is
  not yet in
- `pre(rank(xᵣ))` uses `rank`, not `rank − 1`, so **ties are excluded**
  from the count — equal values are not inversions

**The Fenwick trace** on the step above (ranks of `[1,2,3,4,5]`, window
`{3, 2, 5}` → ranks `3, 2, 5`):

```
  bit counts by rank :  1:0  2:1  3:1  4:0  5:1      (before)
  remove 3 → pre(2) = 1  ⇒  inv −= 1                 (the single 2)
  bit counts by rank :  1:0  2:1  3:0  4:0  5:1
  add 2 → (k−1) − pre(2) = 2 − 1 = 1  ⇒  inv += 1    (the 5)
  bit counts by rank :  1:0  2:2  3:0  4:0  5:1      (after)
```

**Seeding the first window.** Insert `x₀ … x_{k−1}` left to right and,
just before inserting `xᵢ`, add `i − pre(rank(xᵢ))` — the number of
already-placed elements that are bigger. That is the textbook
BIT inversion count, `O(k log k)`.

**Invariant.** After every slide, `inv` equals the number of inverted
pairs inside the current window and the Fenwick tree holds exactly that
window's rank histogram.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int m;
    static int[] bit;   // Fenwick of counts over ranks 1..m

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
        int[] rk = new int[n];
        for (int i = 0; i < n; i++)
            rk[i] = Arrays.binarySearch(srt, 0, m, a[i]) + 1;

        bit = new int[m + 1];
        long inv = 0;
        for (int i = 0; i < k; i++) {    // seed the first window
            inv += i - pre(rk[i]);       // already placed, bigger
            upd(rk[i], +1);
        }
        io.print(inv);
        for (int r = k; r < n; r++) {
            int l = r - k;
            inv -= pre(rk[l] - 1);       // a[l] over smaller right
            upd(rk[l], -1);
            inv += (k - 1) - pre(rk[r]); // bigger left over a[r]
            upd(rk[r], +1);
            io.print(" ");
            io.print(inv);
        }
        io.println();
        io.flush();
    }

    static void upd(int i, int d) {
        for (; i <= m; i += i & -i) bit[i] += d;
    }

    static int pre(int i) {
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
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
| Pairs per window | `O(n·k²)` | `O(1)` | `10¹⁵` ops — hopeless |
| Merge sort per window | `O(n·k log k)` | `O(k)` | `10¹¹` ops — TLE |
| BIT + slide deltas | `O(n log n)` | `O(n)` | ~10⁷ ops — 0.3 s |

## 7. Gotchas

- **`inv` is a `long`.** Up to `2·10¹⁰` for a reversed window; an `int`
  wraps and the wrap is silent. The reversed array is also the easiest
  self-test: `k = n` must print `n(n−1)/2`.
- **Remove before you add.** Reversing the two blocks compares the
  arriving element against a window that still contains the leaver, and
  the error is a slow drift, not a crash.
- **Strictness in both queries.** `pre(rank − 1)` for the leaver and
  `pre(rank)` for the arriver. Equal values must fall out of both
  counts; a duplicate-heavy test is the one that catches this.
- **`(k − 1)`, not `k`,** in the arriving term — at that instant the
  tree holds the `k − 1` survivors.
- **Compress once, before the loop** (toolkit trap 6), and shuffle
  before `Arrays.sort` (trap 4).

## 8. Interview angle

- **What is probed:** whether you see that the two overlapping windows
  share `k − 1` elements and every pair among them is unchanged. State
  the delta argument first — it is the reusable insight, and the data
  structure is then an implementation detail you can swap.
- **The follow-up they ask next:** "count inversions in the whole array"
  (LC 493 / the classic merge-sort count), then "support point updates
  and range inversion queries" — which is where a merge-sort tree or a
  sqrt-decomposition with per-block BITs enters.
- **Transfers to:** LC 315 Count of Smaller Numbers After Self (the
  same BIT-over-ranks counting), LC 493 Reverse Pairs and LC 327 Count
  of Range Sum — one skeleton: scan, query a prefix structure, insert.
