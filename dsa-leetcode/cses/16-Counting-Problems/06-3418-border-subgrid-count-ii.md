# 06. Border Subgrid Count II

> **CSES 3418** · [Task page](https://cses.fi/problemset/task/3418)
> **Difficulty** ★★★★☆ · **Pattern** Column pair + prefix-count on rows
> **LeetCode cousin** none — pure CP. Closest is Largest 1-Bordered
> Square (LC 1139), the square maximum version
> **Harness** FastIO required

---

## 1. The problem

Given an `n × n` grid over the first `k` uppercase letters, count for
each letter the **rectangle** subgrids whose border is entirely that
letter. Interiors are free. A `1 × m` strip is all border, and so is an
`m × 1` strip.

**Input.** First line: `n` and `k`. Then `n` lines of `n` letters.

**Output.** `k` lines, one count per letter.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `k` | `1 ≤ k ≤ 26` |
| Rectangles in the grid | `(n(n+1)/2)² ≈ 1.57 · 10¹⁰` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 3
ABBBC
ABABC
ABBBC
ABBBC
CCCCC

Output
11
38
29
```

Same grid as [05](05-3417-border-subgrid-count-i.md), where the square
answer was `5 / 14 / 9`. Rectangles add every monochrome strip: the `A`
column alone contributes `1+2+3+4` vertical strips, and `C`'s bottom
row contributes `15` horizontal ones.

---

## 2. What is really being asked

**Pin the two columns first.** A rectangle frame is a pair of columns
`(j, q)` and a pair of rows `(i, p)`. Once the columns are fixed, with
width `w = q − j + 1`, the four edge conditions collapse to something
almost embarrassingly simple:

```
top edge     row i spans the width :  right(i,j) ≥ w
bottom edge  row p spans the width :  right(p,j) ≥ w
left edge    column j reaches down :  down(i,j) ≥ p - i + 1
right edge   column q reaches down :  down(i,q) ≥ p - i + 1
```

**Read it as:** both the top and the bottom row must be a monochrome
run covering columns `j … q`, and both side columns must be monochrome
runs covering rows `i … p`.

- `right(i,j)` — how many identical letters start at `(i,j)` going right
- `down(i,j)` — the same going down

**The letters take care of themselves.** `down(i,j) ≥ p − i + 1` forces
column `j` from row `i` to row `p` to be one letter, so row `p` starts
with the same letter as row `i`; `right(i,j) ≥ w` forces cell `(i,q)`
to that letter too, which fixes the right column. Never compare letters
explicitly — the two runs already did it.

**So for a fixed column pair, call a row *good* if it spans the width.**
The count is: over good rows `i`, how many good rows `p` lie in
`[i, i + R − 1]`, where `R = min( down(i,j), down(i,q) )`. That is a
prefix-sum lookup — the addition principle over a sliding window of
rows, with no search at all.

---

## 3. Brute force

**The honest first idea.** Four nested boundary loops, then walk the
perimeter. `O(n⁵)`; keeping running masks trims it to `O(n⁴)`.

```
n⁴ = 500⁴ = 6.25 · 10¹⁰  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

Even after the `right`/`down` precomputation the naive version stays
`O(n⁴)`: `n²/2` column pairs times `n²/2` row pairs, each an `O(1)`
test. `1.6 · 10¹⁰` tests is still two orders of magnitude too slow.

**The fix is to stop enumerating row pairs.** For a fixed column pair,
the valid partners `p` of a top row `i` form a **contiguous window** of
rows — everything from `i` up to `i + R − 1` — intersected with the
good rows. A prefix sum over "is this row good?" answers that in `O(1)`
per top row, and the row pair loop becomes a row loop.

**Target.** `O(n³) = 6.25 · 10⁷` steps: `n²/2` column pairs, `O(n)` per
pair, twice over.

---

## 4. Optimal approach

```
   columns j .......... q          w = q - j + 1
          ┌─────────────┐
   row i  │█████████████│  good: right(i,j) ≥ w
          │█           █│  left column j and right column q must
          │█           █│  both survive down to row p:
          │█           █│      R = min(down(i,j), down(i,q))
   row p  │█████████████│  good: right(p,j) ≥ w, and p ≤ i+R-1
          └─────────────┘
```

**Steps.**

1. Precompute `right` and `down` for every cell in two `O(n²)` sweeps.
2. Transpose `right`, `down` and the grid so that "walk down a fixed
   column" is a sequential scan.
3. For each left column `j`, for each right column `q ≥ j`:
   - build `pre`, the prefix count of good rows, in one pass;
   - if no row is good, **break** — widening `q` only makes it worse;
   - for each good row `i`, add `pre[min(i+R, n)] − pre[i]` to the
     letter at `(i, j)`.

**Worked by hand** on the sample with `j = 1, q = 3`, so `w = 3`:

```
 row   right(i,1)   good?   down(i,1)  down(i,3)   R
  0        3          ✓         4          4        4
  1        1          ✗         .          .        .
  2        3          ✓         2          2        2
  3        3          ✓         1          1        1
  4        4          ✓         1          1        1

 pre (good rows below x) = [0, 1, 1, 2, 3, 4]

 i=0  window rows 0..3  pre[4]-pre[0] = 3   → B += 3
 i=2  window rows 2..3  pre[4]-pre[2] = 2   → B += 2
 i=3  window rows 3..3  pre[4]-pre[3] = 1   → B += 1
 i=4  window rows 4..4  pre[5]-pre[4] = 1   → C += 1
```

Row 1 is excluded because `ABABC` breaks at column 2, and the three
frames found from `i = 0` are the `1 × 3` strip `BBB`, the `3 × 3`
frame with the `A` centre, and the `4 × 3` frame down to row 3 — all
genuinely bordered by `B`.

**Invariant.** After the first inner pass, `pre[x]` counts the rows
`< x` whose monochrome run starting at column `j` covers all `w`
columns; the second pass never re-examines a row pair.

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
        byte[] g = new byte[n * n];
        for (int i = 0; i < n; i++) io.nextRow(g, i * n, n);
        short[] rt = new short[n * n], dn = new short[n * n];
        for (int i = 0; i < n; i++) {           // right
            int base = i * n;
            for (int j = n - 1; j >= 0; j--) {
                int p = base + j;
                boolean cut = j == n - 1 || g[p] != g[p + 1];
                rt[p] = cut ? 1 : (short) (rt[p + 1] + 1);
            }
        }
        for (int i = n - 1; i >= 0; i--) {      // down
            int base = i * n, low = base + n;
            for (int j = 0; j < n; j++) {
                boolean cut = i == n - 1 || g[base + j] != g[low + j];
                dn[base + j] = cut ? 1 : (short) (dn[low + j] + 1);
            }
        }
        byte[] gT = new byte[n * n];            // column-major copies
        short[] rtT = new short[n * n], dnT = new short[n * n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                gT[j * n + i] = g[i * n + j];
                rtT[j * n + i] = rt[i * n + j];
                dnT[j * n + i] = dn[i * n + j];
            }
        int[] pre = new int[n + 1];
        long[] cnt = new long[26];
        for (int j = 0; j < n; j++) {
            int cj = j * n;
            for (int q = j; q < n; q++) {
                int w = q - j + 1, cq = q * n, s = 0;
                for (int i = 0; i < n; i++) {
                    pre[i] = s;
                    if (rtT[cj + i] >= w) s++;
                }
                pre[n] = s;
                if (s == 0) break;              // wider is hopeless
                for (int i = 0; i < n; i++) {
                    if (rtT[cj + i] < w) continue;
                    int a = dnT[cj + i], b = dnT[cq + i];
                    int hi = i + (a < b ? a : b);
                    if (hi > n) hi = n;
                    cnt[gT[cj + i] - 'A'] += pre[hi] - pre[i];
                }
            }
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

        void nextRow(byte[] dst, int off, int n) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int i = 0; i < n; i++) {
                dst[off + i] = (byte) c;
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

| Approach | Time | Space | Verdict at `n = 500` |
|---|---|---|---|
| Boundaries + perimeter walk | `O(n⁵)` | `O(1)` | `3·10¹³` — hopeless |
| Column pair × row pair | `O(n⁴)` | `O(n²)` | `1.6·10¹⁰` — TLE |
| Column pair + prefix count | `O(n³)` | `O(n²)` | `6.3·10⁷` — 0.42 s |

Measured: `0.42 s` on the all-`A` `500 × 500` grid — the worst case,
because nothing is ever pruned — and `0.10 s` on a random 26-letter
grid, where the `s == 0` break fires almost immediately.

---

## 7. Gotchas

- **`long` counters.** The all-one-letter grid makes every rectangle a
  frame: `(500·501/2)² = 1.57 · 10¹⁰`, seven times past `int`.
- **Do not compare letters.** `right(i,j) ≥ w` together with
  `down(i,j) ≥ h` already pins all four edges to the same letter.
  Adding an explicit `g[p][j] == g[i][j]` test is harmless but shows
  you have not finished the proof.
- **`p = i` is a legal frame.** A height-one rectangle is its own
  border, so the window must start at `i`, not `i + 1`. Off-by-one here
  loses exactly the `n²(n+1)/2` horizontal strips.
- **Transpose before the triple loop.** `down(i,q)` walked over `i` with
  a row-major array strides by `n`; on `500 × 500` that is a cache miss
  every read and roughly triples the runtime.
- **The `s == 0` break is not an optimisation, it is the difference
  between 0.1 s and 0.4 s** on real tests. It is sound because
  `right(i,j) ≥ w` can only get harder as `q` grows.
- **`short` for `right` and `down`.** Values are at most `500`; three
  `int[250000]` copies would be 3 MB instead of 1.5 MB and stream
  slower through the inner loop.

---

## 8. Interview angle

- **The probe is "which pair do you fix first?"** Fixing columns turns
  four coupled constraints into two independent ones — a row predicate
  and a row-window bound. Say that before writing anything.
- **The follow-up is the window argument**: why are the valid bottom
  rows contiguous? Because both side columns are monochrome runs
  starting at row `i`, and a run has no holes. That single sentence is
  what makes the prefix sum legal.
- **The scaling follow-up** is "now `n = 3000`" — which is exactly
  [05 — Border Subgrid Count I](05-3417-border-subgrid-count-i.md),
  where squares tie the two dimensions together and an `O(n³)` column
  pair loop is no longer affordable.
- **Transfers to** Largest 1-Bordered Square (LC 1139), Maximal
  Rectangle (LC 85), and the general "fix two boundaries, reduce to
  1-D" pattern that shows up in every 2-D counting problem.

---

*Verified: compiled with `javac --release 11`, reproduces the official
sample (`11 / 38 / 29`), and agrees with an `O(n⁵)` brute force on 200
random grids with `n ≤ 6`, `k ≤ 3`. The all-`A` grid at `n = 500`
returns `15687562500 = (500·501/2)²` — every rectangle, as it must.*
