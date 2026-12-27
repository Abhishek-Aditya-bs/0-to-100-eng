# 02. Filled Subgrid Count II

> **CSES 3414** · [Task page](https://cses.fi/problemset/task/3414)
> **Difficulty** ★★★★☆ · **Pattern** Histogram counting, monotonic stack
> **LeetCode cousin** Count Submatrices With All Ones (LC 1504) and
> Maximal Rectangle (LC 85)
> **Harness** FastIO required

---

## 1. The problem

Same grid as [01](01-3413-filled-subgrid-count-i.md), same letters —
but now count **rectangle** subgrids, not just squares. For each of the
`k` letters, report how many axis-aligned rectangular subgrids consist
entirely of that letter.

**Input.** First line: `n` and `k`. Then `n` lines of `n` letters.

**Output.** `k` lines, one count per letter, `A` first.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 3000` |
| `k` | `1 ≤ k ≤ 26` |
| Rectangles in the grid | `(n(n+1)/2)² ≈ 2.0 · 10¹³` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 3
ABBBC
BBBBC
BCAAA
AAAAA
AAAAA

Output
64
24
4
```

Compare with problem 01, where the same grid gave `21 / 10 / 3`: every
square is a rectangle, so each count grows, and the `3 × 3` block of
`A`s alone now contributes `36` rectangles instead of `14`.

---

## 2. What is really being asked

**Keep the partition, lose the shortcut.** Problem 01 counted each
square once at its bottom-right cell, and the local count collapsed to
one number because squares at a corner form a chain: side `s` contains
side `s − 1`. Rectangles at a corner do **not** — a `1 × 5` and a
`5 × 1` are incomparable — so the local count is a genuine sum.

**The local sum is a histogram sum.** Fix the bottom row `i` and let
`h(j)` be how far the same letter continues straight up from `(i, j)`.
A rectangle with bottom-right `(i, j)` and left edge at column `a` may
have any height from `1` up to the shortest bar in `h(a … j)`. So:

```
F(j) = Σ over a ≤ j of  min( h(a), h(a+1), …, h(j) )
```

**Read it as:** for each choice of left edge, the number of legal
heights is the minimum bar between that edge and column `j`; add those
up over all left edges.

- `h(j)` — length of the vertical run of one letter ending at `(i, j)`
- `F(j)` — rectangles whose bottom-right cell is exactly `(i, j)`

**The letter is a fence, not a filter.** The bottom row is part of the
rectangle, so the left edge can never cross a point where row `i`
changes letter. Split row `i` into maximal equal-letter segments and
solve each as an independent histogram; inside one, `h` decides
everything.

**So this is "sum of subarray minimums" on a histogram** — the classic
monotonic-stack identity, run once per row.

---

## 3. Brute force

**The honest first idea.** Enumerate all four boundaries and test the
rectangle. With `k` prefix-sum tables the test is `O(1)` — "does this
rectangle hold `(p−i+1)(q−j+1)` copies of `c`?" — so the enumeration
itself is the cost.

**Cost.** Time `O(n⁴)`, space `O(k n²)`.

```
rectangles = (n(n+1)/2)² = (3000·3001/2)² ≈ 2.0 · 10¹³
Java does ~10⁸ simple ops/s  ⇒  ≈ 2·10⁵ s  ⇒  TLE (limit 1.00 s)
prefix tables = 26 · 9·10⁶ · 4 B ≈ 936 MB  ⇒  MLE (limit 512 MB)
```

Fixing only the row pair `(i, p)` and sweeping columns is `O(n³) =
2.7 · 10¹⁰` — still three orders of magnitude too slow. The row pair
has to go.

**Target.** `O(n²)`: one pass per row, `O(1)` amortized per cell.

---

## 4. Optimal approach

**Reduce the row to a histogram.** After reading row `i`, update

```
h(j) = h(j) + 1   if g(i,j) = g(i-1,j)
h(j) = 1          otherwise
```

so `h` is the skyline of same-letter columns standing on row `i`.

**The stack identity.** Let `p` be the nearest column to the left of `j`
(inside the segment) with `h(p) < h(j)`, and let `p = l − 1` when no
such column exists, where `l` is the segment start. Then

```
F(j) = F(p) + h(j) · (j − p)
```

**Read it as:** left edges in `(p, j]` are limited by `h(j)` itself, and
there are `j − p` of them; left edges at or before `p` see a minimum no
larger than `h(p)`, which is exactly the answer already stored at `p`.

- `p` — previous strictly smaller bar, found with a monotonic stack
- `F(l−1) = 0` — the sentinel that starts each segment fresh

*Why the second half is exact.* For `a ≤ p`, `min h(a…j)` splits as
`min( min h(a…p), h(j) )`, and `min h(a…p) ≤ h(p) < h(j)`, so the
right half never binds and `min h(a…j) = min h(a…p)`. Summing over
those `a` is the definition of `F(p)`.

**Worked by hand** on the last row of the sample, `AAAAA`. Reading
upward, the vertical runs are

```
col      1  2  3  4  5
h        2  2  3  3  3     one segment, letter A, l = 1

 j=1  p=0   F = 0 + 2·1 = 2
 j=2  p=0   F = 0 + 2·2 = 4      (bar 1 popped: h=2 ≥ 2)
 j=3  p=2   F = 4 + 3·1 = 7
 j=4  p=2   F = 4 + 3·2 = 10     (bar 3 popped: h=3 ≥ 3)
 j=5  p=2   F = 4 + 3·3 = 13
                       row total = 36
```

Check `j = 5` by hand: the five minima are `2, 2, 3, 3, 3`, summing to
`13`. The stack reproduced it in `O(1)`.

```
   height
     3      ┌───┬───┬───┐      bars 3,4,5 all reach 3
     2  ┌───┤   │   │   │      bars 1,2 stop at 2
     1  │   │   │   │   │
        └───┴───┴───┴───┘
   col   1,2  3   4   5
```

**Steps.** Read row `i` and refresh `h(j)`; split the row into maximal
equal-letter segments; inside a segment run the increasing-bar stack
and accumulate `F(j)` into that letter's total; print the `k` totals.

**Invariant.** The stack holds a strictly increasing run of bar heights
from the segment sentinel up to column `j`, so `st[top-1]` is always
the previous strictly smaller bar.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        byte[] prev = new byte[n], cur = new byte[n];
        int[] h = new int[n + 1];          // 1-indexed skyline
        long[] ff = new long[n + 1];       // F(j)
        int[] st = new int[n + 2];
        long[] cnt = new long[26];
        for (int i = 0; i < n; i++) {
            io.nextRow(cur, n);
            for (int j = 1; j <= n; j++) {
                boolean same = i > 0 && cur[j-1] == prev[j-1];
                h[j] = same ? h[j] + 1 : 1;
            }
            int j = 1;
            while (j <= n) {
                int l = j;
                byte c = cur[l - 1];
                while (j <= n && cur[j - 1] == c) j++;
                int r = j - 1;             // segment [l, r], letter c
                int top = 0;
                st[top++] = l - 1;         // sentinel, never popped
                ff[l - 1] = 0;
                long s = 0;
                for (int q = l; q <= r; q++) {
                    while (top > 1 && h[st[top - 1]] >= h[q]) top--;
                    int p = st[top - 1];
                    ff[q] = ff[p] + (long) h[q] * (q - p);
                    st[top++] = q;
                    s += ff[q];
                }
                cnt[c - 'A'] += s;
            }
            byte[] tb = prev; prev = cur; cur = tb;
        }
        for (int c = 0; c < k; c++) io.println(cnt[c]);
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void nextRow(byte[] dst, int n) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int i = 0; i < n; i++) {
                dst[i] = (byte) c;
                c = read();
            }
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

| Approach | Time | Space | Verdict at `n = 3000` |
|---|---|---|---|
| All four boundaries | `O(n⁴)` | `O(k n²)` | `2·10¹³` — TLE + MLE |
| Fix row pair, sweep | `O(n³)` | `O(n)` | `2.7·10¹⁰` — TLE |
| Row histogram + stack | `O(n²)` | `O(n)` | `9·10⁶` — 0.25 s measured |

---

## 7. Gotchas

- **`long` everywhere in the accumulation.** `h(j) · (j − p)` can reach
  `3000 · 3000 = 9 · 10⁶` per cell and the grand total reaches
  `2 · 10¹³`. Cast *before* multiplying: `(long) h[q] * (q - p)`, not
  `(long) (h[q] * (q - p))`.
- **Pop on `≥`, not `>`.** With equal bars, popping on `≥` keeps the
  stack strictly increasing and makes `p` the last *strictly* smaller
  bar. Popping on `>` leaves ties in the stack, `F(p)` then double
  counts the tied block, and the answer is too large.
- **Reset the stack at every segment boundary**, and reset the sentinel
  value `F(l−1) = 0`. Forgetting this lets a rectangle straddle a
  letter change — the most common wrong answer here.
- **Never pop the sentinel.** The guard is `top > 1`: `h[l-1]` is a
  leftover from the previous segment, not a real zero bar.
- **`h` is refreshed in place, not reallocated** — a fresh `int[n]` per
  row is 3000 allocations of 12 kB.

---

## 8. Interview angle

- **The probe is "why does the max trick stop working?"** Squares at a
  corner are totally ordered by side; rectangles are not. Name that and
  the interviewer knows you understand problem 01 rather than having
  memorised it.
- **The follow-up is the identity itself.** Expect "prove
  `F(j) = F(p) + h(j)(j − p)`". The two-line argument in section 4 —
  split at `p`, note the right half never binds — is the whole answer.
- **Transfers to** Sum of Subarray Minimums (LC 907) — the same
  identity on one array — plus LC 84, LC 85 and LC 1504.

---

*Verified: compiled with `javac --release 11`, reproduces the official
sample, and agrees with an `O(n⁶)` brute force on 200 random grids with
`n ≤ 6`, `k ≤ 3`. Timed at 0.25 s on a random two-letter
`3000 × 3000` grid.*
