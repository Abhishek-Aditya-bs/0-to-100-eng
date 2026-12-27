# 13. Minimal Grid Path

> **CSES 3359** · [Task page](https://cses.fi/problemset/task/3359)
> **Difficulty** ★★★★☆ · **Pattern** Frontier DP on anti-diagonals
> **LeetCode cousin** Minimum Path Sum — LC 64 (lexicographic twist)
> **Harness** FastIO required

## 1. The problem

An `n × n` grid holds uppercase letters. You walk from the upper-left
square to the lower-right square, moving only **right** or **down**,
collecting the letters you step on. Every such walk spells a string of
length `2n − 1`. Print the lexicographically smallest one.

**Input.** Line 1: `n`. Then `n` lines of `n` characters each, `A`–`Z`.

**Output.** One line: the lexicographically minimal string.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 3000` |
| Letters | `A`–`Z` |
| Answer length | exactly `2n − 1` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4
AACA
BABC
ABDA
AACA

Output:
AAABACA
```

The path is `(0,0) → (0,1) → (1,1) → (2,1) → (3,1) → (3,2) → (3,3)`:
letters `A A A B A C A`, seven characters for `n = 4`.

## 2. What is really being asked

**Every path has the same length,** `2n − 1`, so comparing two
candidates means comparing position 1, then position 2 on a tie, and
so on. There is no length trade-off to reason about.

**Position `k` is always anti-diagonal `k`.** A step right or down
raises `row + col` by exactly 1, so after `k` steps you stand on some
cell with `row + col = k` — string index and diagonal index coincide.

**So process diagonals in order** and keep the *set* of cells still on
a best-so-far path. The next character is the minimum letter that set
can reach; the survivors are the cells carrying it. It is a DP over
sets of cells — one bit per cell, and strings are never compared.

## 3. Brute force

**Idea 1 — enumerate paths.** There are `C(2n-2, n-1)` monotone paths.

```
n = 3000 ⇒ C(5998, 2999), a number with ~1800 digits
n = 20   ⇒ C(38,19) ≈ 1.7·10¹⁰ paths
Java does ~10⁸ simple ops/s  ⇒  minutes at n = 20  ⇒  TLE
```

**Idea 2 — per-cell string DP.** `best[r][c] = ` the smallest string
reaching `(r, c)`; take `min(best[r-1][c], best[r][c-1])` and append
`g[r][c]`. Correct, and it dies on cost:

```
cells        = n² = 9·10⁶
per cell     = compare + copy a string of length up to 2n = 6000
total work   ≈ 5·10¹⁰ char operations,  memory ≈ 54 GB
                                        ⇒  TLE and MLE
```

**Idea 3 — step-greedy.** "Move to the smaller of right and down."
**Wrong**, and the official sample proves it: after `AAAB` two cells
tie, `(1,2)` and `(2,1)`. Commit to `(1,2)` and the next diagonal
offers only `C` and `D` → `AAABC…`; keep both and `(2,1)` reaches the
`A` at `(3,1)` → `AAABA…`. Ties must be carried forward, all of them.

## 4. Optimal approach

**Diagonals are the layers.** Cell `(r, c)` sits on diagonal
`d = r + c`; its successors `(r, c+1)` and `(r+1, c)` both sit on
`d + 1`:

```
       c=0   c=1   c=2   c=3      letter (diagonal d)
     ┌─────┬─────┬─────┬─────┐
 r=0 │A (0)│A (1)│C (2)│A (3)│    every → or ↓ step
     ├─────┼─────┼─────┼─────┤    moves to diagonal
 r=1 │B (1)│A (2)│B (3)│C (4)│    d+1, so string index
     ├─────┼─────┼─────┼─────┤    == diagonal index
 r=2 │A (2)│B (3)│D (4)│A (5)│
     ├─────┼─────┼─────┼─────┤    d = 3 holds the tie
 r=3 │A (3)│A (4)│C (5)│A (6)│    B(1,2) vs B(2,1)
     └─────┴─────┴─────┴─────┘
```

### The DP, stated exactly

```
state      alive[d] = the set of cells on diagonal d that lie on
                      some path whose first d+1 letters equal the
                      answer's first d+1 letters

transition reach = { (r,c) : r+c = d, and (r,c-1) or (r-1,c)
                              is in alive[d-1] }
           best  = min letter over reach
           alive[d] = { (r,c) in reach : g[r][c] == best }
           answer[d] = best

base       alive[0] = { (0,0) },  answer[0] = g[0][0]

answer     the string answer[0..2n-2]; alive[2n-2] = {(n-1,n-1)}

order      d ascending, 0 → 2n-2  (each layer reads only d-1)
```

**Read it as:** grow the frontier one diagonal at a time, emit the
smallest letter it can see, and immediately discard every cell that
did not achieve that letter.

- `alive` is a set of rows: on diagonal `d`, row `r` determines the
  column `c = d − r`, so one boolean per row is enough
- `reach` is just "expand right and down"; the filter by `best` is the
  greedy step that keeps the set small and correct

**Why the filter is safe.** All live cells on diagonal `d` carry
*identical* prefixes, so only the suffix can distinguish them — and a
cell whose letter exceeds `best` loses at position `d`, which no
suffix repairs. Lexicographic order is decided left to right.

**Invariant.** After step `d`, `answer[0..d]` is exactly the prefix of
the optimal string, and `alive[d]` is exactly the set of cells from
which that prefix can still be continued.

### The frontier for the sample

```
 d │ cells reached (letter)        │ best │ alive after
 ──┼───────────────────────────────┼──────┼─────────────
 0 │ (0,0)A                        │  A   │ (0,0)
 1 │ (0,1)A  (1,0)B                │  A   │ (0,1)
 2 │ (0,2)C  (1,1)A                │  A   │ (1,1)
 3 │ (1,2)B  (2,1)B                │  B   │ (1,2) (2,1)
 4 │ (1,3)C  (2,2)D  (3,1)A        │  A   │ (3,1)
 5 │ (3,2)C                        │  C   │ (3,2)
 6 │ (3,3)A                        │  A   │ (3,3)
```

Reading the `best` column top to bottom gives `AAABACA` ✓. Note row
`d = 3`, where two cells tie — the exact case the step-greedy loses.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        byte[][] g = new byte[n][n];          // 9 MB at n = 3000
        for (int r = 0; r < n; r++) io.nextRow(g[r], n);

        // stamp[r] == d  ⇔  cell (r, d-r) is alive on diagonal d
        int[] stamp = new int[n];
        Arrays.fill(stamp, -1);
        stamp[0] = 0;
        boolean[] cand = new boolean[n];

        StringBuilder sb = new StringBuilder(2 * n - 1);
        sb.append((char) g[0][0]);
        for (int d = 1; d <= 2 * n - 2; d++) {
            int lo = Math.max(0, d - n + 1);
            int hi = Math.min(n - 1, d);
            int best = 'Z' + 1;
            for (int r = lo; r <= hi; r++) {      // expand
                int c = d - r;
                boolean ok = (c > 0 && stamp[r] == d - 1)
                          || (r > 0 && stamp[r - 1] == d - 1);
                cand[r] = ok;
                if (ok && g[r][c] < best) best = g[r][c];
            }
            for (int r = lo; r <= hi; r++) {      // filter
                if (cand[r] && g[r][d - r] == best) stamp[r] = d;
            }
            sb.append((char) best);
        }
        io.println(sb);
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void nextRow(byte[] dst, int cnt) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int i = 0; i < cnt; i++) {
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

`stamp` replaces a pair of boolean arrays: a cell is alive when its
stamp equals the current diagonal, so nothing needs clearing.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 3000 |
|---|---|---|---|
| Enumerate paths | `O(C(2n,n))` | `O(n)` | Dies past n ≈ 20 |
| String DP per cell | `O(n³)` | `O(n³)` | TLE **and** MLE |
| Diagonal frontier | `O(n²)` | `O(n²)` | Accepted, 9·10⁶ |

The `O(n²)` is the grid itself: each cell is a candidate at most once
and the frontier bookkeeping is `O(1)` per cell.

## 7. Gotchas

- **Never break a tie early.** Keeping one arbitrary cell out of a
  tied pair is the single most common wrong answer here, and the
  official sample already catches it.
- **`FastIO` is not optional.** Input reaches `9·10⁶` characters;
  `Scanner` never finishes and `readLine()` per row allocates 3000
  strings of 3000 chars. Read raw bytes into `byte[][]` — half the
  memory of `char[][]`, and identical comparisons for `A`–`Z`.
- **Guard the two expansion sources.** `(r, c-1)` only exists when
  `c > 0` and `(r-1, c)` only when `r > 0`; dropping either guard
  reads a stale stamp and resurrects a dead cell.
- **`n = 1` must print one character,** not an empty line. The loop
  runs from `d = 1` to `2n − 2 = 0`, so it never executes and the seed
  `g[0][0]` is the whole answer.

## 8. Interview angle

- **What is probed:** recognising that "lexicographically smallest"
  plus "all candidates have equal length" licenses a layer-by-layer
  greedy. That pairing is the reusable idea.
- **The follow-up:** "also print the path." Store one parent row per
  survivor per diagonal (`O(n²)` ints, 36 MB) and walk back from
  `(n-1, n-1)`.
- **The second follow-up:** "what if moves may also go up or left?"
  Then path length is unbounded, the layer argument collapses, and you
  need Dijkstra over `(cell, prefix)` — a genuinely harder problem.
- **Transfers to:** LC 64 (Minimum Path Sum), LC 1289 (Minimum Falling
  Path Sum II), and every "smallest string by construction" problem
  where you commit one character at a time and keep all ties alive.
