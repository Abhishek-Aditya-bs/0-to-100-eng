# 21. Forest Queries II

> **CSES 1739** · [Task page](https://cses.fi/problemset/task/1739)
> **Difficulty** ★★★☆☆ · **Pattern** 2D Fenwick, point update
> **LeetCode cousin** Range Sum Query 2D — Mutable (LC 308) — the
> same problem with smaller bounds and an OOP wrapper
> **Harness** FastIO required

---

## 1. The problem

You are given an `n × n` grid whose squares are either empty (`.`) or
hold a tree (`*`). Process `q` queries of two kinds: toggle one square
between empty and tree, or report how many trees lie inside an
axis-aligned rectangle.

**Input.** First line: `n` and `q`. Next `n` lines: the grid, one row
of `n` characters each. Then `q` lines, each either `1 y x` (toggle
the square at row `y`, column `x`) or `2 y1 x1 y2 x2` (count trees in
rows `y1…y2`, columns `x1…x2`).

**Output.** For each type-2 query, one line with the tree count.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| `q` | `1 ≤ q ≤ 2·10⁵` |
| Coordinates | `1 ≤ y1 ≤ y2 ≤ n`, `1 ≤ x1 ≤ x2 ≤ n` |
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
2 2 2 3 4
1 3 3
2 2 2 3 4

Output
3
4
```

Rows 2–3, columns 2–4 hold `.**` and `*..` → `3` trees. The toggle
plants a tree at `(3,3)`, so the same rectangle now holds `4`.

---

## 2. What is really being asked

**Strip the forest away and this is a mutable 2D prefix sum.** The
rectangle count is inclusion–exclusion over four corner prefixes; the
toggle is a `±1` point update. The entire problem is "which structure
supports both a point update and a prefix sum in sub-linear time in
two dimensions".

**The two naive structures fail on opposite sides.** A static 2D
prefix table answers a query in `O(1)`, but one toggle invalidates
every prefix cell to its lower-right — `10⁶` writes. A plain 2D array
updates in `O(1)`, but a full-grid query costs `10⁶` reads. Cheap
here, fatal there: the classic tell that you want a tree.

**The structure that balances them is a Fenwick tree (BIT), squared.**
A 1D Fenwick gives point-update + prefix-sum in `O(log n)`. A 2D
Fenwick is literally a Fenwick of Fenwicks: `O(log² n)` for both. A
segment tree would also work, but a BIT is four lines of code, uses a
flat `int[][]`, and has a far smaller constant — which matters when
`q · log² n` is already `2·10⁷`.

---

## 3. Brute force

**The honest first idea.** Keep the grid as a `boolean[][]`. Toggle
flips one cell in `O(1)`. A count query walks the rectangle and adds
up. Simple, obviously correct, and the thing you say first.

**Cost.** Time `O(q · n²)` worst case, space `O(n²)`.

```
q · n² = 2·10⁵ × 1000 × 1000 = 2 × 10¹¹ reads
Java ≈ 10⁸ simple ops/s  ⇒  ~2000 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one full-grid query costs `10⁶` reads, so about a
hundred of them already burn the whole limit — and you get `2·10⁵`.

- `n²` — every cell of a worst-case rectangle `(1,1)…(n,n)`
- the mirrored variant (static 2D prefix table) pays the same
  `2·10¹¹` on updates instead of on queries

---

## 4. Optimal approach

**Step 1 — the Fenwick index structure, in one dimension.** Node `i`
of a BIT stores the sum of the `i & -i` cells ending at `i`:

```
 a index   1    2    3    4    5    6    7    8
 i & -i    1    2    1    4    1    2    1    8

 bit[1]  [==]
 bit[2]  [=======]
 bit[3]            [==]
 bit[4]  [=================]
 bit[5]                      [==]
 bit[6]                      [=======]
 bit[7]                                [==]
 bit[8]  [===================================]
```

**Read it as:** `bit[i]` covers the half-open block of length `i & -i`
that ends at `i`, so every prefix `1…k` is an exact disjoint union of
at most `log₂ n` of these blocks.

- `i & -i` — the lowest set bit of `i` (two's complement trick)
- prefix walk: `i -= i & -i` until `0`, e.g. `7 → 6 → 4 → 0`, summing
  `bit[7] + bit[6] + bit[4]` = `a₇ + (a₅+a₆) + (a₁…a₄)` ✓
- update walk: `i += i & -i` until `> n`, e.g. `3 → 4 → 8` — exactly
  the nodes whose block contains index `3`

**Step 2 — square it.** In two dimensions `bit[y][x]` stores the sum
of a rectangle: rows `y-(y&-y)+1 … y` crossed with columns
`x-(x&-x)+1 … x`. Both walks nest:

```
add(y, x, v):
    for i = y; i <= n; i += i & -i
        for j = x; j <= n; j += j & -j
            bit[i][j] += v

pre(y, x)  =  sum of rectangle (1,1) … (y,x):
    for i = y; i > 0; i -= i & -i
        for j = x; j > 0; j -= j & -j
            s += bit[i][j]
```

**Step 3 — inclusion–exclusion for a general rectangle.**

```
        x1-1      x2
         │        │
  ───────┼────────┼────▶  x
 y1-1 ───┤   B    │  A = pre(y2, x2)
         │   ┌────┤  B = pre(y1-1, x2)
         │ C │ ▓▓ │  C = pre(y2, x1-1)
  y2 ────┴───┴────┘  D = pre(y1-1, x1-1)
         ▼
         y        answer = A - B - C + D
```

**Read it as:** subtract the strip above and the strip to the left,
then add back the corner you removed twice.

**Step 4 — build in `O(n²)`, not `O(n² log² n)`.** Calling `add` for
every tree costs `10⁶ × 100 = 10⁸` operations, which alone is near the
limit. Instead write the raw values into `bit`, then push each node
into its parent once per axis:

```
bit[y][x] = raw value
for each row y:  j = x + (x&-x); if j<=n: bit[y][j] += bit[y][x]
for each col x:  i = y + (y&-y); if i<=n: bit[i][x] += bit[y][x]
```

**Read it as:** the 1D linear build applied along rows turns each row
into a row-BIT; applying it again down the columns turns the whole
table into a 2D BIT. Total `2n² = 2·10⁶` additions.

**Invariant.** After every operation, `bit[y][x]` equals the true
number of trees in its own covered rectangle — so `pre` is always an
exact disjoint decomposition of the query prefix.

---

## 5. Java solution

Indexing note: **the Fenwick tree is strictly 1-indexed.** Index `0`
has `0 & -0 == 0`, so an update walk from `0` loops forever and a
prefix walk from `0` correctly returns `0` — which is why `pre(y1-1,
·)` is safe with `y1 = 1`. The input grid is read into 1-indexed
arrays too, so no `±1` juggling appears anywhere else.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n;
    static int[][] bit;              // 1-indexed Fenwick, [y][x]

    static void add(int y, int x, int v) {
        for (int i = y; i <= n; i += i & -i)
            for (int j = x; j <= n; j += j & -j)
                bit[i][j] += v;
    }

    // trees in the rectangle (1,1) .. (y,x); 0 if y or x is 0
    static int pre(int y, int x) {
        int s = 0;
        for (int i = y; i > 0; i -= i & -i)
            for (int j = x; j > 0; j -= j & -j)
                s += bit[i][j];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();
        bit = new int[n + 2][n + 2];
        boolean[][] has = new boolean[n + 2][n + 2];

        for (int y = 1; y <= n; y++) {
            char[] row = io.next().toCharArray();
            for (int x = 1; x <= n; x++)
                if (row[x - 1] == '*') {
                    has[y][x] = true;
                    bit[y][x] = 1;       // raw value, not add()
                }
        }
        // O(n^2) linear build: push along x, then along y
        for (int y = 1; y <= n; y++)
            for (int x = 1; x <= n; x++) {
                int j = x + (x & -x);
                if (j <= n) bit[y][j] += bit[y][x];
            }
        for (int x = 1; x <= n; x++)
            for (int y = 1; y <= n; y++) {
                int i = y + (y & -y);
                if (i <= n) bit[i][x] += bit[y][x];
            }

        for (int t = 0; t < q; t++) {
            int type = io.nextInt();
            if (type == 1) {
                int y = io.nextInt(), x = io.nextInt();
                add(y, x, has[y][x] ? -1 : 1);
                has[y][x] = !has[y][x];
            } else {
                int y1 = io.nextInt(), x1 = io.nextInt();
                int y2 = io.nextInt(), x2 = io.nextInt();
                io.println(pre(y2, x2) - pre(y1 - 1, x2)
                         - pre(y2, x1 - 1) + pre(y1 - 1, x1 - 1));
            }
        }
        io.flush();
    }

    // ---------- reusable harness ----------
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

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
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

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Scan rectangle | `O(q·n²)` | `O(n²)` | ~2000 s → TLE |
| Static 2D prefix | `O(q·n²)` | `O(n²)` | ~2000 s → TLE |
| 2D Fenwick | `O(n² + q log²n)` | `O(n²)` | ~0.3 s → AC |

`q log² n = 2·10⁵ × 10 × 10 = 2·10⁷` inner steps, each a plain `int[]`
read — about a fifth of the Java budget. Memory is `10⁶` ints ≈ 4 MB.

---

## 7. Gotchas

- **1-indexed or the update loop hangs.** `i += i & -i` with `i = 0`
  never advances. If you read the grid 0-indexed, every `add` on
  column `0` is an infinite loop, not a wrong answer.
- **Do not build with `n²` calls to `add`.** `10⁶ × log²n = 10⁸`
  extra operations is most of the limit, spent before a single query
  runs. The two linear propagation passes cost `2·10⁶`.
- **`y` is the row, `x` is the column.** CSES prints `y` first in
  both query forms; transposing them is the most common wrong answer
  here, and the given sample grid is asymmetric enough to catch it.
- **The toggle needs the current cell state.** A BIT stores sums, not
  cells, so you cannot read "is there a tree at `(y,x)`" back out in
  `O(1)`. Keep a parallel `boolean[][]` — 1 MB well spent.
- **`int` is enough here.** At most `10⁶` trees, far under `2·10⁹` —
  one of the few problems in this section where toolkit trap 3 does
  *not* bite. Say so instead of reflexively reaching for `long`.
- **Read the grid with `next()`, not `nextInt()`.** The rows are
  character strings; the byte-level integer parser silently eats them
  as garbage rather than erroring.

---

## 8. Interview angle

- **What is probed:** do you know a structure that is sub-linear in
  *both* operations, and can you say why each `O(1)`-on-one-side
  structure fails? Naming that trade-off out loud is the question.
- **The follow-up:** "make it a range update." The answer is the 2D
  difference-array BIT — four Fenwick trees holding the coefficients
  of `y·x`, `y`, `x`, `1`. Name it even if you cannot derive it live.
- **Second follow-up:** "what if the grid were `10⁶ × 10⁶` and
  sparse?" `O(n²)` memory is now impossible; go offline with a sweep
  line plus one 1D BIT, or use a merge-sort tree.
- **Transfers to:** LC 308 (Range Sum Query 2D — Mutable) and LC 315
  (Count of Smaller Numbers After Self) — inversion counting is
  Fenwick with a different value in the node.
