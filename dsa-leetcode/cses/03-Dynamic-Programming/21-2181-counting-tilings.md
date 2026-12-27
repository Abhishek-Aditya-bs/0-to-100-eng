# 21. Counting Tilings

> **CSES 2181** · [Task page](https://cses.fi/problemset/task/2181)
> **Difficulty** ★★★★★ · **Pattern** Broken-profile bitmask DP
> **LeetCode cousin** Domino and Tromino Tiling — LC 790
> **Harness** BufferedReader is fine (FastIO shown, per toolkit §3)

## 1. The problem

Count the ways to cover an `n × m` grid completely with `1×2` and
`2×1` tiles. Tiles may not overlap or hang off the board, every square
must be covered, and two tilings are different if any square is
covered by a differently-oriented or differently-placed tile. Report
the count modulo `10⁹ + 7`.

**Input.** One line: `n` and `m`.

**Output.** One integer — the tiling count mod `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `n` (rows) | `1 ≤ n ≤ 10` |
| `m` (columns) | `1 ≤ m ≤ 1000` |
| Modulus | `10⁹ + 7` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input:
4 7

Output:
781
```

A `4 × 7` board has 28 squares, so exactly 14 dominoes fit, and there
are 781 distinct ways to lay them.

## 2. What is really being asked

**Tilings are counted, not constructed.** There is no search here —
the answer for `10 × 1000` is astronomically large, which is why the
statement hands you a modulus. Anything that enumerates tilings one at
a time is wrong by construction.

**Sweep one column at a time and the past collapses.** Process columns
left to right. Once column `j−1` is fully covered, the only thing the
future needs to know about the past is **which cells of column `j` are
already occupied** by tiles that stuck out of column `j−1`. Everything
else — how column `j−5` was tiled — is irrelevant.

**That memory is `n` bits, and `n ≤ 10`.** So the state is a `1024`-way
bitmask called the **profile**. This is the textbook broken-profile
DP, in its *count* flavour (modular addition) rather than its minimise
flavour.

**Horizontal tiles are the only thing that crosses a column boundary.**
A vertical tile lives entirely inside one column. So the transition is:
given the incoming profile, choose for each free cell whether it starts
a horizontal tile (spilling right, setting a bit in the outgoing
profile) or is half of a vertical pair.

## 3. Brute force

**The honest first idea.** Scan the grid in reading order; at the first
uncovered cell, try placing a tile to the right and a tile downwards,
recurse, undo. That is a clean backtracking search and it is correct.

**Cost.** Time is roughly `O(2^(n·m))` in the worst case, space `O(n·m)`.

```
n·m = 10 × 1000 = 10 000 cells  ⇒  ~5000 tiles
branching ~2 per tile  ⇒  ~2⁵⁰⁰⁰ leaves
and the true answer itself has ~1000 digits  ⇒  hopeless
```

Even `4 × 7` — the sample — has only 781 tilings, so backtracking
finishes instantly there. That is exactly the trap: the brute force
passes the sample and dies on test 2.

**The intermediate idea worth naming:** memoise on "(cell index,
profile of the next `n` cells)". That is the same DP written cell-wise
instead of column-wise, `O(n·m·2ⁿ)` — also fast enough, and it is what
"broken profile" literally refers to. The column-wise version below is
easier to get right under pressure.

## 4. Optimal approach

**The profile.** Bit `r` of the incoming mask means "row `r` of this
column is already covered by a tile that came from the left".

```
 rows of column j          option A            option B
 ┌──────────────┐    ┌──────────────┐   ┌──────────────┐
 │ row 0  ▓▓▓▓  │    │ row 0  ▓▓▓▓  │   │ row 0  ▓▓▓▓  │
 │ row 1   ..   │    │ row 1  ▶▶▶▶  │   │ row 1  ████  │
 │ row 2   ..   │    │ row 2  ▶▶▶▶  │   │ row 2  ████  │
 │ row 3  ▓▓▓▓  │    │ row 3  ▓▓▓▓  │   │ row 3  ▓▓▓▓  │
 └──────────────┘    └──────────────┘   └──────────────┘
   mask in = 1001      out = 0110         out = 0000
   ▓ owed from          ▶ starts a         █ vertical pair,
     column j−1           tile that          both halves in
                          spills right       column j
```

Two free rows, two legal completions. Rows 1 and 2 are adjacent, so
they may pair vertically; had the free rows been 1 and 3, the vertical
option would not exist and only one completion would remain.

**The DP, stated flat:**

| Piece | Definition |
|---|---|
| State | `dp[j][mask]` = ways to fully cover columns `0 … j−1` |
| Meaning of mask | cells of column `j` already filled from the left |
| Transition | `dp[j+1][out] += dp[j][mask]` per legal completion |
| Base case | `dp[0][0] = 1` — column 0 is owed nothing |
| Answer / order | `dp[m][0]`; `j` ascending `0 → m−1` |

**Read it as:** the number of ways to tile everything strictly left of
column `j` such that the spill-over into column `j` is exactly `mask`.

- `mask` — incoming profile, `n` bits, bit `r` = row `r` is taken
- `out` — outgoing profile, the bits that spill into column `j+1`
- `dp[m][0]` — nothing may hang off the right edge, so the final
  profile must be all zeros

The steps:

1. Enumerate, **once**, every `(mask → out)` pair. Walk rows `0 … n−1`:
   a taken row is skipped; a free row either starts a horizontal tile
   (set that bit in `out`) or pairs vertically with the row below,
   which must also be free, consuming both.
2. Store the results as `trans[mask]`, a plain `int[]`.
3. Start with `dp[0] = 1` and sweep `m` columns, adding modulo
   `10⁹ + 7` into a fresh array each time.
4. Print `dp[0]` after the last column.

**Invariant.** After processing column `j`, `dp[mask]` counts complete
tilings of columns `0 … j` whose overhang into column `j+1` is `mask`,
and no partially-covered cell exists to the left of column `j+1`.

**A table small enough to print.** The sample's `4 × 7` state space is
16 masks wide; here is the same DP on a `2 × 3` board, whose answer is
3. Masks are written `row1 row0`.

```
mask \ column     0     1     2     3
     00           1     1     2     3   <- answer is dp[3][00]
     01           0     0     0     0
     10           0     0     0     0
     11           0     1     1     2
```

Trace one step. From `00` the two completions are "two horizontals"
(`out = 11`) and "one vertical" (`out = 00`), so column 1 gets `1` in
both rows. From `11` everything is already covered, so the only
completion is `out = 00`. Column 3's `00` cell holds `2 + 1 = 3`. The
odd masks stay zero because a lone covered row in a 2-row board can
never be completed — the leftover row has no partner.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int MOD = 1_000_000_007;
    static int n;
    static int[] buf = new int[1 << 10];
    static int cnt;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        int size = 1 << n;

        int[][] trans = new int[size][];  // mask -> legal next masks
        for (int mask = 0; mask < size; mask++) {
            cnt = 0;
            gen(0, mask, 0);
            trans[mask] = Arrays.copyOf(buf, cnt);
        }

        long[] dp = new long[size];
        dp[0] = 1;                        // column 0 owes nothing
        for (int col = 0; col < m; col++) {
            long[] nd = new long[size];
            for (int mask = 0; mask < size; mask++) {
                long v = dp[mask];
                if (v == 0) continue;
                for (int t : trans[mask]) nd[t] = (nd[t] + v) % MOD;
            }
            dp = nd;
        }
        io.println(dp[0]);                // nothing spills past m
        io.flush();
    }

    // walk the rows of one column, deciding each free cell
    static void gen(int row, int cur, int nxt) {
        if (row == n) { buf[cnt++] = nxt; return; }
        if ((cur & (1 << row)) != 0) {
            gen(row + 1, cur, nxt);
            return;
        }
        gen(row + 1, cur, nxt | (1 << row));     // tile spills right
        if (row + 1 < n && (cur & (1 << (row + 1))) == 0)
            gen(row + 2, cur, nxt);              // vertical tile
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
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at 10 × 1000 |
|---|---|---|---|
| Backtracking search | `O(2^(n·m))` | `O(n·m)` | never finishes |
| Cell-wise profile DP | `O(n · m · 2ⁿ)` | `O(2ⁿ)` | ~10⁷, AC |
| Column-wise (below) | `O(m · 3ⁿ)` | `O(2ⁿ)` | ~0.05 s, AC |

`3ⁿ` is the total number of `(mask, out)` pairs — each free row is
"taken", "spills", or "vertical", and that is three states per row. At
`n = 10` that is `59 049` pairs, precomputed once, then `1000` column
sweeps over them: about `6·10⁷` modular adds on primitive arrays.

## 7. Gotchas

- **The answer is `dp[m][0]`, not the sum over masks.** A non-zero
  final profile means a tile is hanging off the right edge of the
  board. Summing gives a much larger, entirely wrong number.
- **Odd area needs no special case.** `n·m` odd makes every path die
  on its own and `dp[m][0]` comes out `0` — verify with `3 3`, which
  must print `0`, before trusting the loop.
- **The vertical move must check the row below is also free.** Testing
  only `row + 1 < n` lets a vertical tile overlap a cell that a
  left-hand neighbour already claimed.
- **Mask over the small dimension.** Here `n ≤ 10` and `m ≤ 1000`, so
  the profile is over rows. If a variant gives you `1000 × 10`, swap
  the two before building the mask or `2ⁿ` explodes.
- **Precompute `trans` once.** Re-running the row recursion inside the
  column loop costs `m · 3ⁿ` recursive calls instead of array reads —
  correct, but several times slower for no reason.
- **Accumulate in `long` and reduce with `%` on every add.** Two values
  below `10⁹` sum to under `2·10⁹`, which overflows `int` (toolkit
  trap 3 and §6).

## 8. Interview angle

- The whole interview is the question **"what exactly does the bitmask
  remember?"** Answer in one sentence — "which cells of the next column
  are already covered by tiles spilling out of this one" — and the rest
  is bookkeeping. Candidates who cannot say it out loud never finish.
- The natural follow-up is **blocked cells**: some squares are walls.
  Nothing structural changes — pre-set those bits in the incoming mask
  for that column and drop completions that try to cover them.
- The harder follow-up is **`m` up to `10¹⁸`**. The column sweep is a
  fixed linear map on a `2ⁿ`-vector, so build the `2ⁿ × 2ⁿ` transfer
  matrix and binary-exponentiate it: `O(2³ⁿ log m)`. Mentioning this
  even without coding it is a strong signal.
- Transfers to LC 790 Domino and Tromino Tiling (the `n = 2` case with
  an extra piece) and to any "count configurations of a narrow grid"
  problem — the `n ≤ 10` and `n ≤ 15` constraints are the tell.
