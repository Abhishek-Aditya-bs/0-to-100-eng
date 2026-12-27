# 11. Sliding Window Advertisement

> **CSES 3227** · [Task page](https://cses.fi/problemset/task/3227)
> **Difficulty** ★★★★★ · **Pattern** Windowed histogram rectangle
> **LeetCode cousin** Largest Rectangle in Histogram — LC 84
> **Harness** FastIO required

## 1. The problem

A fence has `n` boards of width `1` and height `xᵢ`. For every window of
`k` consecutive boards, print the area of the largest rectangular
advertisement that fits inside those boards — the largest rectangle in
that window's histogram.

**Input.** Line 1: `n` and `k`. Line 2: `x₁ x₂ … xₙ`.

**Output.** The `n − k + 1` maximum areas, in window order.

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
4 1 5 3 3 2 4 1

Output:
5 6 9 6 6 4
```

Window `[4 1 5]` can only manage `5 × 1`; window `[5 3 3]` takes all
three boards at height `3` for `9`.

## 2. What is really being asked

**The window invariant, in one sentence:** every candidate rectangle is
identified by the board that is its shortest, so the answer for a
window is the best of `k` candidates — each one a *clipped* version of
that board's maximal span.

**Shape: fixed-size window — with an aggregate that does not slide.**
Problem 10 worked because inversions have a clean delta on insert and
erase. Largest-rectangle has none: dropping the leftmost board can
destroy the winning rectangle, and the runner-up is tracked nowhere. So
the window bookkeeping is abandoned and the problem goes **offline** —
enumerate the candidates once, and for each work out *which windows it
is available in*.

**Two structures do the job.** The candidates split into "the whole
window at its minimum height" — a **monotonic deque**, the LC 239
skeleton — and everything else, which becomes a family of straight
lines in the window index `l`, answered by a **Li Chao tree**. Areas
reach `2·10¹⁴`, so every one of them is a `long` (toolkit trap 3).

## 3. Brute force

**The honest first idea.** Run the classic LC 84 monotonic-stack
histogram scan on each window independently.

**Cost.** Time `O(n · k)`, space `O(k)`.

```
n = 2·10⁵, k = 10⁵  ⇒  n · k = 2·10¹⁰ stack operations
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

That is already the *good* per-window algorithm — `O(k)`, not `O(k²)`.
The waste is structural: consecutive windows share `k − 1` boards and
each rebuild throws that away. With no delta available, the fix cannot
be incremental; it has to be offline.

## 4. Optimal approach

**Step 1 — name the candidates.** For every board `i` let `[Lᵢ, Rᵢ]` be
its **maximal span**: the widest run containing `i` in which `i` is a
shortest board. Both bounds come from one monotonic-stack pass
(previous / next strictly shorter board). Inside a window `[l, r]` the
best rectangle whose shortest board is `i` is that span **clipped to
the window**:

```
 area(i, l) = xᵢ · ( min(Rᵢ, r) − max(Lᵢ, l) + 1 ),   r = l + k − 1
```

**Read it as:** take board `i`'s natural span, cut off whatever sticks
out of the window, and multiply the surviving width by `xᵢ`.

- `Lᵢ`, `Rᵢ` — the first and last board of `i`'s maximal span
- the window's answer is the `max` over `i ∈ [l, r]`: every rectangle
  has a shortest board, and can be widened to that board's clipped span
  without losing height

**Step 2 — four clipping cases.** Which of the four applies depends on
how the span and the window overlap:

```
   span of board i      L ●────────────● R

   A   window       l ●──────────────────● r    clip none
   B   window            l ●─────────────● r    clip left
   C   window       l ●────────● r              clip right
   D   window            l ●────● r             clip both
```

For a *fixed* board `i`, each case holds over a contiguous **interval
of window starts `l`**, and the area is a straight line in `l`:

```
 A  xᵢ·(Rᵢ−Lᵢ+1)      const  l ∈ [Rᵢ−k+1, Lᵢ]
 B  xᵢ·(Rᵢ+1) − xᵢ·l  ↘      l ∈ [max(Lᵢ+1, Rᵢ−k+1), i]
 C  xᵢ·l + xᵢ·(k−Lᵢ)  ↗      l ∈ [i−k+1, min(Lᵢ, Rᵢ−k)]
 D  xᵢ·k              const  when the span covers the window
```

**Read it as:** case C substitutes `r = l + k − 1` into
`xᵢ·(r − Lᵢ + 1)`, which is why its slope is positive; case B keeps `r`
fixed at `Rᵢ` and loses width as `l` advances, so its slope is negative.

**Step 3 — case D is the sliding-window minimum.** If board `i`'s span
covers the whole window then every board in the window is at least as
tall as `xᵢ`, so `xᵢ` is a window minimum, and the best case-D value is
exactly `k · min(window)`. That is LC 239 — a **monotonic deque** of
indices with strictly increasing heights, front = the minimum:

```
 h = 4 1 5 3 3 2 4 1      k = 3      deque front → back, heights ↑

  i h[i]  pop back while h≥h[i]  drop front ≤ i−k  deque      answer
  0   4   —                      —                 [0:4]
  1   1   pop 0:4                —                 [1:1]
  2   5   —                      —                 [1:1, 2:5]  w0: 1·3
  3   3   pop 2:5                —                 [1:1, 3:3]  w1: 1·3
  4   3   pop 3:3                drop 1:1          [4:3]       w2: 3·3
  5   2   pop 4:3                —                 [5:2]       w3: 2·3
  6   4   —                      —                 [5:2, 6:4]  w4: 2·3
  7   1   pop 6:4, pop 5:2       —                 [7:1]       w5: 1·3
```

Each index is pushed and popped once, so the deque costs `O(n)`. Window
2 is decided here (`3·3 = 9`); window 5's `4` is not — that one is case
A, the `2 × 2` block.

**Step 4 — the other three cases are a Li Chao tree.** Each board
contributes up to three lines, each valid on its own interval of `l`.
"Insert a line over an interval, then ask the maximum at a point" is a
**Li Chao tree with segment insert**: push the line into the `O(log n)`
segment-tree nodes covering the interval and keep the usual Li Chao
champion inside each. Insert `O(log² n)`, query `O(log n)`.

**Invariant.** After all inserts the Li Chao structure answers, for
every window start `l`, the best candidate clipped on at most one side;
the deque answers the both-sides case. Their max is the answer.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int W;           // number of windows
    static long[] ka, kb;   // Li Chao: line a*x + b held at each node

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), k = io.nextInt();
        int[] h = new int[n];
        for (int i = 0; i < n; i++) h[i] = io.nextInt();
        W = n - k + 1;

        // maximal span [L, R] of every board, by monotonic stack
        int[] L = new int[n], R = new int[n], st = new int[n];
        int top = 0;
        for (int i = 0; i < n; i++) {
            while (top > 0 && h[st[top - 1]] >= h[i]) top--;
            L[i] = top == 0 ? 0 : st[top - 1] + 1;
            st[top++] = i;
        }
        top = 0;
        for (int i = n - 1; i >= 0; i--) {
            while (top > 0 && h[st[top - 1]] >= h[i]) top--;
            R[i] = top == 0 ? n - 1 : st[top - 1] - 1;
            st[top++] = i;
        }

        // case D: k * sliding window minimum, monotonic deque
        long[] ans = new long[W];
        int[] dq = new int[n];
        int head = 0, tail = 0;
        for (int i = 0; i < n; i++) {
            while (tail > head && h[dq[tail - 1]] >= h[i]) tail--;
            dq[tail++] = i;
            if (dq[head] <= i - k) head++;
            if (i >= k - 1) ans[i - k + 1] = (long) k * h[dq[head]];
        }

        ka = new long[4 * W];
        kb = new long[4 * W];
        Arrays.fill(kb, Long.MIN_VALUE / 4);
        for (int i = 0; i < n; i++) {
            long x = h[i];
            int a, b;
            a = Math.max(0, R[i] - k + 1);          // A: no clipping
            b = Math.min(W - 1, L[i]);
            if (a <= b)
                seg(1, 0, W - 1, a, b, 0, x * (R[i] - L[i] + 1));
            a = Math.max(Math.max(0, L[i] + 1), R[i] - k + 1);   // B
            b = Math.min(W - 1, i);
            if (a <= b) seg(1, 0, W - 1, a, b, -x, x * (R[i] + 1));
            a = Math.max(0, i - k + 1);                          // C
            b = Math.min(W - 1, Math.min(L[i], R[i] - k));
            if (a <= b) seg(1, 0, W - 1, a, b, x, x * (k - L[i]));
        }

        for (int l = 0; l < W; l++) {
            long q = query(l);
            if (q > ans[l]) ans[l] = q;
            if (l > 0) io.print(" ");
            io.print(ans[l]);
        }
        io.println();
        io.flush();
    }

    // insert line a*x+b, valid only on [ql, qr]
    static void seg(int nd, int lo, int hi, int ql, int qr,
                    long a, long b) {
        if (qr < lo || hi < ql) return;
        if (ql <= lo && hi <= qr) { add(nd, lo, hi, a, b); return; }
        int mid = (lo + hi) >>> 1;
        seg(nd << 1, lo, mid, ql, qr, a, b);
        seg(nd << 1 | 1, mid + 1, hi, ql, qr, a, b);
    }

    // Li Chao: keep the winner at the midpoint, push the loser down
    static void add(int nd, int lo, int hi, long a, long b) {
        while (true) {
            int mid = (lo + hi) >>> 1;
            if (a * mid + b > ka[nd] * mid + kb[nd]) {
                long ta = ka[nd], tb = kb[nd];
                ka[nd] = a; kb[nd] = b; a = ta; b = tb;
            }
            if (lo == hi) return;
            if (a * lo + b > ka[nd] * lo + kb[nd]) {
                nd = nd << 1; hi = mid;
            } else if (a * hi + b > ka[nd] * hi + kb[nd]) {
                nd = nd << 1 | 1; lo = mid + 1;
            } else return;
        }
    }

    static long query(int x) {
        int nd = 1, lo = 0, hi = W - 1;
        long res = ka[1] * x + kb[1];
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (x <= mid) { nd = nd << 1; hi = mid; }
            else { nd = nd << 1 | 1; lo = mid + 1; }
            long v = ka[nd] * x + kb[nd];
            if (v > res) res = v;
        }
        return res;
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
| LC 84 stack per window | `O(n·k)` | `O(k)` | `2·10¹⁰` ops — TLE |
| Deque + Li Chao segments | `O(n log² n)` | `O(n)` | ~0.2 s measured |

The deque half is `O(n)`; the `log²` is entirely the segment insert,
and most boards contribute one or two non-empty intervals.

## 7. Gotchas

- **`long` for every area and every line value.** `xᵢ·(Rᵢ+1)` alone
  reaches `2·10¹⁴`. Declare `long x = h[i];` *before* building the
  coefficients so the multiplications promote.
- **Empty intervals must be skipped.** All three cases can produce
  `a > b` (a span wider than `k` has no case A at all). Inserting a
  reversed interval silently poisons a node with a line that is not
  valid there.
- **`Long.MIN_VALUE / 4`, not `Long.MIN_VALUE`,** for the empty-node
  line: `a * x + b` is evaluated before any comparison, and
  `MIN_VALUE + something` wraps to a huge positive.
- **Pop with `>=` in both stack passes**, so a run of equal heights
  shares one maximal span. Anything else leaves spans that are not
  maximal, and the clipped areas come out short.
- **`k = n` gives `W = 1`** — the tree is one leaf with `lo == hi`.
  Run it before submitting, together with `k = 1`.

## 8. Interview angle

- **What is probed:** whether you can state the candidate theorem —
  "every rectangle widens until it is some board's maximal span, clipped
  to the window". Nobody gets to Li Chao in 45 minutes; the theorem plus
  "each board is then a line in `l`" is what they listen for.
- **The follow-up they ask next:** LC 84 itself, then LC 85 Maximal
  Rectangle (the same scan over a matrix's row prefixes), then "what if
  `k` varies per query?" — the same reduction with arbitrary `[l, r]`.
- **Say the cheap thing first:** `k · min(window)` is always achievable
  and often optimal, so open with the monotonic deque and the `O(n·k)`
  bound, then reach for the offline machinery.
- **Transfers to:** LC 84, LC 85, LC 239 Sliding Window Maximum (the
  deque verbatim), LC 907 Sum of Subarray Minimums (the same maximal
  span decomposition), and any "convex hull trick / Li Chao" problem —
  the lines here are as gentle an introduction as that technique gets.
