# 07. Sliding Window Mex

> **CSES 3219** · [Task page](https://cses.fi/problemset/task/3219)
> **Difficulty** ★★★★☆ · **Pattern** Fixed window, first-zero descent
> **LeetCode cousin** First Missing Positive — LC 41 (the mex half)
> **Harness** FastIO required

## 1. The problem

You are given `n` integers and a window width `k`. Slide the window
left to right and, for every one of the `n − k + 1` positions, print the
**mex** of the values inside it — the smallest non-negative integer that
does **not** appear in that window.

**Input.** Line 1: `n` and `k`. Line 2: `x₁ x₂ … xₙ`.

**Output.** The `n − k + 1` mex values, in window order.

| Quantity | Bound |
|---|---|
| `n`, `k` | `1 ≤ k ≤ n ≤ 2 · 10⁵` |
| `xᵢ` | `0 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8 3
1 2 1 0 5 1 1 0

Output:
0 3 2 2 0 2
```

The first window `[1 2 1]` has no `0` at all, so its mex is `0`. The
second, `[2 1 0]`, holds `0 1 2` contiguously, so the first gap is `3`.

## 2. What is really being asked

**The window invariant, in one sentence:** the multiset inside
`[l, l+k−1]` is maintained exactly, and the answer is the leftmost
index of a count-zero bucket in the value range `0 … k`.

**Shape: fixed-size window.** Of the three sliding-window shapes —
fixed-size, shrinking two-pointer on a monotone predicate, and
two-heap/multiset for order statistics — this is the first and
simplest. The width never varies, so every step is one insert plus one
erase; there is no pointer race and no predicate to stay monotone in.
All the difficulty is in the *query*, not in the window bookkeeping.

**The bound that makes it finite.** `xᵢ` reaches `10⁹`, so a count array
over the value range is impossible — until you notice the window holds
only `k` numbers. Among the `k + 1` candidates `0, 1, …, k`, at most `k`
can be present, so **at least one is missing and mex ≤ k**. Every value
above `k` is noise: it can never be the answer and can never block one.
Clamp the universe to `0 … k` and the array is `2·10⁵` buckets, not
`10⁹`.

**Why no deque saves you here.** `mex` is not a min or a max, so the
monotonic-deque trick from LC 239 has nothing to prune with: an element
that is small *and* old is still not dominated, because presence
matters, not rank. What replaces the deque is a structure answering
"leftmost zero" over the count array in `O(log k)`.

## 3. Brute force

**The honest first idea.** For each of the `n − k + 1` windows, drop the
`k` values into a `boolean[k+1]`, then scan up from `0` for the first
`false`.

**Cost.** Time `O(n · k)`, space `O(k)`.

```
n = 2·10⁵, k = 10⁵  ⇒  n · k = 2·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**The half-fix that is still wrong.** "Keep a rolling `cnt[]`, and only
rescan from `0` for the mex." The counts then cost `O(1)` per step, but
the rescan is still `O(k)` each time — feed it `k = 10⁵` windows that
all answer `mex = k` and you are back to `2·10¹⁰`. Mex is not monotone
under a slide (adding raises it, removing lowers it), so you cannot
resume the scan from the previous answer either. The scan itself has to
go.

## 4. Optimal approach

**The count table as the window walks,** on the sample (`k = 3`, so only
buckets `0 … 3` matter and everything `≥ 4` is dropped):

```
a = 1 2 1 0 5 1 1 0        k = 3   ⇒   mex ∈ {0,1,2,3}

  window      cnt0 cnt1 cnt2 cnt3    leftmost zero
 [1 2 1]        0    2    1    0    →  0
 [2 1 0]        1    1    1    0    →  3
 [1 0 5]        1    1    0    0    →  2
 [0 5 1]        1    1    0    0    →  2
 [5 1 1]        0    2    0    0    →  0
 [1 1 0]        1    2    0    0    →  2
```

The `5`s never appear in the table — they are above `k` and cannot be
the mex.

**The descent,** shown on the window `[2 1 0]` where `cnt = 1 1 1 0`.
Each internal node stores the **minimum** count in its subtree, so a
subtree contains a zero exactly when its node reads `0`:

```
                    min = 0
              ┌────────┴────────┐
          min = 1            min = 0
        ┌─────┴─────┐      ┌─────┴─────┐
      cnt0=1     cnt1=1  cnt2=1     cnt3=0
        (0)        (1)     (2)        (3)

 root: left child reads 1 → no zero on the left → go right
 node(2-3): left child reads 1 → go right
 leaf 3 → mex = 3
```

**The reasoning, in steps.**

1. Clamp the universe: only values `0 … k` are tracked, because
   `mex ≤ k` always holds for a `k`-element window.
2. Build a segment tree over those `k + 1` buckets where a leaf holds
   the count of that value in the current window and an internal node
   holds the **min** of its two children.
3. Slide: for each new right edge, `+1` the arriving value's leaf and
   `−1` the departing value's leaf, repairing the `O(log k)` ancestors
   of each.
4. Query: from the root, step to the **left** child whenever it reads
   `0`, otherwise to the right child. You land on the leftmost leaf
   whose count is `0`.
5. The landing index is the mex.

**Invariant.** After every slide, leaf `v` equals the number of copies
of `v` inside the current window, and every internal node equals the
minimum over its leaves — so "leftmost leaf reading zero" is exactly
"smallest absent value".

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int K;       // window size; mex is always in 0 .. K
    static int size;    // leaf count, a power of two, >= K + 1
    static int[] tree;  // leaf = count of a value, node = subtree min

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        K = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        size = 1;
        while (size < K + 1) size <<= 1;
        tree = new int[size << 1];

        for (int i = 0; i < K; i++) add(a[i], +1);
        io.print(mex());
        for (int r = K; r < n; r++) {
            add(a[r], +1);
            add(a[r - K], -1);
            io.print(" ");
            io.print(mex());
        }
        io.println();
        io.flush();
    }

    // a value above K can never be the mex, so it is not tracked
    static void add(int v, int d) {
        if (v > K) return;
        int p = size + v;
        tree[p] += d;
        for (p >>= 1; p >= 1; p >>= 1)
            tree[p] = Math.min(tree[p << 1], tree[(p << 1) | 1]);
    }

    // walk down, preferring a left child that still has a zero
    static int mex() {
        int p = 1;
        while (p < size)
            p = tree[p << 1] == 0 ? (p << 1) : ((p << 1) | 1);
        return p - size;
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
| Rebuild + scan per window | `O(n·k)` | `O(k)` | `2·10¹⁰` ops — TLE |
| Rolling counts + rescan | `O(n·k)` worst | `O(k)` | same worst case — TLE |
| Min-segment-tree descent | `O(n log k)` | `O(k)` | ~10⁷ ops — comfortable |

A `TreeSet<Integer>` of the absent values is the same `O(n log k)` and
shorter to write, but it boxes on every insert and erase — toolkit traps
6 and 7. The `int[]` tree keeps the hot loop primitive.

## 7. Gotchas

- **Do not size the count array by value.** `xᵢ ≤ 10⁹`; sizing by `k`
  (plus one) is the entire trick. Values above `k` must be *ignored*,
  not clamped into bucket `k` — clamping would falsely mark `k` present
  and can only inflate the answer.
- **`size` must reach `K + 1`, not `K`.** The mex of a window that holds
  `0 … k−1` is `k`, so bucket `k` has to exist. Off by one here and the
  descent walks into a leaf that is not there.
- **`k = n` is legal** — exactly one window, so the loop body never
  runs. `k = 1` is legal too: each answer is `0` unless the element is
  `0`.
- **One `StringBuilder`, one flush.** Up to `2·10⁵` numbers; a
  `System.out.println` per window is toolkit trap 2 and TLEs on its own.
- **Counts, not booleans.** Duplicates are everywhere (`1` appears
  twice in the first window); a `boolean` present-flag erases the wrong
  value when one of two copies leaves.

## 8. Interview angle

- **What is probed:** whether you find the `mex ≤ k` bound unprompted.
  Interviewers plant the `10⁹` value range precisely to see if you
  reach for a `HashMap` or for the counting argument. Say the bound out
  loud — "a window of `k` items can block at most `k` of the `k+1`
  candidates" — before you name a data structure.
- **The follow-up they ask next:** "now the window is not fixed — answer
  the mex of an arbitrary `[l, r]` given offline." That is the same
  count tree under Mo's algorithm, or a persistent/merge-sort tree with
  "leftmost value whose last occurrence is `< l`".
- **The other follow-up:** "drop the segment tree." Bucket the `k+1`
  values into `√k` blocks with a per-block zero counter, find the first
  block holding a zero, scan inside it — `O(√k)` per query, no tree.
- **Transfers to:** LC 41 First Missing Positive (same mex-is-bounded
  argument, `mex ≤ n + 1`), and the LC 239 Sliding Window Maximum family
  for the `+1 / −1` slide skeleton — with the explicit note that the
  deque does not generalise to mex.
