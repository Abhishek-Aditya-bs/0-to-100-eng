# 26. Maximum Building II

> **CSES 1148** · [Task page](https://cses.fi/problemset/task/1148)
> **Difficulty** ★★★★★ · **Pattern** Histogram runs, then 2-D suffix sums
> **LeetCode cousin** Maximal Rectangle (85) — but every size at once
> **Harness** FastIO required (10⁶ numbers of output)

---

## 1. The problem

A forest of `n` rows and `m` columns; each square is empty (`.`) or has
a tree (`*`). For **every** building size `a × b` (`a` rows, `b`
columns), count the positions where it fits with no tree underneath.

**Input** — line 1: `n` and `m`. Then `n` lines of `m` characters.

**Output** — `n` lines of `m` integers; line `a`, column `b` is the
count for an `a × b` building.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 1000` |
| Answers to print | `n · m ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
4 7          24 17 13 9 6 3 1
...*.*.      16 9  7  5 3 1 0
.*.....      9  3  2  1 0 0 0
.......      3  0  0  0 0 0 0
......*
```

24 squares are empty, so 24 placements of `1 × 1`; the `(2,4)` entry is
5, the number of spots for a 2-row, 4-column building.

---

## 2. What is really being asked

**Name the parent technique.** "Largest all-empty rectangle" is the
`up[]`-heights-plus-monotonic-stack problem (LeetCode 84/85). This is
that problem with its output turned inside out: not the biggest
rectangle, but the **count for every size**.

**That inversion is the whole difficulty.** The classic stack hands you
a few *maximal* rectangles per bottom row, and you cannot add them up —
one `2 × 3` placement sits inside many of them and would be counted
many times. Each placement must be charged exactly once. Two decisions
do that: charge a placement to its **bottom row** (it has exactly one,
so the sum over bottom rows is a partition), and at a fixed bottom row
and height `a` notice that the columns supporting height `a` form
**maximal runs**, where a run of length `L` holds exactly `L − b + 1`
windows of width `b`. The rest is bookkeeping, not geometry.

---

## 3. Brute force

Build a 2-D prefix sum of tree counts; for each of the `n·m` sizes,
slide the rectangle over every position and test the count in `O(1)`.

**Cost.** Time `O(n²m²)`, space `O(nm)`.

```
n = m = 1000
sizes × positions = 10⁶ · 10⁶ = 10¹² ops
Java ~10⁸ ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**The obvious repair is still too slow.** Compute `up[r][c]`, then per
bottom row and per width `b` run a sliding-window minimum:

```
n · m · m = 1000 · 1000 · 1000 = 10⁹ ops  ⇒  ~10 s  ⇒  still TLE
```

**Read it as:** the repair removes one factor of `n` and leaves one of
`m`. Both must go; the target is `O(nm)`, the size of the output.

---

## 4. Optimal approach

Work one bottom row at a time on the histogram `h[c] = up[r][c]`.

```
row r = 3 of the sample,  h = 3 1 3 2 3 2 3

   a=3   █ . █ . █ . █      runs: 1, 1, 1, 1
   a=2   █ . █ █ █ █ █      runs: 1, 5
   a=1   █ █ █ █ █ █ █      runs: 7
         c=1 2 3 4 5 6 7
```

**Step 1 — charge each placement to its bottom row.** An `a × b`
building at columns `[c, c+b−1]` with bottom row `r` is legal iff
`min(h[c .. c+b−1]) ≥ a`. Summing over `r` counts each placement once.

**Step 2 — at threshold `a`, count windows inside runs.** Let `R[a][L]`
be the number of maximal runs of length exactly `L` at threshold `a`,
summed over all rows. Then

```
f(a,b) = Σ over L ≥ b of  R[a][L] · (L − b + 1)
```

**Read it as:** for size `a × b`, add up the width-`b` windows sitting
inside each run that is tall enough.

- `R[a][L]` — run-length histogram at threshold `a`, over all rows
- `L − b + 1` — windows of width `b` inside a run of length `L`

**Step 3 — split the sum so one pass serves every `b`.**

```
S0(b) = Σ_{L ≥ b} R[a][L]
S1(b) = Σ_{L ≥ b} R[a][L] · L
f(a,b) = S1(b) − (b − 1) · S0(b)
```

**Read it as:** sweep `b` downward accumulating a count `S0` (runs at
least `b` long) and their total length `S1`; each answer is then one
subtraction, because `(b−1)·S0` is the columns each run cannot start a
window in.

**Step 4 — get `R[a][L]` without looping over `a` per row.** A maximal
interval `[l, r]` is a run at threshold `a` exactly when `a` fits
inside it and cuts it off at both ends:

```
lo = max(h[l−1], h[r+1])     (outside heights, 0 past the edge)
hi = min(h[l .. r])          (the interval's own minimum)
[l,r] is a run for every a in (lo, hi]
```

**Read it as:** an interval survives as a run over a *contiguous band*
of thresholds, so one stack pop becomes one range update.

- `lo` — below it the neighbours join in, so the run is not maximal
- `hi` — above it the interval itself breaks apart; `hi ≤ lo` means
  the interval is never a maximal run, so skip it

A monotonic stack of increasing heights emits every such interval in
`O(m)` per row. Pop with `>=` so equal heights merge; the duplicate pop
then yields `hi = lo` and is skipped. Each interval becomes two writes
into a difference array over `a` at fixed `L`. Sweep `a` from `1` to
`n` applying the differences, then run the `S0/S1` pass.

**Invariant.** After rows `1..r` and thresholds `1..a`, `R[a][L]` is
exactly the number of maximal all-empty runs of length `L` at height
`a` over those rows — each emitted by exactly one stack pop.

Total `O(nm)`: the same order as the output, so it is optimal.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        int[] up = new int[m + 2];
        int[][] diff = new int[n + 3][m + 2];   // diff[a][L]
        int[] hs = new int[m + 2], ls = new int[m + 2];
        byte[] row = new byte[m + 2];

        for (int r = 1; r <= n; r++) {
            io.token(row);
            for (int c = 1; c <= m; c++)
                up[c] = row[c - 1] == '.' ? up[c] + 1 : 0;
            int top = 0;
            for (int c = 1; c <= m + 1; c++) {
                int h = c <= m ? up[c] : 0;   // sentinel flush
                int cur = c;
                while (top > 0 && hs[top - 1] >= h) {
                    int hh = hs[--top], left = ls[top];
                    int below = top > 0 ? hs[top - 1] : 0;
                    int lo = Math.max(below, h);
                    if (hh > lo) {            // run for a in (lo, hh]
                        int len = c - left;
                        diff[lo + 1][len]++;
                        diff[hh + 1][len]--;
                    }
                    cur = left;               // inherit left boundary
                }
                hs[top] = h; ls[top] = cur; top++;
            }
        }

        long[] runs = new long[m + 2], res = new long[m + 2];
        for (int a = 1; a <= n; a++) {
            int[] d = diff[a];
            for (int L = 1; L <= m; L++) runs[L] += d[L];
            long s0 = 0, s1 = 0;
            for (int b = m; b >= 1; b--) {
                s0 += runs[b];
                s1 += runs[b] * b;
                res[b] = s1 - (long) (b - 1) * s0;
            }
            for (int b = 1; b <= m; b++)
                io.writeLong(res[b], b == m ? '\n' : ' ');
        }
        io.flush();
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final byte[] ob = new byte[1 << 16];
        private final byte[] tmp = new byte[20];
        private int op = 0;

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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void token(byte[] dst) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int k = 0;
            while (c > ' ') { dst[k++] = (byte) c; c = read(); }
        }

        void writeLong(long v, char sep) {
            if (op + 24 > ob.length) flushOut();
            if (v == 0) ob[op++] = '0';
            int k = 0;
            while (v > 0) {
                tmp[k++] = (byte) ('0' + v % 10); v /= 10;
            }
            while (k > 0) ob[op++] = tmp[--k];
            ob[op++] = (byte) sep;
        }

        private void flushOut() {
            System.out.write(ob, 0, op); op = 0;
        }

        void flush() { flushOut(); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Prefix sum per size | `O(n²m²)` | `O(nm)` | `10¹²` ⇒ TLE |
| Window min per width | `O(nm²)` | `O(nm)` | `10⁹` ⇒ TLE |
| Runs + difference + suffix | `O(nm)` | `O(nm)` | `10⁶` ⇒ ~0.1 s |

---

## 7. Gotchas

- **Pop with `>=`, not `>`.** With `>` you emit the same span twice for
  equal heights and double-count runs. With `>=` the duplicate pop
  gives `hi == lo`, the `hh > lo` guard drops it, and `cur = left`
  carries the merged boundary forward.
- **`cur = left` is the correctness of the stack.** After a pop the new
  entry's left boundary is the popped entry's, not the current column;
  losing it silently shortens every run.
- **`s1` and `res` need `long`** — `(b−1)·S0` reaches `10⁹`, right at
  the `int` ceiling with no margin (toolkit trap 3).
- **Printing is a real cost.** `10⁶` numbers through `println` in a
  loop is an instant TLE (trap 2); even one `StringBuilder` allocates
  ~16 MB of chars plus a copy. Write bytes into a 64 kB buffer.
- `diff` is indexed `diff[hh + 1]` with `hh` up to `n`, so size it
  `n + 3` or the all-empty grid throws. Test on that grid: it must
  print `(n−a+1)(m−b+1)` everywhere, which catches nearly every
  off-by-one in one run.

---

## 8. Interview angle

- The probe is **"why not just sum the maximal rectangles?"** Answer:
  a placement lies inside many of them, so partition by bottom row and
  count windows inside runs. Say that before writing code.
- The follow-up is **"now make it `O(nm)`, not `O(nm²)`"** — the
  `S1(b) − (b−1)·S0(b)` rewrite. Any `Σ(L − b + 1)` over a suffix
  splits into a count and a sum, the same trick as Sum of Subarray
  Minimums (907).
- Transfers to LeetCode 84, 85 and 907: the "monotonic stack emits each
  maximal span exactly once" family.
