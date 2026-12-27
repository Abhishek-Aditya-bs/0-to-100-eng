# 07. Forest Queries

> **CSES 1652** · [Task page](https://cses.fi/problemset/task/1652)
> **Difficulty** ★★☆☆☆ · **Pattern** 2D prefix sums, inclusion–exclusion
> **LeetCode cousin** Range Sum Query 2D – Immutable (LC 304) — the
> same table, the same four-corner formula
> **Harness** FastIO required

---

## 1. The problem

An `n × n` grid of forest. Each square is empty `.` or holds a tree
`*`. Answer `q` questions, each naming a rectangle by its top-left and
bottom-right corners, asking how many trees it contains. The grid
never changes.

**Input.** First line: `n` and `q`. Then `n` lines of `n` characters
describing the grid. Then `q` lines, each with four integers
`y₁ x₁ y₂ x₂` — the top-left corner is row `y₁`, column `x₁`, and the
bottom-right corner is row `y₂`, column `x₂`.

**Output.** One line per query: the number of trees in that rectangle.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| `q` | `1 ≤ q ≤ 2·10⁵` |
| corners | `1 ≤ y₁ ≤ y₂ ≤ n`, `1 ≤ x₁ ≤ x₂ ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4 3
.*..
*.**
**..
****
2 2 3 4
3 1 3 1
1 1 2 2

Output
3
1
2
```

The first query covers rows `2…3`, columns `2…4`: row 2 contributes
`.**` (two trees), row 3 contributes `*..` (one), so `3`. Note the
coordinates arrive as **row first, then column** — the opposite of the
`(x, y)` order most people assume.

---

## 2. What is really being asked

**This is problem 01 in two dimensions, and nothing else.** The grid
is static, the aggregate is a sum (a tree counts as `1`), and sums are
invertible — so prefix sums apply, exactly as they did on a line.

**The only new idea is that "subtract the prefix" becomes four terms
instead of two.** In 1D you removed one unwanted piece. In 2D the
rectangle has an unwanted strip above it and an unwanted strip to its
left, and those two strips *overlap* in the top-left corner block. Take
both away and you have removed the corner twice, so you add it back
once. That is inclusion–exclusion.

**Check the budget before choosing anything fancier.** The table is
`n² = 10⁶` cells to build and `q = 2·10⁵` queries at `O(1)` each. Total
work is about `1.2·10⁶` operations — well inside 1.00 s. A 2D Fenwick
tree would also work and would cost `O(log² n)` per query for updates
this problem never asks for.

**The real difficulty is bookkeeping, not algorithms.** Row-major
versus column-major, `y` before `x`, and the zero-th row and column
sentinels are where every wrong answer on this problem comes from.

---

## 3. Brute force

**The honest first idea.** For each query, double-loop the rectangle
and count the `*` characters.

**Cost.** Time `O(q·n²)` worst case, space `O(n²)`.

```
cells per full-grid query = n²    = 10⁶
queries                   = q     = 2·10⁵
total cell reads          = 2·10¹¹
Java ≈ 10⁸ simple ops/s  ⇒  ~2000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `q` copies of the query `1 1 n n` each rescan the
whole grid, and `2·10¹¹` is three orders of magnitude past the budget
— even worse than the 1D versions because the scan is quadratic.

**The half-fix is instructive.** Build a 1D prefix sum per row, then
answer a query by looping `y₁ … y₂` and doing one subtraction per row.
That is `O(n)` per query, `2·10⁸` total — roughly 2 s, so it is still
TLE but only by a small factor. The fix is to apply the same prefix
idea down the columns as well, which is what the 2D table does.

---

## 4. Optimal approach

**Build `p[i][j]` = the number of trees in rows `1…i`, columns
`1…j`.** Every cell is computed from its three neighbours.

```
 p[i][j] = p[i-1][j] + p[i][j-1] - p[i-1][j-1] + cell(i,j)

           j-1      j
        ┌──────┬───────┐
  i-1   │      │  ↑    │   p[i-1][j]  : everything above
        ├──────┼───────┤
   i    │  ←   │  ●    │   p[i][j-1]  : everything to the left
        └──────┴───────┘   p[i-1][j-1]: counted by both, so
                           subtract it once
```

**Read it as:** the block above and the block to the left together
cover everything except the current cell, but they share the top-left
corner block, so that shared part is subtracted once to fix the
double count.

- `cell(i,j)` — `1` if the character is `*`, otherwise `0`
- `p[0][j] = p[i][0] = 0` — the sentinel row and column that make the
  formula valid at the edges with no special cases

**The table for the sample.**

```
 grid            cell values      p[i][j]  (1-indexed)
 . * . .         0 1 0 0          0 1 1  1
 * . * *         1 0 1 1          1 2 3  4
 * * . .         1 1 0 0          2 4 5  6
 * * * *         1 1 1 1          3 6 8 10
```

`p[4][4] = 10` is the total number of trees, which you can count by
hand from the grid as a sanity check.

**Answering a query — four corners.**

```
       cols 1 ....... x1-1 | x1 ...... x2
     ┌─────────────────────┬──────────────┐
  1  │                     │              │
  :  │          A          │      B       │
y1-1 ├─────────────────────┼──────────────┤
 y1  │                     │              │
  :  │          C          │      D       │
 y2  └─────────────────────┴──────────────┘

   A           = p[y1-1][x1-1]
   A + B       = p[y1-1][x2]
   A + C       = p[y2][x1-1]
   A + B + C + D = p[y2][x2]

   D = p[y2][x2] - p[y1-1][x2] - p[y2][x1-1] + p[y1-1][x1-1]
```

**Read it as:** `D` is the rectangle you want; strip the band above it
and the band to its left, notice that the top-left block `A` was
stripped twice, and add it back once.

- the signs are always `+ − − +`; memorise the shape, not the indices
- on the sample's first query `(2,2,3,4)`:
  `p[3][4] - p[1][4] - p[3][1] + p[1][1] = 6 - 1 - 2 + 0 = 3` ✓

**The steps.**

1. Allocate `int[n+1][n+1]`, leaving row `0` and column `0` as zeros.
2. Read the grid character by character, folding each cell straight
   into the recurrence — never store the grid separately.
3. Per query, read `y₁ x₁ y₂ x₂` in that order and apply the four-
   corner formula.
4. One `StringBuilder`, one flush.

**Invariant.** After row `i` is filled, `p[i'][j]` is the exact tree
count of the rectangle `(1,1)…(i',j)` for every `i' ≤ i` and every `j`.

**Indexing convention.** Input coordinates are **1-indexed** and
**row-major (`y` then `x`)**; the table is 1-indexed too, with index
`0` reserved for the sentinels. So `p[y][x]`, never `p[x][y]`, and the
only arithmetic on an input index is the `-1` in `y₁-1` and `x₁-1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();

        // p is (n+1) x (n+1), 1-indexed. Row 0 and column 0
        // stay zero, so the corner formula needs no guards.
        int[][] p = new int[n + 1][n + 1];
        for (int i = 1; i <= n; i++) {
            int[] cur = p[i], up = p[i - 1];
            for (int j = 1; j <= n; j++) {
                int t = io.nextChar() == '*' ? 1 : 0;
                cur[j] = cur[j - 1] + up[j] - up[j - 1] + t;
            }
        }

        while (q-- > 0) {
            int y1 = io.nextInt(), x1 = io.nextInt();
            int y2 = io.nextInt(), x2 = io.nextInt();
            io.println(p[y2][x2] - p[y1 - 1][x2]
                     - p[y2][x1 - 1] + p[y1 - 1][x1 - 1]);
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

        // first non-whitespace byte: skips \n and \r safely
        int nextChar() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            return c;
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

| Approach | Build | Query | Verdict at max n |
|---|---|---|---|
| Rescan rectangle | `O(1)` | `O(n²)` | **TLE**, ~2000 s |
| Per-row prefix | `O(n²)` | `O(n)` | **TLE**, ~2 s |
| 2D Fenwick tree | `O(n² log² n)` | `O(log² n)` | Passes, over-built |
| 2D prefix sums | `O(n²)` | `O(1)` | **Accepted** |

Memory: `int[1001][1001]` is about 4 MB, comfortably inside 512 MB.

---

## 7. Gotchas

- **The coordinates are `y x y x`, row before column.** The statement
  gives `y₁ x₁ y₂ x₂`. Read them in that order and index `p[y][x]`.
  Transposing them passes the square sample rectangle `1 1 2 2` and
  fails everything else — the nastiest kind of bug, because the
  sample partly hides it.
- **You need the zero row and column.** A query with `y₁ = 1` reads
  `p[0][x₂]`. Allocating `int[n][n]` and shifting by one to save 4 kB
  buys you an `ArrayIndexOutOfBounds` and a pile of edge cases.
- **Do not read the grid with `nextInt` or `readLine().split`.** The
  cells are characters with no separator. Read byte by byte and skip
  anything `≤ ' '`, which handles `\n`, `\r\n` and stray spaces.
- **`int` is sufficient.** The largest possible answer is
  `n² = 10⁶` trees, nowhere near `Integer.MAX_VALUE`. This is the one
  problem in this folder where reaching for `long` is pure waste —
  it would double the table to 8 MB.
- **Fold the grid into the table as you read it.** Keeping a separate
  `char[n][n]` is another 1 MB and an extra pass for no benefit; the
  recurrence only needs the current cell and the previous row.
- **Signs are `+ − − +`.** Getting one sign wrong usually still
  produces plausible small numbers. Test the single-cell query
  `3 1 3 1` from the sample — it should give exactly `1`.

---

## 8. Interview angle

- **What the interviewer probes.** Whether inclusion–exclusion is a
  reflex. "Two overlapping strips, subtract both, add the overlap
  back" generalises to `d` dimensions with `2ᵈ` terms, and saying
  that shows you understand the principle and not one memorised line.
- **The follow-up they ask next.** "Now trees can be planted and cut
  down." That is CSES 1739, *Forest Queries II*, and it needs a **2D
  Fenwick tree**: a BIT of BITs, `O(log² n)` for both update and
  query. The four-corner formula survives unchanged — only the way
  you read a prefix changes.
- **The sneaky follow-up.** "The grid is `10⁶ × 10⁶` but only `10⁵`
  cells hold trees." Now `O(n²)` memory is impossible. Coordinate-
  compress the occupied rows and columns, or sort the queries and
  sweep with a 1D Fenwick tree — an offline sweep line.
- **Where the pattern transfers.** LC 304 is this problem verbatim,
  LC 1314 (Matrix Block Sum) is it with a fixed-radius window, and
  LC 221 (Maximal Square) is the same grid-DP muscle. Any time a
  question says "rectangle" and "static", say "2D prefix sums" before
  you say anything else.
