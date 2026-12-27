# 05. Border Subgrid Count I

> **CSES 3417** · [Task page](https://cses.fi/problemset/task/3417)
> **Difficulty** ★★★★★ · **Pattern** Diagonal pair counting, 2-D dominance
> **LeetCode cousin** none — pure CP. Largest 1-Bordered Square
> (LC 1139) is the *maximum* version of the same corner conditions
> **Harness** FastIO required

---

## 1. The problem

Given an `n × n` grid over the first `k` uppercase letters, count for
**each** letter the square subgrids whose **border** is entirely that
letter. The inside is unconstrained — only the frame matters. A `1 × 1`
square is a frame of one cell, and a `2 × 2` square is all border.

**Input.** First line: `n` and `k`. Then `n` lines of `n` letters.

**Output.** `k` lines, one count per letter.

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
ABABC
ABBBC
ABBBC
CCCCC

Output
5
14
9
```

The grid holds `5` `A`s, `11` `B`s and `9` `C`s, and every cell is a
`1 × 1` frame. So `A` and `C` contribute nothing above size one, while
`B` adds three more: two `2 × 2` blocks low in the `B` column block,
and the `3 × 3` frame on rows 0–2, columns 1–3 — whose centre is an
`A`, which a *border* problem is happy to ignore.

---

## 2. What is really being asked

**A frame is two corners, not four edges.** Precompute four run
lengths at every cell: `right`, `down`, `left`, `up`, each counting how
far the identical letter continues in that direction, the cell
included. Then define

```
α(i,j) = min( right(i,j), down(i,j) )     at the TOP-LEFT corner
β(p,q) = min( left(p,q),  up(p,q)  )      at the BOTTOM-RIGHT corner
```

**Read it as:** `α` is the longest frame side this cell can support as
a top-left corner (top edge plus left edge); `β` is the same for a
bottom-right corner (bottom edge plus right edge).

- `right(i,j) ≥ s` means the `s` cells `(i, j … j+s−1)` share a letter
- the four runs are four `O(n²)` sweeps, one per direction

**The frame of side `s` at `(i, j)` is valid iff `α(i,j) ≥ s` and
`β(i+s−1, j+s−1) ≥ s`.** And the letter is forced to match: the cell
`(i, j+s−1)` lies on the top edge (so it is the top-left letter) *and*
on the right edge (so it is the bottom-right letter). No extra check.

**Both corners live on one diagonal.** `(i, j)` and `(i+s−1, j+s−1)`
have the same value of `j − i`. Index the cells of a diagonal
`t = 0, 1, 2, …`; a frame is a **pair** `t1 ≤ t2` with `s = t2 − t1 + 1`:

```
α(t1) ≥ t2 - t1 + 1   ⇔   t1 + α(t1) - 1 ≥ t2      call it  Rα(t1)
β(t2) ≥ t2 - t1 + 1   ⇔   t2 - β(t2) + 1 ≤ t1      call it  lo(t2)
```

**Read it as:** `t1` can reach forward as far as `Rα(t1)`; `t2` can
reach backward only as far as `lo(t2)`; a frame exists when each
endpoint is inside the other's reach.

**So this is 2-D dominance counting on a line** — count pairs where one
coordinate is large enough and the other small enough. Every cell is
counted at its bottom-right corner, so the addition principle gives the
per-letter totals: charge each pair to the letter of `t2`.

---

## 3. Brute force

**The honest first idea.** For every top-left corner, try every side
`s ≤ α(i,j)` and check `β` at the far corner.

**Cost.** Time `O(n³)`, space `O(n²)`.

```
n³ = 3000³ = 2.7 · 10¹⁰  ⇒  ~270 s  ⇒  TLE (limit 1.00 s)
```

**And you cannot binary search `s`.** Validity is *not* monotone: the
side-4 frame at a corner can fail while the side-5 frame succeeds,
because the bottom-right corner moves to a completely different cell.
That kills the trick that saved problem 03, and it is the reason this
task has one of the lowest solve counts in the section.

**The interval-pair formulation unlocks it.** Once the problem reads
"count pairs `t1 ≤ t2` with `Rα(t1) ≥ t2` and `t1 ≥ lo(t2)`", the
standard toolbox applies: sweep `t2`, keep the still-reaching `t1`s in
an indexed structure, ask a range count. A Fenwick tree does it in
`O(n² log n) ≈ 1.1 · 10⁸` tree steps — in Java, a coin flip. The
version below removes the log.

**Target.** `O(n²)` cells, `O(1)` insert, and a prefix count touching
about a dozen machine words.

---

## 4. Optimal approach

**Complementary counting removes one dimension.** Sweeping `t2` left to
right, call `t1` *dead* when `Rα(t1) < t2` — it can no longer reach.
Every dead `t1` is strictly less than `t2`, so

```
answer(t2) = (t2 - lo + 1) - ( deadTotal - deadBefore(lo) )
```

**Read it as:** take every index in the window `[lo, t2]`, then subtract
the dead ones — and the dead ones inside the window are all the dead
ones minus those sitting left of `lo`.

- `deadTotal` — a plain counter, no structure needed
- `deadBefore(x)` — how many dead indices are `< x`

**So the only structure is "set a bit, count bits below `x`".** Keep a
bitset of dead indices plus one running popcount per 512-bit block.
Setting a bit is two operations. A prefix count adds at most `n/512 ≈ 6`
block totals, then at most 7 `Long.bitCount` calls, then one masked
word — about fifteen operations, no cache misses, no tree.

```
   bitset over diagonal indices, blocks of 8 words (512 bits)

   blk[0]   blk[1]   blk[2]        ← running popcounts
  ┌───────┬───────┬───────┬ ...
  │w0..w7 │w8..w15│w16..  │
  └───────┴───────┴───────┴ ...
              ▲ x
   deadBefore(x) = blk[0] + popcount(w8..w_{x/64-1})
                          + popcount(w_{x/64} & lowmask)
```

Deaths are scheduled with buckets: when `t1` is processed, push it onto
`head[Rα(t1)]`; at the start of step `t2`, drain `head[t2 − 1]`.

**Worked by hand** on the sample's diagonal `j − i = 1`, whose cells are
`(0,1) (1,2) (2,3) (3,4)` holding `B A B C`:

```
 t        0     1     2     3
 α        3     1     1     1     ⇒ Rα = t+α-1 = 2, 1, 2, 3
 β        1     1     3     1     ⇒ lo = t-β+1 = 0, 1, 0, 3

 t2=0  window [0,0]  dead {}        → 1   charged to B
 t2=1  window [1,1]  dead {}        → 1   charged to A
 t2=2  window [0,2]  dead {1}       → 2   charged to B
 t2=3  window [3,3]  dead {1}       → 1   charged to C
```

The pair `(t1, t2) = (0, 2)` is the `3 × 3` `B` frame: corners `(0,1)`
and `(2,3)`, side `3`, and indeed `α(0,1) = 3` and `β(2,3) = 3`. Index
`1` died at `t2 = 2` because `Rα(1) = 1`, which is exactly the cell
`(1,2) = A` being unable to anchor anything longer than itself.

**Steps.** Four directional sweeps build `α` and `β`; for each
diagonal clear the bitset, blocks and buckets, then walk it once —
drain expired indices, compute `lo`, take one prefix count, charge the
result to that cell's letter, and schedule the current index's death.

**Invariant.** At the start of step `t2` the bitset holds exactly the
indices `t1 < t2` with `Rα(t1) < t2`, so "alive in `[lo, t2]`" is the
window size minus the dead count inside it.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static long[] bits;
    static int[] blk;                  // popcount per 512-bit block

    // how many dead indices are strictly below x
    static int prefix(int x) {
        int w = x >>> 6, fb = w >>> 3, s = 0;
        for (int b = 0; b < fb; b++) s += blk[b];
        for (int i = fb << 3; i < w; i++) s += Long.bitCount(bits[i]);
        int rem = x & 63;
        if (rem != 0) s += Long.bitCount(bits[w] & ((1L << rem) - 1));
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        byte[] g = new byte[n * n];
        for (int i = 0; i < n; i++) io.nextRow(g, i * n, n);
        short[] al = new short[n * n];      // alpha at top-left
        short[] be = new short[n * n];      // beta  at bottom-right
        for (int i = n - 1; i >= 0; i--) {  // down
            int base = i * n, low = base + n;
            for (int j = 0; j < n; j++) {
                boolean cut = i == n - 1 || g[base + j] != g[low + j];
                al[base + j] = cut ? 1 : (short) (al[low + j] + 1);
            }
        }
        for (int i = 0; i < n; i++) {       // fold in right
            int base = i * n, run = 0;
            for (int j = n - 1; j >= 0; j--) {
                run = (j == n - 1 || g[base + j] != g[base + j + 1])
                        ? 1 : run + 1;
                if (run < al[base + j]) al[base + j] = (short) run;
            }
        }
        for (int i = 0; i < n; i++) {       // up
            int base = i * n, hi = base - n;
            for (int j = 0; j < n; j++) {
                boolean cut = i == 0 || g[base + j] != g[hi + j];
                be[base + j] = cut ? 1 : (short) (be[hi + j] + 1);
            }
        }
        for (int i = 0; i < n; i++) {       // fold in left
            int base = i * n, run = 0;
            for (int j = 0; j < n; j++) {
                run = (j == 0 || g[base + j] != g[base + j - 1])
                        ? 1 : run + 1;
                if (run < be[base + j]) be[base + j] = (short) run;
            }
        }
        long[] cnt = new long[26];
        bits = new long[(n >> 6) + 2];
        blk = new int[(n >> 9) + 2];
        int[] head = new int[n + 2], nxt = new int[n + 1];
        for (int d = -(n - 1); d <= n - 1; d++) {
            int i0, j0, len;
            if (d >= 0) { i0 = 0; j0 = d; len = n - d; }
            else { i0 = -d; j0 = 0; len = n + d; }
            Arrays.fill(bits, 0, (len >> 6) + 1, 0L);
            Arrays.fill(blk, 0, (len >> 9) + 1, 0);
            Arrays.fill(head, 0, len, -1);
            int dead = 0, idx = i0 * n + j0;
            for (int t = 0; t < len; t++, idx += n + 1) {
                int u = t > 0 ? head[t - 1] : -1;
                while (u != -1) {                 // expire reachers
                    bits[u >> 6] |= 1L << (u & 63);
                    blk[u >> 9]++;
                    dead++;
                    u = nxt[u];
                }
                int lo = t - be[idx] + 1;
                if (lo < 0) lo = 0;
                int live = (t - lo + 1) - (dead - prefix(lo));
                cnt[g[idx] - 'A'] += live;
                int r = t + al[idx] - 1;
                if (r > len - 1) r = len - 1;
                nxt[t] = head[r];
                head[r] = t;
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

| Approach | Time | Space | Verdict at `n = 3000` |
|---|---|---|---|
| Corner + every side | `O(n³)` | `O(n²)` | `2.7·10¹⁰` — TLE |
| Diagonal + Fenwick | `O(n² log n)` | `O(n²)` | `1.1·10⁸` walks — risky |
| Diagonal + blocked bitset | `O(n² · n/512)` | `O(n²)` | 0.5 s measured |

The middle column is honest rather than pretty: the bitset prefix is
`O(len/512 + 8)` words, so the true bound is `O(n³/512)` — but with
`n = 3000` that is a dozen word operations per cell, which beats a
12-level Fenwick walk in practice.

---

## 7. Gotchas

- **Validity is not monotone in `s`.** Any binary search, any
  "largest frame then count down" shortcut, is wrong. Build a test like
  `BBB / BAB / BBB` inside a larger `A` field and check that side `3`
  passes where side `2` fails.
- **Only two corners need checking.** Testing all four edges is
  redundant, and the redundant version tempts you into comparing
  letters that the shared corner cell already forces equal.
- **`long` counters.** An all-one-letter grid makes every square a
  frame: `9.0 · 10⁹` at `n = 3000`.
- **Clamp `Rα` to the diagonal end.** Without `r > len-1 → r = len-1`
  the bucket index runs off `head[]` and throws.
- **Clear only the prefix you used.** `Arrays.fill` over the whole
  `bits`, `blk` and `head` arrays on every one of the `2n − 1`
  diagonals costs `O(n²)` extra and is measurable; fill `0 … len`.
- **`short` for `α` and `β`.** Two `int[9·10⁶]` grids are 72 MB and
  survive, but 36 MB halves the streaming cost of the diagonal walk.

---

## 8. Interview angle

- **The probe is the reduction to pairs.** "A frame is a pair of cells
  on one diagonal, each inside the other's reach" is the sentence that
  turns an `O(n³)` geometry question into a 1-D counting question.
  Everything after it is standard.
- **The follow-up is the structure choice.** Fenwick, merge-sort
  counting, blocked bitset — say why you picked one (small constants,
  no cache misses, popcount is one instruction).
- **The trap they hope you fall into** is binary searching `s`. Have
  the counter-example ready.
- **Transfers to** Largest 1-Bordered Square (LC 1139) — the same `α`
  and `β`, taking a max instead of counting — and to "count pairs of
  overlapping intervals", which is the same dominance count.

---

*Verified: compiled with `javac --release 11`, reproduces the official
sample (`5 / 14 / 9`), and agrees with an `O(n⁴)` brute force on 250
random grids with `n ≤ 7`, `k ≤ 3`. The all-`A` grid at `n = 3000`
returns `9004500500 = n(n+1)(2n+1)/6`, every square, as it must.*
