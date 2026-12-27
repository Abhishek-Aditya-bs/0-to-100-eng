# 01. Filled Subgrid Count I

> **CSES 3413** · [Task page](https://cses.fi/problemset/task/3413)
> **Difficulty** ★★★☆☆ · **Pattern** Maximal-square DP, count by corner
> **LeetCode cousin** Count Square Submatrices with All Ones (LC 1277),
> which is this problem with `k = 1`
> **Harness** FastIO required

---

## 1. The problem

You are given an `n × n` grid of uppercase letters drawn from the first
`k` letters of the alphabet. For **each** of those `k` letters, count
the square subgrids in which every cell holds that letter. A single
cell counts as a `1 × 1` square.

**Input.** First line: two integers `n` and `k`. Then `n` lines of `n`
letters each.

**Output.** `k` lines: for letter `A`, then `B`, and so on, the number
of monochrome square subgrids of that letter.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 3000` |
| `k` | `1 ≤ k ≤ 26` |
| Cells | up to `9 · 10⁶` |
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
21
10
3
```

The `A` block in the lower right is a `3 × 3` filled square: it alone
gives `9 + 4 + 1 = 14` squares, and the stray `A`s elsewhere plus the
two extra `A` cells on row 3 push the total to `21`.

---

## 2. What is really being asked

**This is a counting problem with an obvious partition.** The set you
must count — monochrome squares — has a natural key: every square has
exactly one bottom-right cell. So partition the whole family by that
cell and add up the block sizes. That is the plain **addition
principle**, and it turns one global count into `n²` local counts.

**The local count collapses to a single number.** Fix a cell `(i, j)`.
Look at the squares of side `1, 2, 3, …` that end there. A square of
side `s` at that corner *contains* the square of side `s − 1` at the
same corner. So once a side fails, every larger side fails too: the
valid sides form an unbroken run `1 … f(i, j)`.

```
valid sides at corner (i,j) = { 1, 2, …, f(i,j) }
answer = Σ over all cells (i,j) of f(i,j)
```

**Read it as:** the number of monochrome squares ending at a cell is
exactly the side of the *largest* monochrome square ending there.

- `f(i, j)` — side of the largest square of one letter whose
  bottom-right cell is `(i, j)`; it is at least `1`, never `0`

**So the counting problem becomes a maximum problem.** Compute one `f`
per cell and sum. And `f` is the classic largest-all-ones-square DP,
promoted from a 0/1 matrix to `k` letters — which costs nothing,
because a cell belongs to exactly one letter's 0/1 matrix.

---

## 3. Brute force

**The honest first idea.** Enumerate every top-left corner and every
side `s`, then scan the `s²` cells.

**Cost.** Time `O(n⁵)`:

```
Σ over s of (n−s+1)² · s²  ≈  n⁵ / 30
n = 3000  ⇒  ≈ 8 · 10¹⁶ operations
```

**Read it as:** there are about `n²` positions per side, `n` sides, and
each check costs `s²` cell reads.

Even the smart version dies. Build `k` two-dimensional prefix-sum
tables so that "is this square all letter `c`?" is one subtraction —
the enumeration is still `O(n³) = 2.7 · 10¹⁰`, and the tables need
`26 · 9 · 10⁶ · 4 bytes ≈ 936 MB`, past the 512 MB cap. One is a time
wall, the other a memory wall; say both out loud.

**Target.** `O(n²) = 9 · 10⁶` cell visits.

---

## 4. Optimal approach

**The recurrence.** A square of side `s` ending at `(i, j)` exists iff
three squares of side `s − 1` exist — ending at the cell above, the
cell left, and the cell up-left — and all four cells carry the same
letter. Picture the three overlapping squares that tile it:

```
        j-1  j
       ┌───┬───┐
  i-1  │ ↖ │ ↑ │     ↖ = square ending at (i-1,j-1)
       ├───┼───┤     ↑ = square ending at (i-1,j)
  i    │ ← │ ● │     ← = square ending at (i,j-1)
       └───┴───┘     ● = the new corner cell
```

Every cell of the big square lies in at least one of the three, so the
side is capped by the smallest of them, and that cap is achievable:

```
f(i,j) = 1 + min( f(i-1,j), f(i,j-1), f(i-1,j-1) )
         when g(i-1,j) = g(i,j-1) = g(i-1,j-1) = g(i,j)
f(i,j) = 1   otherwise
```

**Read it as:** grow the largest square ending one step up-left, but
only as far as the weakest of the three neighbours allows, and only
while the letter stays the same.

- `g(i, j)` — the letter stored at cell `(i, j)`
- the letter test replaces the "cell is a 1" test of the binary version

**Worked by hand** on the `3 × 3` all-`A` block from the sample:

```
grid          f
A A A       1 1 1
A A A   →   1 2 2
A A A       1 2 3
```

Sum of `f` is `14`, and by direct count the block holds `9` squares of
side 1, `4` of side 2, `1` of side 3 — also `14`. The partition works.

**Steps.** Read one row at a time, keeping only the previous row; per
cell compute `f` by the rule above; add `f` to the running total of
that cell's letter; print the `k` totals in alphabetical order.

**Invariant.** After column `j` of row `i`, `cf[j]` is the largest
monochrome square side ending at `(i, j)`, and `cnt[c]` counts every
monochrome `c`-square whose bottom-right cell is already visited.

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
        int[] pf = new int[n], cf = new int[n];
        long[] cnt = new long[26];       // up to ~9e9: must be long
        for (int i = 0; i < n; i++) {
            io.nextRow(cur, n);
            for (int j = 0; j < n; j++) {
                int f = 1;
                if (i > 0 && j > 0 && cur[j] == cur[j - 1]
                        && cur[j] == prev[j]
                        && cur[j] == prev[j - 1]) {
                    int m = pf[j];
                    if (cf[j - 1] < m) m = cf[j - 1];
                    if (pf[j - 1] < m) m = pf[j - 1];
                    f = m + 1;
                }
                cf[j] = f;
                cnt[cur[j] - 'A'] += f;
            }
            byte[] tb = prev; prev = cur; cur = tb;   // roll rows
            int[] ti = pf; pf = cf; cf = ti;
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        // reads exactly n letter bytes, no String allocated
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
| Enumerate and rescan | `O(n⁵)` | `O(n²)` | `8·10¹⁶` — hopeless |
| `k` prefix sums | `O(n³)` | `O(k n²)` | 936 MB — MLE + TLE |
| Corner DP (this) | `O(n²)` | `O(n)` | `9·10⁶` — 0.17 s measured |

---

## 7. Gotchas

- **`long` counters, always.** The all-one-letter grid has
  `n(n+1)(2n+1)/6 ≈ 9.0 · 10⁹` squares. An `int` wraps roughly four
  times over. This is trap 3 in `00-Java-Toolkit.md`.
- **Compare letters, not `f` values.** Writing `if (f[i-1][j] > 0 …)`
  is the binary-matrix habit and is always true here, because every
  cell is some letter. The guard must be the three explicit letter
  equalities against `g(i, j)`.
- **Do not build `String` rows.** `io.next()` would allocate 3000
  strings of 3000 chars — 18 MB of `char[]` churn. Read raw bytes into
  a reused `byte[]`.
- **Print all `k` lines.** A letter that never appears still needs its
  `0`. Iterate `c = 0 … k-1`, never over the letters you saw.

---

## 8. Interview angle

- **The probe is the partition, not the DP.** The senior answer is
  "each square is counted once at its bottom-right cell, and the count
  there is the max side because the sides nest" — say that lemma first.
- **The follow-up is rectangles**:
  [02 — Filled Subgrid Count II](02-3414-filled-subgrid-count-ii.md).
  The corner trick survives, the "max equals count" lemma does not, and
  a monotonic stack takes over.
- **The second follow-up is memory.** "Why not 26 prefix-sum tables?"
  Answer with the 936 MB arithmetic — reject an approach with a number.
- **Transfers to** Maximal Square (LC 221), LC 1277, and Maximal
  Rectangle (LC 85) — the "DP on the bottom-right corner" family.

---

*Verified: compiled with `javac --release 11`, reproduces the official
sample, and agrees with an `O(n⁵)` brute force on 300 random grids with
`n ≤ 7`, `k ≤ 3`.*
