# 27. Maximum Building I

> **CSES 1147** · [Task page](https://cses.fi/problemset/task/1147)
> **Difficulty** ★★★★☆ · **Pattern** Row histograms + monotonic stack
> **LeetCode cousin** Maximal Rectangle (85)
> **Harness** FastIO required

---

## 1. The problem

You are given an `n × m` map of a forest. A square is either empty
(`.`) or holds trees (`*`). Print the **largest area of an
axis-aligned rectangle** of squares that contains no tree.

**Input** — line 1: `n` and `m`. Then `n` lines of `m` characters each.

**Output** — one integer: the maximum area.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 1000` |
| Grid cells | up to `10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                Output
4 7                  12
...*.*.
.*.....
.......
......*
```

The winner is rows `3–4` × columns `1–6`: row 3 is fully empty and row
4 only has a tree in column 7, so that `2 × 6` block is clear.
`2 · 6 = 12`.

---

## 2. What is really being asked

**Classification first.** This is not a grid-search or a DP over
rectangles. It is **largest rectangle in a histogram, run once per
row** — the monotonic-stack technique from *Nearest Smaller Values* in
[02 — Sorting and Searching](../02-Sorting-and-Searching/), and the
exact 2D lift of
[11 — Advertisement](11-1142-advertisement.md), which is the 1D version
of this problem sitting three files up this same folder. If you can do
that one, you are two loops away from this one.

**The reduction that does all the work.** Fix the **bottom row** of the
rectangle. Once the bottom edge is nailed to row `i`, a rectangle
spanning columns `l … r` is legal exactly when every one of those
columns has enough clear squares stacked directly above row `i`. So
define

```
h[i][j] = number of consecutive empty squares ending at (i, j),
          counting upward
```

**Read it as:** `h[i][j]` is how tall a one-column building could be if
its base sat on square `(i, j)`.

- `h[i][j] = h[i−1][j] + 1` when `(i,j)` is empty
- `h[i][j] = 0` when `(i,j)` has a tree — the stack is cut

Then a rectangle with bottom edge on row `i` and columns `l … r` has
area `(r − l + 1) · min(h[i][l] … h[i][r])`. That is **exactly** the
histogram problem. Every rectangle in the grid has *some* bottom row,
so solving all `n` histograms covers every candidate.

---

## 3. Brute force

The honest first idea: enumerate the four edges. Pick a top row, a
bottom row, a left column and a right column, and test emptiness with a
2D prefix sum of tree counts in `O(1)`.

**Cost.** Time `O(n²m²)`, space `O(nm)`.

```
row pairs = 1000·1001/2 ≈ 5·10⁵
col pairs = 1000·1001/2 ≈ 5·10⁵
total     ≈ 2.5·10¹¹ rectangles
Java ~10⁸ simple ops/s  ⇒  ~2500 s  ⇒  TLE (limit 1.00 s)
```

**The tempting half-fix also dies.** Fix the top *and* bottom row, then
sweep columns once keeping a running "is this column clear over the
whole band" flag: `O(n²m)` = `10⁹` operations, roughly `10 s`. Still an
order of magnitude short. The lesson is that you must drop a whole
dimension, not shave a constant — and the histogram reduction is what
drops it, replacing the outer "top row" loop with an incremental
`h[j] += 1` update.

---

## 4. Optimal approach

### 4.1 The heights, row by row

Carry one array `h[0…m−1]` down the grid; it is the current row's
histogram. Here is the sample, with the map on the left and the live
heights on the right:

```
row 1  ...*.*.        1 1 1 0 1 0 1
row 2  .*.....        2 0 2 1 2 1 2
row 3  .......        3 1 3 2 3 2 3
row 4  ......*        4 2 4 3 4 3 0
                      ▲                    tree at (1,4) forced
                      └── column 1 never   h[4] back to 0 in row 1
                          meets a tree
```

Row 4's histogram is `4 2 4 3 4 3 0`. Its best rectangle is height `2`
across columns `1…6`: area `12`. That is the answer.

### 4.2 The histogram, with the stack

For one histogram: in the optimal rectangle, some bar inside the span
has height exactly equal to the rectangle's height — otherwise you
could raise the rectangle and it would still fit. So every candidate is
"pick a bar, keep its height, spread as wide as the neighbours allow".

Keep a stack of column indices whose heights are **strictly
increasing**. Walk `j` left to right:

```
while stack top has height ≥ h[j]:
      pop it -> that bar's rectangle is now closed on the right by j
      its left edge is (new stack top) + 1, or 0 if the stack is empty
      area = height · (j − left)
push j
```

**Read it as:** a bar stays on the stack while it is still extendable to
the right; the moment a shorter bar arrives, the bar's widest possible
rectangle is fully determined, so settle its area and discard it.

- `j − left` is the width, because everything strictly between `left`
  and `j` was popped earlier and was therefore at least this tall
- A sentinel `h[m] = 0` at the end drains the stack, so no bar is left
  unsettled

**Invariant.** The heights of the indices on the stack are strictly
increasing from bottom to top, and for the current `j`, every popped
bar has had its maximal rectangle measured exactly once.

Each column is pushed once and popped once per row, so one row costs
`O(m)` and the whole grid `O(nm)`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] h  = new int[m + 1];   // h[m] = 0 is the sentinel
        int[] st = new int[m + 2];   // stack of column indices
        byte[] row = new byte[m + 2];
        int best = 0;

        for (int i = 0; i < n; i++) {
            io.token(row, m);
            for (int j = 0; j < m; j++)
                h[j] = (row[j] == '.') ? h[j] + 1 : 0;

            int top = 0;
            for (int j = 0; j <= m; j++) {
                while (top > 0 && h[st[top - 1]] >= h[j]) {
                    int height = h[st[--top]];
                    int left = (top == 0) ? 0 : st[top - 1] + 1;
                    int area = height * (j - left);
                    if (area > best) best = area;
                }
                st[top++] = j;
            }
        }
        io.println(best);
        io.flush();
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

        // read one whitespace-delimited token of m bytes into out
        void token(byte[] out, int m) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int k = 0; k < m; k++) {
                out[k] = (byte) c; c = read();
            }
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n·m |
|---|---|---|---|
| All four edges + 2D prefix | `O(n²m²)` | `O(nm)` | ~2500 s — TLE |
| Fix both rows, sweep columns | `O(n²m)` | `O(m)` | ~10 s — TLE |
| Row histograms + stack | `O(nm)` | `O(m)` | ~3·10⁶ ops — instant |

Space is `O(m)`, not `O(nm)`: the height array is reused row by row, so
the grid never has to be stored at all.

---

## 7. Gotchas

- **Read the grid as bytes, not as `String`s.** `10⁶` characters through
  `Scanner` or `split("")` is the whole time limit. `BufferedReader.
  readLine()` per row is survivable, but the byte reader above is the
  habit worth keeping.
- **`h[m] = 0` must stay zero forever.** It is the sentinel that drains
  the stack at the end of every row. If you size `h` as `new int[m]`
  and special-case the final pop, you will get the loop bound wrong on
  the row where the tallest bar is the last column.
- **`>=` versus `>` in the pop test.** Both are correct here, but only
  because a group of equal-height bars is settled by its *leftmost*
  member, which is popped last with the correct left edge. Trace
  `h = [2, 2]` by hand once and you will never doubt it again.
- **`left = st[top−1] + 1`, not `st[top−1]`.** The remaining stack top
  is the first column strictly shorter than the popped bar, so it is
  *outside* the rectangle.
- **The area fits in an `int`** — `1000 · 1000 = 10⁶` — but that is
  luck, not a rule. If the bounds ever move, `height * (j - left)`
  needs a `long`, per trap 3 in
  [00 — Java Toolkit](../00-Java-Toolkit.md).
- **`1 × 1` answers.** A grid of a single empty square must print `1`,
  and a grid that is all trees must print `0`. The sentinel handles
  both without a special case.

---

## 8. Interview angle

- **What is probed:** whether you can spot the dimension-reduction. The
  interviewer wants "fix the bottom row, and the problem becomes a
  histogram" said out loud *before* any code. Everything after that is
  a standard monotonic stack.
- **The follow-up they ask next:** *"now find the largest square, not
  rectangle"* — that one is a clean `O(nm)` DP,
  `dp[i][j] = 1 + min(dp[i−1][j], dp[i][j−1], dp[i−1][j−1])`, and
  knowing both answers shows you are not pattern-matching.
- **Second follow-up:** *"largest rectangle containing at most `k`
  trees"* — the histogram trick breaks, and you fall back to
  two-pointer over row bands. Saying "that reduction dies here, and
  here is why" is worth more than forcing the stack.
- **Transfer:** Largest Rectangle in Histogram (84) → Maximal Rectangle
  (85) is the same ladder. The monotonic stack itself also powers Daily
  Temperatures (739) and Sum of Subarray Minimums (907).
