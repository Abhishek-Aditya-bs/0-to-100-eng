# 02. Static Range Minimum Queries

> **CSES 1647** · [Task page](https://cses.fi/problemset/task/1647)
> **Difficulty** ★★★☆☆ · **Pattern** Sparse table, idempotent RMQ
> **LeetCode cousin** none — pure CP. The nearest relative is
> Sliding Window Maximum (LC 239), a different technique
> **Harness** FastIO required

---

## 1. The problem

Same shape as problem 01, one operator changed: given a fixed array of
`n` integers, answer `q` questions of the form "what is the **minimum**
value in positions `[a, b]`?" The array is never modified.

**Input.** First line: `n` and `q`. Second line: `n` integers
`x₁ … xₙ`. Then `q` lines, each with `a` and `b`.

**Output.** One line per query: `min(xₐ … x_b)`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` (1-indexed, inclusive) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
8 4
3 2 4 5 1 1 5 3
2 4
5 6
1 8
3 3

Output
2
1
1
4
```

Query `2 4` is `min(2, 4, 5) = 2`; query `1 8` scans the whole array
and finds the two `1`s. Note the answers are *values*, not positions.

---

## 2. What is really being asked

**The one-character change from problem 01 breaks the whole method.**
Prefix sums worked because addition has an inverse: you recover the
middle by subtracting the front. Minimum has no inverse. Knowing
`min(x₁…x₄) = 2` and `min(x₁…x₁) = 3` tells you nothing about
`min(x₂…x₄)`. There is no "prefix min" trick. Full stop.

**But minimum has something addition does not: idempotence.**
`min(v, v) = v`, so covering a range with two blocks that *overlap* is
harmless. That single property buys `O(1)` queries: precompute the
minimum of every power-of-two window, then cover any query with two
of them, overlapping in the middle. That is the **sparse table**.

**Why not a segment tree?** It would pass — `O(log n)` per query is
`2·10⁵ × 18 ≈ 3.6·10⁶` node visits. But there are no updates, so you
are paying a `log n` factor for flexibility you never use. Say that
trade-off out loud; it is the answer the problem is testing for.

---

## 3. Brute force

**The honest first idea.** For each query, loop `a` to `b` tracking a
running minimum. No precomputation at all.

**Cost.** Time `O(n·q)`, space `O(n)`.

```
worst range length  = n      = 2·10⁵
queries             = q      = 2·10⁵
comparisons         = n · q  = 4·10¹⁰
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `q` repetitions of the query `1 n` force a full scan
every time — the identical arithmetic that killed the rescan in
problem 01. The algorithm is wrong, not the constant factor.

**The tempting wrong fix** is a prefix-min array. It answers `[1, b]`
in `O(1)` and *nothing else*, because you cannot undo a minimum. If
you catch yourself writing `preMin[b] - preMin[a-1]`, stop.

---

## 4. Optimal approach

Build `sp[k][i]` = the minimum of the `2ᵏ` elements starting at `i`.
Level `k` is built from level `k-1` by joining two halves.

```
i        :   0    1    2    3    4    5    6    7
a[i]     :   3    2    4    5    1    1    5    3

sp[0][i] :   3    2    4    5    1    1    5    3   (len 1)
sp[1][i] :   2    2    4    1    1    1    3        (len 2)
sp[2][i] :   2    1    1    1    1                  (len 4)
sp[3][i] :   1                                      (len 8)
```

**Read it as:** each row holds the minimum of a window of length `2ᵏ`
sliding across the array, and row `k` is built from row `k-1` with one
`Math.min` per cell — `sp[k][i] = min(sp[k-1][i], sp[k-1][i+2ᵏ⁻¹])`.

- row `k` has `n - 2ᵏ + 1` valid start positions, so the rows get
  shorter as `k` grows; `⌊log₂ n⌋ + 1` rows in total
- `2ᵏ⁻¹` — the half-window offset, the second block's start

**Answering a query — the overlap is the whole trick.** Take
`[a, b] = [2, 4]`, which is `[l, r] = [1, 3]` zero-indexed, length `3`.
Round the length *down* to a power of two: `k = ⌊log₂ 3⌋ = 1`.

```
i        :   0    1    2    3    4
a[i]     :   3    2    4    5    1
query    :       [l=1 ·········· r=3]
block A  :       [ 1 ·· 2 ]              sp[1][1] = 2
block B  :             [ 2 ·· 3 ]        sp[1][2] = 4
overlap  :             ^ index 2 is in both blocks
answer   =   min(2, 4) = 2
```

**Read it as:** one block is anchored at the left end, one at the
right end, each of length `2ᵏ`; together they cover `[l, r]` with an
overlap in the middle, and because `min` is idempotent the double
count costs nothing.

- block B starts at `r - 2ᵏ + 1` so that it *ends* exactly at `r`
- `2ᵏ ≥ (r-l+1)/2`, which is why two blocks always suffice

**Never do this for sums.** Overlapping blocks would add the middle
twice. Sum is not idempotent, so sum gets prefix arrays (problem 01)
or a Fenwick tree (problem 03) instead.

**The steps.**

1. Build a `log` table: `log[1] = 0`, `log[i] = log[i>>1] + 1`.
   Integer arithmetic only — never `Math.log`.
2. Read the array into `sp[0]`.
3. For `k = 1 … K-1`, fill row `k` from row `k-1`.
4. Per query: `k = log[r-l+1]`, answer
   `min(sp[k][l], sp[k][r - 2ᵏ + 1])`.

**Invariant.** After row `k` is built, `sp[k][i]` equals the minimum of
`a[i … i+2ᵏ-1]` for every valid `i`, and no row is ever written again.

**Indexing convention.** The input and the queries are **1-indexed**;
the sparse table is **0-indexed**. Convert once, at the read site:
`l = nextInt() - 1`, `r = nextInt() - 1`. Do not convert anywhere else.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // integer log table: log[i] = floor(log2 i)
        int[] log = new int[n + 1];
        for (int i = 2; i <= n; i++) log[i] = log[i >> 1] + 1;
        int levels = log[n] + 1;

        // sp is 0-indexed; rows shrink as k grows (jagged)
        int[][] sp = new int[levels][];
        sp[0] = new int[n];
        for (int i = 0; i < n; i++) sp[0][i] = io.nextInt();

        for (int k = 1; k < levels; k++) {
            int rowLen = n - (1 << k) + 1;   // valid starts
            int half = 1 << (k - 1);
            sp[k] = new int[rowLen];
            int[] prev = sp[k - 1], cur = sp[k];
            for (int i = 0; i < rowLen; i++) {
                cur[i] = Math.min(prev[i], prev[i + half]);
            }
        }

        while (q-- > 0) {
            int l = io.nextInt() - 1;        // 1-idx -> 0-idx
            int r = io.nextInt() - 1;
            int k = log[r - l + 1];          // round len down
            int b = r - (1 << k) + 1;        // block B start
            io.println(Math.min(sp[k][l], sp[k][b]));
        }
        io.flush();
    }

    // ---------- harness, from 00-Java-Toolkit.md ----------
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

---

## 6. Complexity

`K = ⌊log₂ n⌋ + 1 = 18` at `n = 2·10⁵`.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rescan per query | `O(n·q)` | `O(n)` | **TLE**, ~400 s |
| Prefix minimum | `O(n+q)` | `O(n)` | **Wrong** — no inverse |
| Segment tree | `O(n + q log n)` | `O(n)` | Passes, over-built |
| Sparse table | `O(n log n + q)` | `O(n log n)` | **Accepted** |

Sparse-table memory: `18 × 2·10⁵` ints ≈ `14 MB`, inside the 512 MB
limit with room to spare.

---

## 7. Gotchas

- **There is no prefix minimum.** This is the conceptual trap of the
  problem. `min` has no inverse, so `preMin[b]` and `preMin[a-1]`
  cannot be combined. If a range-aggregate trick needs subtraction,
  check for an inverse before you write it.
- **Round the length *down*, never up.** `k = log[r-l+1]` uses the
  floor. Rounding up makes the blocks run past `r` and reports a
  minimum from outside the range.
- **Build the log table with integer shifts.** `(int) (Math.log(x) /
  Math.log(2))` is floating point: slow in a `2·10⁵` loop and wrong
  at exact powers of two, where it can land on `2.9999...`.
- **`levels` must be `log[n] + 1`, not `log[n]`.** With `n = 8` you
  need rows `k = 0…3`; stopping at `k = 2` makes the query `1 8`
  read a row that was never built.
- **1-indexed in, 0-indexed inside.** Subtract one exactly once, at
  the read. Halving the conversions halves the off-by-one surface.
- **`long` is not needed here.** Nothing is summed, so `int` is
  correct and keeps the 14 MB table from doubling.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you can name the algebraic
  property that decides the data structure. "Sum is invertible so
  prefix sums work; min is idempotent so a sparse table works" is the
  sentence that separates a memoriser from an engineer.
- **The follow-up they ask next.** "Now the array can be updated."
  The sparse table collapses — one write dirties `O(n log n)` cells.
  Switch to a segment tree, `O(log n)` for both operations. That is
  problem 04 in this folder (CSES 1649).
- **The exotic follow-ups, by name.** "How many values in `[a,b]`
  are below `k`?" — a **merge-sort tree**, `O(log² n)`. "What did the
  array look like before update `t`?" — a **persistent segment
  tree**. "Arbitrary aggregates, queries known in advance?" — **Mo's
  algorithm**, `O((n+q)√n)`.
- **Where the pattern transfers.** Sliding Window Maximum (LC 239) is
  the fixed-width cousin and wants a monotonic deque instead;
  noticing that a fixed window removes the need for a table is the
  same matching instinct.
