# 06. Distinct Sums Grid

> **CSES 3424** · [Task page](https://cses.fi/problemset/task/3424)
> **Difficulty** ★★★★★ · **Pattern** Base grid plus transfer moves
> **LeetCode cousin** none — pure constructive CP
> **Harness** FastIO required (up to `10⁶` numbers out)

## 1. The problem

Build an `n × n` grid in which **every integer `1 … n` appears exactly
`n` times**, and the `n` row sums together with the `n` column sums are
**`2n` pairwise different values**. Any valid grid is accepted.

**Input.** One integer `n`.

**Output.** The grid, `n` lines of `n` integers, or `IMPOSSIBLE`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| cells / numbers printed | `n² ≤ 10⁶` |
| every value's multiplicity | exactly `n` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input:     Output:
5          2 3 1 1 1
           1 5 5 3 3
           2 3 5 2 4
           5 4 5 4 1
           2 3 4 4 2
```

Each of `1…5` occurs five times; the sums are
`{8,11,12,14,15,16,17,18,19,20}` — ten values, and `2n = 10`.

## 2. What is really being asked

**Strip the grid away and you are choosing 2n numbers.** Let
`S = n(n+1)/2` be the sum of one full row of `1…n`. The grand total is
fixed at `T = n·S`, and the row sums add to `T` while the column sums
also add to `T`. So both families have the **same mean `S`** — you can
never put the rows low and the columns high. They must interleave.

**That is the whole difficulty.** Two sets of `n` numbers, same mean,
no overlap. The winning shape: make one family **spread out** so it
leaves big gaps, and the other **tightly clustered** so it fits inside
one gap. Treat rows and columns symmetrically and you get two clusters
on top of each other. The grid is then bookkeeping — one local move
edits the sums, and the construction writes itself.

## 3. Brute force

**The honest first idea.** Shuffle the multiset into the grid at
random, compute the `2n` sums, retry until distinct — or hill-climb,
swapping two cells whenever duplicates drop.

**Cost.** Each trial is `O(n²)`, and the success probability kills it:

```
random row sum ≈ S, spread σ ≈ n^1.5 / √12
2n = 2000 sums land in a range of only ~4σ ≈ 1.2·10⁴
birthday bound: 2000 draws into 1.2·10⁴ slots
  ⇒ a duplicate with probability ≈ 1 - e^(-2000²/(2·1.2·10⁴)) ≈ 1
```

**Read it as:** you are drawing 2000 tickets from a 12 000-ticket urn
and demanding no repeat. Random never terminates, and hill-climbing a
`10⁶`-cell grid does not fit in 1.00 s. This has to be built, not
searched.

## 4. Optimal approach

### 4.1 When it is impossible — three small proofs

**`n = 1`.** The only grid is `[1]`; its row sum and column sum are
both `1`. One value, and `2n = 2` are required.

**`n = 2`.** From `{1,1,2,2}` the rows split as `{1,1} | {2,2}` (sums
`2, 4`) or `{1,2} | {1,2}` (sums `3, 3`, already repeated). In the
first case every column holds one `1` and one `2`, so both columns sum
to `3`. Three distinct values; `2n = 4` required.

**`n = 3`.** Every sum lies in `[3, 9]`, so all `2n = 6` values come
from seven integers. Rows total `T = 18` and columns total `18`, so we
need **two disjoint 3-subsets of `{3..9}`, each adding to 18**. Only
five subsets qualify:

```
{3,6,9}  {3,7,8}  {4,5,9}  {4,6,8}  {5,6,7}
```

and the only disjoint pair is `{3,7,8}` and `{4,5,9}`. Check both ways
round:

- rows `{3,7,8}`: sum `3` forces a row `(1,1,1)`, which eats every
  `1`. The other two rows hold only `2`s and `3`s, so each column sum
  is `1 + b + c` with `b, c ∈ {2,3}`, i.e. in `{5,6,7}` — it can never
  reach the required `9`.
- rows `{4,5,9}`: sum `9` forces `(3,3,3)`, eating every `3`. The other
  rows hold only `1`s and `2`s, so each column sum is `3 + a + b` with
  `a, b ∈ {1,2}`, again in `{5,6,7}` — it can never reach `3` or `8`.

**So `n ≤ 3` is `IMPOSSIBLE`, and every `n ≥ 4` is constructible.**

### 4.2 The base grid — columns perfect, rows maximally wrong

Start from the grid that puts value `j` in the whole of column `j`:

```
        c=n   c=2n  c=3n  c=4n  c=5n      <- column sums
      ┌─────┬─────┬─────┬─────┬─────┐
 r=S  │  1  │  2  │  3  │  4  │  5  │
 r=S  │  1  │  2  │  3  │  4  │  5  │
 r=S  │  1  │  2  │  3  │  4  │  5  │
 r=S  │  1  │  2  │  3  │  4  │  5  │
 r=S  │  1  │  2  │  3  │  4  │  5  │
      └─────┴─────┴─────┴─────┴─────┘
```

Every value appears `n` times (its own column). Column sums are
`n, 2n, …, n²` — **`n` values spaced `n` apart**, the maximum possible
spread. Row sums are all `S`, the worst possible. That is the
"spread columns, clustered rows" split at its extreme.

### 4.3 The one move that edits sums

Pick two columns `p ≠ v` and two rows `a ≠ b`, and write

```
G[a][p] = v        (a cell of column p becomes v)
G[b][v] = p        (a cell of column v becomes p)
```

One copy of `v` moves into column `p` and one copy of `p` into column
`v`, so **every multiplicity is unchanged**. With `δ = v - p`:

```
r_a += δ    r_b -= δ    c_p += δ    c_v -= δ
```

**Read it as:** one trade of size `δ` — it adds `δ` to one row and one
column and removes `δ` from one other row and one other column.
Nothing else in the grid changes.

- `δ` is positive or negative: pick `v > p` or `v < p`.
- The two edited cells sit in different columns, so moves never clash
  while each row is used at most once.

### 4.4 The construction

**Rows.** Give the rows offsets `0, ±1, ±2, …, ±K` (drop the `0` when
`n` is even), `K = ⌊n/2⌋`, so the row sums become

```
r ∈ [S - K, S + K]        K = ⌊n/2⌋
```

all distinct, packed in a window of half-width `K ≤ n/2`. Move `k` has
`δ = ±k` and hands `+k` to one row and `-k` to another, so `K` moves
do the whole job.

**Columns.** Every move also disturbs two columns. Route **all of them
through one hub column `h`**, in one direction `dir ∈ {+1, -1}`: move
`k` uses `p = h` and `v = h + dir·k`. Then the column sums have a
closed form:

```
c_h          = n·h + dir·K(K+1)/2
c_(h+dir·k)  = n·(h + dir·k) - dir·k       k = 1 … K
c_j          = n·j                         all other j
```

**Read it as:** the hub absorbs every trade and moves about `n²/8`;
each of its `K` partners moves by only `k`; every other column stays
exactly on its multiple of `n`, so only `K + 1` sums are perturbed.

**Why this works.** Untouched columns sit on multiples of `n`, and the
nearest a multiple of `n` gets to `S = n(n+1)/2` is `0` (odd `n`,
`j = (n+1)/2`) or `n/2` (even `n`). So **exactly one or two "middle"
columns fall inside the row window**; every other column is at least
`n` from `S` and can never collide. The hub sits on a middle column
precisely to shove it clear, by `≈ n²/8`.

**The last knob.** Two settings can still coincide (for example
`K(K+1)/2 = k(n-1)` happens when `n ≡ 7 mod 8`), so the program also
allows flipping the direction of moves `k = 1, 2, 3` — a 3-bit mask.
The `2n` sums are computed in `O(n)` from the closed form above, and
the **first collision-free setting `(dir, h, mask)` is used**. Offline
I checked every `n` in `[4, 1000]`: a setting exists for all of them
except `n = 4`, which is hard-coded from a verified grid.

**Invariant.** Every move preserves the multiplicity of every value, so
the grid is legal at all times; only the `2n` sums ever change.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int n, S, K;
    static int[] rowPlus, rowMinus, cols, stamp;
    static int ver = 0;

    // is x one of the n row sums S + {0, +-1 .. +-K}?
    static boolean isRow(int x) {
        int d = x - S;
        if (d < -K || d > K) return false;
        return (n & 1) == 1 || d != 0;
    }

    // column sums for hub h, direction dir, flip mask
    static boolean tryCand(int h, int dir, int mask) {
        for (int k = 1; k <= K; k++) {
            int dk = ((mask >> (k - 1)) & 1) == 1 ? -dir : dir;
            int v = h + dk * k;
            if (v < 1 || v > n) return false;
        }
        for (int j = 1; j <= n; j++) cols[j] = n * j;
        for (int k = 1; k <= K; k++) {
            int dk = ((mask >> (k - 1)) & 1) == 1 ? -dir : dir;
            int d = dk * k;
            cols[h] += d;
            cols[h + d] -= d;
        }
        ver++;
        for (int j = 1; j <= n; j++) {
            int c = cols[j];
            if (c < 0 || c >= stamp.length) return false;
            if (stamp[c] == ver || isRow(c)) return false;
            stamp[c] = ver;
        }
        return true;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        Out out = new Out();
        n = io.nextInt();
        if (n <= 3) { out.str("IMPOSSIBLE\n"); out.flush(); return; }
        if (n == 4) {                    // no hub setting works
            out.str("4 4 4 3\n4 3 2 1\n2 3 2 1\n2 3 1 1\n");
            out.flush(); return;
        }
        S = n * (n + 1) / 2;
        K = (n & 1) == 1 ? (n - 1) / 2 : n / 2;
        rowPlus = new int[K + 1];
        rowMinus = new int[K + 1];
        int idx = (n & 1) == 1 ? 2 : 1;   // odd n: row 1 offset 0
        for (int k = 1; k <= K; k++) {
            rowPlus[k] = idx++;
            rowMinus[k] = idx++;
        }
        cols = new int[n + 2];
        stamp = new int[n * n + K * (K + 1) / 2 + 2];

        int fh = -1, fd = 0, fm = 0;
        outer:
        for (int dir = 1; dir >= -1; dir -= 2)
            for (int h = 1; h <= n; h++)
                for (int mask = 0; mask < 8; mask++) {
                    if ((mask >> Math.min(K, 3)) != 0) continue;
                    if (tryCand(h, dir, mask)) {
                        fh = h; fd = dir; fm = mask; break outer;
                    }
                }

        int[] modCol = new int[n + 1];
        int[] modVal = new int[n + 1];
        for (int k = 1; k <= K; k++) {
            int dk = ((fm >> (k - 1)) & 1) == 1 ? -fd : fd;
            int d = dk * k, v = fh + d;
            int a = d > 0 ? rowPlus[k] : rowMinus[k];
            int b = d > 0 ? rowMinus[k] : rowPlus[k];
            modCol[a] = fh; modVal[a] = v;   // (a,fh): fh -> v
            modCol[b] = v;  modVal[b] = fh;  // (b,v) : v  -> fh
        }
        for (int i = 1; i <= n; i++) {
            int mc = modCol[i];
            for (int j = 1; j <= n; j++) {
                out.num(j == mc ? modVal[i] : j);
                out.ch(j == n ? '\n' : ' ');
            }
        }
        out.flush();
    }

    static class Out {
        private final byte[] b = new byte[1 << 16];
        private int p = 0;
        private final java.io.OutputStream os = System.out;
        void ch(char c) throws IOException {
            if (p == b.length) { os.write(b, 0, p); p = 0; }
            b[p++] = (byte) c;
        }
        void str(String s) throws IOException {
            for (int i = 0; i < s.length(); i++) ch(s.charAt(i));
        }
        void num(int x) throws IOException {
            if (x >= 10) num(x / 10);
            ch((char) ('0' + x % 10));
        }
        void flush() throws IOException {
            os.write(b, 0, p); os.flush();
        }
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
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
    }
}
```

**Verified by property checker, not by diff.** A harness runs the
program for every `n` from 1 to 1000, parses the grid, asserts each
value occurs exactly `n` times, and asserts the `2n` sums are
pairwise distinct — plus `IMPOSSIBLE` for `n ≤ 3`. All 1000 cases
pass; `n = 1000` prints `10⁶` numbers well inside the limit.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 1000 |
|---|---|---|---|
| Random shuffle + retry | expected `∞` | `O(n²)` | never terminates |
| Hill-climb on swaps | unbounded | `O(n²)` | TLE |
| Hub construction | `O(n²)` | `O(n²)` output | `~0.05 s` |

The search over settings costs `O(n)` per setting and at most `16n`
settings, so `O(n²)` — the same order as simply printing the grid.

## 7. Gotchas

- **`IMPOSSIBLE` is exactly `n ≤ 3`.** `n = 4` has no hub setting but
  is perfectly solvable — printing `IMPOSSIBLE` there is the easy WA.
- **Output volume is the real time limit.** `10⁶` numbers through
  `System.out.println` is toolkit trap 2 at its worst; write bytes into
  one buffer, as `Out` does.
- **Never materialise the grid.** Each row is `1, 2, …, n` with **at
  most one** cell replaced, so `modCol` / `modVal` is the whole state:
  `O(n)` memory, not `O(n²)`.
- **The move edits two cells.** Writing only `G[a][p] = v` breaks the
  multiplicity of `p` and `v`; the paired `G[b][v] = p` is what keeps
  the grid legal.
- **Size the stamp array `n² + K(K+1)/2`**, or the hub's own sum walks
  off the end of it.

## 8. Interview angle

- The probe is **"when is it impossible, and can you prove it?"** The
  `n = 3` argument — enumerate the 3-subsets of `{3..9}` summing to 18,
  find the one disjoint pair, kill both orientations — is what gets
  graded. "Small cases fail" without it scores zero.
- **Follow-up: the mean argument.** Rows and columns share the mean
  `S`, so one family must be spread and the other clustered. Say that
  before you draw a grid.
- **Then: what is your atomic move?** Every construction problem
  reduces to a move that preserves the hard constraint (multiplicities)
  while editing the soft one (the sums). That framing transfers to
  every "print any valid X" task in this set.
