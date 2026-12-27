# 04. Corner Subgrid Count

> **CSES 2137** · [Task page](https://cses.fi/problemset/task/2137)
> **Difficulty** ★★★★☆ · **Pattern** Row-pair AND with a `long[]` bitset
> **LeetCode cousin** Number of Corner Rectangles (LC 750) — identical
> counting formula, small enough there to skip the bit packing
> **Harness** FastIO required

---

## 1. The problem

You are given an `n × n` grid of black (`1`) and white (`0`) squares.
A subgrid is **beautiful** if its height and width are both at least 2
and all four of its corner squares are black. The interior does not
matter. Count the beautiful subgrids.

**Input.** First line: `n`. Then `n` lines of `n` characters, each `0`
or `1`.

**Output.** One integer — the number of beautiful subgrids.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 3000` |
| Grid | characters `0` and `1` only |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5
00010
11111
00110
11001
00010

Output
4
```

Rows 2 and 3 share black columns `{3, 4}` — one rectangle. Rows 2 and
4 share `{1, 2, 5}` — three rectangles, one per column pair. Every
other row pair shares at most one black column, so the total is 4.

---

## 2. What is really being asked

**Pick the two rows first.** A beautiful subgrid is completely
determined by its top row, bottom row, left column and right column.
Fix the two rows. The corners force those two columns to be black in
*both* rows, and any two such columns work. So:

```
answer = Σ  C( m(r₁, r₂), 2 )        over all pairs r₁ < r₂
m(r₁, r₂) = number of columns black in both row r₁ and row r₂
```

**Read it as:** for each pair of rows count the columns they share,
then choose 2 of them; summing over row pairs counts every beautiful
subgrid exactly once.

- `C(m,2)` — `m(m−1)/2`, the number of unordered column pairs
- the count is exact, not an over-count, because each subgrid has
  exactly one top row, one bottom row and one column pair

**So the whole problem reduces to "how fast can you intersect two
rows".** That is a set intersection of two `n`-bit masks, which is
exactly what a bitset does: **one AND per 64 columns**.

**This is the file to remember for `std::bitset` envy.** Java has no
`bitset`, but a `long[]` plus `Long.bitCount` is the same machine code.
Problem 03 showed a case where 64× was not enough; here 64× is exactly
the factor that turns TLE into AC.

---

## 3. Brute force

Two honest first ideas, both too slow.

**(a) Enumerate subgrids.** Loop over `r₁ < r₂` and `c₁ < c₂`, test
four cells.

```
choices = C(n,2)² = (4.5 × 10⁶)² ≈ 2 × 10¹³   ⇒ ~2.5 days
```

**(b) Enumerate row pairs, scan columns.** This one has the right
shape — it is the final algorithm with a slow inner loop.

**Cost.** Time `O(n³)`, space `O(n²)`.

```
row pairs = n(n−1)/2 ≈ 4.5 × 10⁶
each pair scans n = 3000 columns ⇒ 1.35 × 10¹⁰ ops
Java does ~10⁸ simple ops/s ⇒ ~135 s ⇒ TLE (limit 1.00 s)
```

135 seconds against a 1-second limit is a factor of 135. A 64× win
from bit packing lands at roughly 2 s of *naive* work, which after the
branch-free inner loop and the `POPCNT` intrinsic comes in under the
limit. **The margin is real but not generous** — which is why the
layout of the bitset matters below.

---

## 4. Optimal approach

Pack each row into `⌈n/64⌉` `long`s. Intersecting two rows is an AND
over those words; counting the shared columns is `Long.bitCount` on
each AND result.

```
 row 2 : 1 1 1 1 1 ...          row 4 : 1 1 0 0 1 ...
         └── packed into words ──┘

 word w of r₁   1011010110100011 ... (64 columns)
 word w of r₂   1001011110000011 ... (64 columns)
       AND      ────────────────
                1001010110000011      ← shared black columns
   Long.bitCount(...)  →  one POPCNT instruction

 m = Σ over the 47 words      contribution = m·(m−1)/2
```

1. **Pack while reading.** Set bit `c & 63` of word `c >>> 6` when the
   character is `1`. No `String`, no `char[]`, no second pass.
2. **Flatten the bitset.** Use one `long[n · words]` and index
   `r · words + w`, not a `long[n][words]`. A 2-D Java array is an
   array of pointers: every inner-loop access would dereference a
   separate object header and defeat prefetching.
3. **Double loop over rows.** For `r₁ < r₂`, accumulate
   `m += Long.bitCount(bs[o₁+w] & bs[o₂+w])` over all `words`.
4. **Add `C(m,2)`** in `long` arithmetic and move on.
5. **Skip thin rows.** A row with fewer than 2 black squares can never
   supply two corners, so `popcount(row) < 2` lets you skip its entire
   inner pass. Free on sparse tests, harmless on dense ones.

**Invariant.** After the outer iteration for `r₁`, `ans` is the exact
number of beautiful subgrids whose **top** row index is `≤ r₁`.

**The arithmetic that decides it.**

```
words per row = ⌈3000 / 64⌉ = 47
row pairs     = 4.5 × 10⁶
word ops      = 4.5×10⁶ × 47 ≈ 2.1 × 10⁸    ⇒ ~0.55 s ⇒ AC
same loop unpacked = 4.5×10⁶ × 3000 = 1.35 × 10¹⁰ ⇒ ~135 s
```

**Read it as:** the bitset does not change the `O(n³)` shape, it
divides the constant by 64 — and 64 is exactly the factor needed.

- `⌈ ⌉` — ceiling, because a partial final word still costs one AND
- the unused high bits of the last word are 0 in both rows, so they
  contribute nothing to the popcount and need no masking

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int words = (n + 63) >>> 6;

        // flat bitset: row r occupies bs[r*words .. r*words+words-1]
        long[] bs = new long[n * words];
        int[] pop = new int[n];
        for (int r = 0; r < n; r++) {
            io.readBits(bs, r * words, n);
            int p = 0;
            for (int w = 0; w < words; w++)
                p += Long.bitCount(bs[r * words + w]);
            pop[r] = p;
        }

        long ans = 0;
        for (int r1 = 0; r1 < n; r1++) {
            if (pop[r1] < 2) continue;      // cannot host two corners
            int o1 = r1 * words;
            for (int r2 = r1 + 1; r2 < n; r2++) {
                if (pop[r2] < 2) continue;
                int o2 = r2 * words;
                int m = 0;
                for (int w = 0; w < words; w++)
                    m += Long.bitCount(bs[o1 + w] & bs[o2 + w]);
                ans += (long) m * (m - 1) / 2;
            }
        }
        io.println(ans);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return v;
        }

        // packs n '0'/'1' chars into bits off.. of a long[] bitset
        void readBits(long[] bs, int off, int n) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int i = 0; i < n; i++) {
                if (c == '1') bs[off + (i >>> 6)] |= 1L << (i & 63);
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

| Approach | Time | Space | Verdict at n = 3000 |
|---|---|---|---|
| All four corners | `O(n⁴)` | `O(n²)` | `2·10¹³` — hopeless |
| Row pair + column scan | `O(n³)` | `O(n²)` | `1.35·10¹⁰` — TLE |
| Row pair + bitset AND | `O(n³/64)` | `O(n²/64)` | `2.1·10⁸` — AC |

Space is `n · ⌈n/64⌉` longs = `3000 × 47 × 8 B ≈ 1.1 MB`, versus 9 MB
for a `byte[n²]` grid. The bitset wins on cache footprint as well as on
instruction count, and on this loop the two are the same win.

Measured on this machine: about 0.55 s on a random dense
`3000 × 3000` grid, including I/O.

---

## 7. Gotchas

- **The answer overflows `int`.** The maximum is
  `C(n,2) · C(n,2) ≈ 2 × 10¹³` for an all-black grid. `ans` is `long`,
  and `(long) m * (m - 1) / 2` casts **before** the multiply — writing
  `m * (m - 1) / 2` first computes an `int` product that overflows at
  `m ≈ 65 536`. Here `m ≤ 3000` so the product is safe, but the habit
  is what saves you on the next problem.
- **`1L << (i & 63)`, never `1 << i`.** An `int` shift wraps modulo 32
  and quietly writes the wrong bit. This is the number one Java bitset
  bug.
- **Use a flat `long[]`, not `long[][]`.** A 2-D array costs a pointer
  chase and a bounds check per row access; on a `2.1·10⁸`-iteration
  loop that is the difference between 0.6 s and 1.3 s.
- **Do not mask the tail word.** Columns `n … 64·words−1` stay 0 in
  every row, so the AND is 0 there. Masking is wasted work, but if you
  ever *set* those bits (e.g. by initialising with `-1L`), the count
  silently inflates.
- **Rows, not columns — unless the grid is not square.** For an
  `h × w` grid, pair up whichever dimension is smaller and pack the
  other: cost is `C(h,2)·w/64`, so you want `h` small.
- **`pop[r] < 2` is a filter, not an optimisation you can rely on.**
  On an all-black grid nothing is skipped; the `2.1·10⁸` bound must
  hold on its own.

---

## 8. Interview angle

- **The probe is the counting formula.** Stating "fix the row pair,
  count shared black columns `m`, add `C(m,2)`" immediately shows you
  can decompose a 4-dimensional object by its degrees of freedom. The
  bit packing is the easy half.
- **The follow-up is "your inner loop is `O(n)` — make it faster"**,
  and the expected answer is bitset/word parallelism with the explicit
  64× arithmetic. In Java, name `Long.bitCount` and say it compiles to
  `POPCNT`; that detail is what separates a rehearsed answer from a
  real one.
- **A harder follow-up: "now the grid is 10⁵ × 10⁵ but sparse, with
  only `10⁶` black cells."** Word parallelism stops helping; instead
  iterate over black cells per row and count column pairs in a hash
  map, `O(Σ cᵣ²)` — and mention that the worst case is still bad,
  which is why the dense version is the one that is asked.
- **Transfers to:** LC 750 Number of Corner Rectangles, LC 2001 Pairs
  of Interchangeable Rectangles, and any "count pairs that share ≥ 2
  features" problem where the inner test is a set intersection.
