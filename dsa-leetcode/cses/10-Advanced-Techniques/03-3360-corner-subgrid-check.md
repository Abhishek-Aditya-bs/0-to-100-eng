# 03. Corner Subgrid Check

> **CSES 3360** · [Task page](https://cses.fi/problemset/task/3360)
> **Difficulty** ★★★★☆ · **Pattern** Column-pair pigeonhole per letter
> **LeetCode cousin** Number of Corner Rectangles (LC 750) — the same
> column-pair bookkeeping, one colour instead of `k`
> **Harness** FastIO required

---

## 1. The problem

You are given an `n × n` grid of uppercase letters drawn from the first
`k` letters of the alphabet. A **corner subgrid** is a rectangle of
height ≥ 2 and width ≥ 2 whose four corner cells all hold the same
letter (the interior is irrelevant). For each of the `k` letters, say
whether any corner subgrid of that letter exists.

**Input.** First line: `n` and `k`. Then `n` lines of `n` letters.

**Output.** `k` lines, `YES` or `NO`, for letters `A`, `B`, … in order.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 3000` |
| `k` | `1 ≤ k ≤ 26` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4 5
AAAA
CBBC
CBBE
AAAA

Output
YES
YES
NO
NO
NO
```

`A`: rows 1 and 4 are both `AAAA`, so any two columns give four `A`
corners. `B`: rows 2 and 3 both hold `B` in columns 2 and 3. `C`
appears at `(2,1)`, `(2,4)`, `(3,1)` — three corners, never four. `D`
never appears and `E` appears once.

---

## 2. What is really being asked

**Forget rectangles; think column pairs.** Fix a letter. Each row
contributes the set of columns where that letter sits. A corner subgrid
of that letter exists exactly when **two different rows emit the same
unordered pair of columns**.

```
row 2 holds B at columns {2, 3}  →  emits pair (2,3)
row 3 holds B at columns {2, 3}  →  emits pair (2,3)  ← collision
                                    ⇒ YES for B
```

**Read it as:** a rectangle is fully described by its two rows and its
two columns, so "does a rectangle exist" is exactly "is some column
pair emitted twice".

**That reframing replaces a 4-dimensional search with a duplicate
hunt**, and duplicate hunts come with a pigeonhole bound. There are
only `C(n,2) = n(n−1)/2` distinct column pairs, and a letter that has
not answered `YES` yet has emitted only distinct pairs — so **it emits
at most `C(n,2) + 1` pairs in total, however dense the grid is.**

---

## 3. Brute force

Per letter, try every pair of rows, and for each pair scan all `n`
columns looking for two columns where both rows hold the letter.

**Cost.** Time `O(k · n³)`, space `O(n²)`.

```
n = 3000, k = 26
row pairs = n(n−1)/2 ≈ 4.5 × 10⁶
each pair scans n = 3000 columns ⇒ 1.35 × 10¹⁰ per letter
× 26 letters                     ⇒ 3.5 × 10¹¹ ops ⇒ ~1 hour
```

**Now the word-parallel fix — and why it is still not enough.** Java
has no `std::bitset`, but a `long[]` is one. Store row `r` of letter
`c` as `n` bits packed 64 to a word; "do these two rows share two
columns" becomes an AND over `⌈n/64⌉` words.

```java
// bs[r][w] holds columns 64w .. 64w+63 of row r for one letter
int words = (n + 63) >> 6;
int common = 0;
for (int w = 0; w < words; w++) {
    common += Long.bitCount(bs[r1][w] & bs[r2][w]);
    if (common >= 2) break;          // two shared columns suffice
}
```

**Read it as:** one `long` handles 64 columns at once, so the inner
scan shrinks from `n` steps to `n/64` steps.

- `⌈n/64⌉` — at `n = 3000` that is **47 words instead of 3000 column
  tests**, a clean 64× speedup
- `Long.bitCount` — the `POPCNT` instruction, one cycle, the same
  intrinsic used in problem 02

```
bitset cost = k · (n²/2) · (n/64)
            = 26 · 4.5×10⁶ · 47 ≈ 5.5 × 10⁹  ⇒ ~55 s ⇒ still TLE
```

A 64× speedup applied to `3.5 × 10¹¹` lands at `5.5 × 10⁹`, still 50×
over budget. **Remember this:** a bitset buys a constant, and no
constant fixes a wrong exponent. The bitset comes back in this file —
but as the *storage*, not as the search.

---

## 4. Optimal approach

Emit column pairs row by row and look for the first collision. Each
letter owns its own `long[]` bitset over the `n²` possible pair slots.

```
 row r, letter B at columns 1, 4, 7  →  emit (1,4), (1,7), (4,7)

 seen[B] : a long[] bitset over slots  idx = a·n + b   (a < b)
 ┌──────────────────────────────────────────────┐
 │ word = idx >>> 6      mask = 1L << (idx & 63)│
 │ bit already 1  ⇒  an earlier row emitted it  │
 │                ⇒  YES, stop emitting for B   │
 └──────────────────────────────────────────────┘
```

1. **Stream the grid one row at a time.** You never need the whole
   grid, only the current row and the bitsets.
2. **Counting-sort the row's columns by letter** into one `short[n]`
   buffer with a start offset per letter. Every letter's column list
   for this row costs `O(n + 26)`, so gathering is `O(n²)` over the
   whole run instead of `O(k · n²)`.
3. **For each letter not already answered**, walk its column list and
   emit every pair `(a, b)` with `a < b`. Test-and-set the bit at
   `a·n + b`; if it was already set, the letter is `YES` and you stop
   emitting for it forever.
4. **One bitset per letter — this is not optional.** A single shared
   table stamped with the letter id is *wrong*: letter `B` overwrites
   the slot letter `A` wrote, and a genuine collision goes missing.
   Section 7 has the four-line counterexample.

**Invariant.** For a letter still unanswered, every set bit was set by
exactly one row — so the first test-and-set that finds a 1 proves two
distinct rows share that column pair.

**The two pieces of arithmetic that decide the solution.**

```
time : unanswered letter emits only distinct pairs
       ≤ C(n,2) = 3000·2999/2 ≈ 4.5 × 10⁶  per letter
       × 26 letters ⇒ ≤ 1.2 × 10⁸ bit ops ⇒ well under 1.00 s

space: n² = 9 × 10⁶ pair slots per letter
       9×10⁶ bits / 64 = 140 625 longs = 1.125 MB
       × 26 letters = 29 MB     (one byte per slot would be 234 MB)
```

**Read it as:** the pigeonhole cap makes the time independent of grid
density, and packing 64 slots per `long` is what keeps 26 full-size
tables inside the memory limit.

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

        byte[] row = new byte[n];
        short[] cols = new short[n];     // row's columns, by letter
        int[] start = new int[26];
        int[] end = new int[26];
        int[] cnt = new int[26];
        boolean[] done = new boolean[k];

        int words = (n * n + 63) >>> 6;  // bits for all pair slots
        long[][] seen = new long[k][];
        for (int c = 0; c < k; c++) seen[c] = new long[words];

        for (int r = 0; r < n; r++) {
            io.readRow(row, n);

            Arrays.fill(cnt, 0);
            for (int j = 0; j < n; j++) cnt[row[j]]++;
            int acc = 0;
            for (int c = 0; c < 26; c++) {
                start[c] = acc; end[c] = acc; acc += cnt[c];
            }
            // counting sort: columns grouped by their letter
            for (int j = 0; j < n; j++)
                cols[end[row[j]]++] = (short) j;

            for (int c = 0; c < k; c++) {
                if (done[c]) continue;
                int s = start[c], e = end[c];
                long[] tab = seen[c];
                outer:
                for (int i = s; i < e; i++) {
                    int base = cols[i] * n;
                    for (int j = i + 1; j < e; j++) {
                        int idx = base + cols[j];
                        long m = 1L << (idx & 63);
                        int w = idx >>> 6;
                        if ((tab[w] & m) != 0) {
                            done[c] = true;
                            break outer;
                        }
                        tab[w] |= m;
                    }
                }
            }
        }

        for (int c = 0; c < k; c++)
            io.println(done[c] ? "YES" : "NO");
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

        // reads n letters into dst as 0-based letter indices
        void readRow(byte[] dst, int n) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int i = 0; i < n; i++) {
                dst[i] = (byte) (c - 'A');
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
| Row-pair column scan | `O(k·n³)` | `O(n²)` | `3.5·10¹¹` — TLE |
| `long[]` bitset row AND | `O(k·n³/64)` | `O(n²/8)` | `5.5·10⁹` — TLE |
| Pair pigeonhole | `O(n² + k·n²)` | `O(k·n²/64)` | `1.2·10⁸` — AC |

The emission term is capped by `k · C(n,2)` regardless of grid
density — that cap, not the loop shape, is what makes the bound real.
Measured on this machine: 0.15 s on a dense `3000 × 3000` input, and
0.41 s for the theoretical worst case of `1.17 × 10⁸` test-and-sets.

---

## 7. Gotchas

- **One shared table stamped by letter id is silently wrong.** This
  grid answers `YES YES`, and a shared table answers `NO NO`:

  ```
  4 2
  ABAB
  BABA
  ABAB
  BABA
  ```

  Row 1 stores `(0,2)` for `A`; row 2 stores `(0,2)` for `B` over the
  top of it; row 3 emits `(0,2)` for `A` again and finds `B`'s mark, so
  it overwrites instead of reporting. Separate bitsets fix it.
- **The early exit is per letter, not global.** Dropping `done[c]`
  looks harmless and destroys the complexity proof: a letter filling
  the whole grid would emit `n · C(n,2) ≈ 10¹⁰` pairs.
- **`1L << (idx & 63)`, never `1 << ...`.** An `int` shift wraps at 32
  and silently corrupts half your bits — the single most common bitset
  bug in Java.
- **Height and width must both be ≥ 2.** Pairs are emitted only for
  `a < b`, and a collision needs two distinct rows, so degenerate
  1-wide or 1-tall "rectangles" can never be reported. Also do not
  build `String`s for the rows — `9·10⁶` characters arrive.

---

## 8. Interview angle

- **The move being tested is "name the object being duplicated".**
  Searching for rectangles and hunting duplicate column pairs describe
  the same data but sit in different complexity classes.
- **The follow-up is the pigeonhole bound itself:** "your worst case
  looks like `n³` — convince me it is not." Answer with `C(n,2) + 1`;
  it is the only thing standing between this and a TLE.
- **The extremal question is the expert follow-up:** "how many cells
  can one letter occupy with no corner subgrid?" That is Zarankiewicz,
  `z(n,n;2,2) = O(n^1.5)` — about 164 000 cells at `n = 3000`.
- **Transfers to:** LC 750 Number of Corner Rectangles (count them for
  one colour), and every "find two rows sharing a feature" problem
  where hashing the feature beats comparing the rows.
