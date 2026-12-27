# 03. All Letter Subgrid Count I

> **CSES 3415** · [Task page](https://cses.fi/problemset/task/3415)
> **Difficulty** ★★★★★ · **Pattern** Quadrant Chebyshev distance DP
> **LeetCode cousin** none — pure CP. The closest relative is
> Shortest Distance to a Character (LC 821), lifted to two dimensions
> **Harness** FastIO required

---

## 1. The problem

Given an `n × n` grid over the first `k` uppercase letters, count the
**square** subgrids that contain **every one** of the `k` letters at
least once. One number, not `k` numbers.

**Input.** First line: `n` and `k`. Then `n` lines of `n` letters.

**Output.** One integer: how many square subgrids hold all `k` letters.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 3000` |
| `k` | `1 ≤ k ≤ 26` |
| Squares in the grid | `n(n+1)(2n+1)/6 ≈ 9.0 · 10⁹` |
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
15
```

The `5 × 5` grid itself counts, as does every `4 × 4` square, and
enough `3 × 3` squares near the top to bring the total to `15`. The
bottom-right `3 × 3` block is all `A`, so it does not count.

---

## 2. What is really being asked

**Count by bottom-right corner, then by threshold.** Fix the corner
`(i, j)`. The square of side `s` there contains the one of side
`s − 1`, so "contains all letters" is **monotone in `s`**. The valid
sides are a tail `m(i,j) … min(i,j)+1`, and the addition principle
gives

```
answer = Σ over cells (i,j) of  max( 0, min(i,j) + 1 - m(i,j) + 1 )
```

- `m(i,j)` — the smallest side whose square at corner `(i, j)` holds
  every letter; `min(i,j)+1` is the largest side that fits in the grid

**So the counting is trivial once you know one number per cell.** The
whole problem is computing `m(i,j)` for `9 · 10⁶` cells.

**Split `m` across letters.** The square of side `t + 1` at corner
`(i, j)` covers rows `i−t … i` and columns `j−t … j`. It contains an
occurrence of letter `L` at `(r, c)` exactly when `r ≥ i−t` and
`c ≥ j−t`, that is when `max(i−r, j−c) ≤ t`. Define

```
d(L, i, j) = min over occurrences (r,c) of L with r ≤ i, c ≤ j
                 of  max(i - r, j - c)
```

**Read it as:** the Chebyshev (chessboard-king) distance from `(i, j)`
to the nearest `L`, searching only up and to the left.

- Chebyshev distance `max(|Δrow|, |Δcol|)` — the number of king moves
- restricting to `r ≤ i, c ≤ j` is what makes it a *quadrant* distance

Every letter must be inside, so

```
m(i,j) = 1 + max over letters L of d(L, i, j)
```

**That is the whole reduction.** A "distinct-letters" question has
become `k` independent nearest-neighbour questions, each with a
two-line DP.

---

## 3. Brute force

**The honest first idea.** Enumerate corner and side, scan the square,
collect a 26-bit mask. `O(n⁵)` — dead on arrival at `8 · 10¹⁶`.

**The first real attempt** is `k` two-dimensional prefix-sum tables plus
a binary search on `s` at each corner (legal, because the predicate is
monotone). Time `O(k n² log n)`:

```
26 · 9·10⁶ · 12 ≈ 2.8 · 10⁹ operations  ⇒  ~28 s  ⇒  TLE
26 · 9·10⁶ · 4 bytes ≈ 936 MB           ⇒  MLE (limit 512 MB)
```

**The second real attempt** is a two-pointer down each diagonal. It is
correct — `m(i,j) ≤ m(i-1,j-1) + 1`, so the top-left corner never moves
backwards — but growing the window one step adds an L-shape of `2s − 1`
cells. On a grid that is almost all `A` with 25 rare letters sprinkled
in, `s` stays near `n` and the work is `Θ(n³)`.

**Target.** `O(k n²) = 2.3 · 10⁸` updates and `O(n²)` memory.

---

## 4. Optimal approach

**The key recurrence.** Write `R(i,j)` for the distance left along row
`i` to the nearest `L`, and `C(i,j)` for the distance up along column
`j`. Then

```
d(i,j) = min( R(i,j), C(i,j), d(i-1,j-1) + 1 )
```

**Read it as:** the nearest `L` to the up-left is either in this row,
or in this column, or strictly inside — and "strictly inside" is the
same question asked one step up-left, one unit cheaper.

- `R(i,j) = 0` if the cell is `L`, else `R(i,j-1) + 1`
- `C(i,j) = 0` if the cell is `L`, else `C(i-1,j) + 1`

*Proof of `≥`.* Let `t = d(i,j)`, realised by an occurrence `(r, c)`
with `t = max(i−r, j−c)`. If `r = i` then `t = j − c ≥ R(i,j)`. If
`c = j` then `t = i − r ≥ C(i,j)`. Otherwise `r ≤ i−1` and `c ≤ j−1`,
and from `r ≥ i−t`, `c ≥ j−t` we get `r ≥ (i−1)−(t−1)` and
`c ≥ (j−1)−(t−1)`, so `(r, c)` sits in the square of side `t` at corner
`(i−1, j−1)` and `d(i-1,j-1) ≤ t − 1`. *`≤` is immediate*: each of the
three options exhibits a real occurrence within that distance.

```
        ┌──────────── j
        │   ← R(i,j) ──►●          ● = corner (i,j)
        │  ┌──────────┐ │
   d+1  │  │ d(i-1,   │ │ ↑ C(i,j)
        │  │   j-1)   │ │
        i  └──────────┘ ▼
     the three places the nearest L can hide
```

**Worked by hand** at the sample's corner `(4, 4)`, letters `A B C`:

```
nearest A : the cell itself                 d = 0
nearest B : (1,3) → max(3,1) = 3            d = 3
nearest C : (1,4) → max(3,0) = 3            d = 3
                       max over letters = 3 ⇒ m(4,4) = 4
sides that fit: 4 and 5  ⇒  2 squares end at (4,4)
```

Check the recurrence for `B`: row 4 and column 4 hold no `B`, so `R`
and `C` are both infinite, and `d(3,3) = 2` via `(1,3)`, giving
`2 + 1 = 3`. It agrees. And by eye: the `4 × 4` square on rows 1–4,
columns 1–4 reads `BBBC / CAAA / AAAA / AAAA` — all three letters. The
`3 × 3` at that corner is all `A`, so side 3 really does fail.

**Steps.** Read the grid into one flat `byte[]`; for each letter run
the `O(n²)` pass above with a rolling column array `C` and a rolling
array of the previous row's `d`; keep `best` as the running max over
letters; finally sum `min(i,j) + 1 − best` wherever it is positive.

**Invariant.** After letter `L`'s pass, `best[i][j]` is the max of
`d(·, i, j)` over the first `L+1` letters; after the last letter it is
exactly `m(i,j) − 1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        byte[] g = new byte[n * n];
        for (int i = 0; i < n; i++) io.nextRow(g, i * n, n);
        short[] best = new short[n * n];   // max over letters of d
        int[] cUp = new int[n];            // C, one per column
        short[] fD = new short[n];         // previous row's d values
        for (int L = 0; L < k; L++) {
            byte ch = (byte) ('A' + L);
            Arrays.fill(cUp, n);           // n acts as +infinity
            Arrays.fill(fD, (short) n);
            int base = 0;
            for (int i = 0; i < n; i++, base += n) {
                int r = n, diag = n;
                for (int j = 0; j < n; j++) {
                    int rv, cv;
                    if (g[base + j] == ch) { rv = 0; cv = 0; }
                    else { rv = r + 1; cv = cUp[j] + 1; }
                    r = rv;
                    cUp[j] = cv;
                    int f = rv < cv ? rv : cv;
                    int d = diag + 1;
                    if (d < f) f = d;
                    diag = fD[j];          // d(i-1, j) for the next j
                    fD[j] = (short) f;
                    int bi = base + j;
                    if (f > best[bi]) best[bi] = (short) f;
                }
            }
        }
        long ans = 0;
        int base = 0;
        for (int i = 0; i < n; i++, base += n) {
            for (int j = 0; j < n; j++) {
                int lim = (i < j ? i : j) + 1 - best[base + j];
                if (lim > 0) ans += lim;
            }
        }
        io.println(ans);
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

| Approach | Time | Space | Verdict at `n = 3000` |
|---|---|---|---|
| Scan every square | `O(n⁵)` | `O(n²)` | `8·10¹⁶` — hopeless |
| Prefix sums + binary search | `O(k n² log n)` | `O(k n²)` | 936 MB — MLE |
| Diagonal two-pointer | `O(n³)` worst | `O(n)` | `2.7·10¹⁰` — TLE |
| Quadrant distance DP | `O(k n²)` | `O(n²)` | `2.3·10⁸` — the bar |

This is the tightest file in the set for Java: `2.3 · 10⁸` inner
iterations against a 1.00 s limit, with no multiplier over C++. Keep
the inner loop to primitive `int`s and flat arrays — a boxed `Integer`
or a `byte[][]` of rows will cost the submission. If it still times
out, the only lever left is the constant: fold two letters into one
pass so the `best` array is touched 13 times instead of 26.

---

## 7. Gotchas

- **`n` is the infinity sentinel, and that is deliberate.** Any `d ≥ n`
  makes `min(i,j) + 1 − d ≤ 0`, so an unreachable letter contributes
  nothing without a special case. Values may drift to `2n`; `short`
  still holds them.
- **A letter that never appears makes the answer `0`.** The sentinel
  handles it, but `lim` must still be clamped at zero per cell.
- **`long` for the answer** — up to `9.0 · 10⁹` squares, four times
  past `int`.
- **`best` must be `short`, not `int`.** `int[9·10⁶]` is 36 MB and is
  streamed 26 times; `short` halves that traffic for free since
  `d ≤ 2n = 6000`.
- **Read `fD[j]` before writing it.** `diag` must carry `d(i−1, j)`
  into the next column. Swapping those two lines silently uses this
  row's value and inflates the answer.

---

## 8. Interview angle

- **The probe is the reduction, not the code.** "Contains all `k`
  letters" → "`max` over letters of a nearest-occurrence distance" is
  the entire idea; the DP after it is routine. Say the word *Chebyshev*
  and explain why the quadrant restriction appears.
- **Expect to be asked why the two-pointer fails.** The monotonicity is
  real and tempting; the cost of resizing a square window by one step
  is the reason it dies. That is a good "correct but too slow" story.
- **The follow-up is rectangles** —
  [04 — All Letter Subgrid Count II](04-3416-all-letter-subgrid-count-ii.md)
  — where the distance trick collapses: a rectangle has two independent
  dimensions and no single distance captures both.
- **Transfers to** LC 542 (01 Matrix), LC 1162 and LC 821 — the
  "nearest special cell in a restricted direction" family.

---

*Verified: compiled with `javac --release 11`, reproduces the official
sample (`15`), and agrees with an `O(n⁵)` brute-force enumeration on
250 random grids with `n ≤ 7`, `k ≤ 4`, including grids where some
letter is absent.*
