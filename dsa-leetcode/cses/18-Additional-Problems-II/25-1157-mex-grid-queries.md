# 25. Mex Grid Queries

> **CSES 1157** · [Task page](https://cses.fi/problemset/task/1157)
> **Difficulty** ★★★☆☆ · **Pattern** Grundy table collapses to XOR
> **LeetCode cousin** none — pure CP (nearest: Nim Game, 292)
> **Harness** BufferedReader is fine

---

## 1. The problem

An infinite grid, rows and columns 1-indexed. Fill it left-to-right,
top-to-bottom: each square gets the **smallest nonnegative integer that
does not already appear to its left in the same row or above it in the
same column**. Given `y` and `x`, print the value at square `(y,x)`.

**Input** — one line with two integers `y` and `x`.

**Output** — one integer: the value at `(y,x)`.

| Quantity | Bound |
|---|---|
| `y`, `x` | `1 ≤ y, x ≤ 10⁹` |
| Queries | exactly one |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input             Output
3 5               6
```

Row 3 begins `2 3 0 1 6 …`; the fifth entry is `6` because `0,1,2,3,4,5`
are all already blocked by row 3's earlier cells or column 5's earlier
cells.

---

## 2. What is really being asked

**Classify it first.** The words "smallest nonnegative integer not
appearing among the positions you can move to" are the textbook
definition of **mex**, and mex-over-reachable-positions is the
definition of a **Grundy number**. So the grid is not a puzzle — it is
the Grundy table of a game, and the only question is which game.

**The game is two-pile Nim.** Sit at square `(y,x)` and use 0-indexed
coordinates `r = y−1`, `c = x−1`. The cells that block you are exactly
`(r, c′)` for `c′ < c` and `(r′, c)` for `r′ < r`. Read `r` and `c` as
two piles of stones: a legal move shrinks **one** pile to any strictly
smaller size. That is Nim with two piles, and its Grundy value is the
XOR of the pile sizes.

**So the whole problem is one expression.** No grid is ever built, no
loop runs, nothing is cached.

```
answer = (y − 1) XOR (x − 1)
```

**Read it as:** subtract one from each coordinate to get 0-indexed pile
sizes, then XOR them.

- `XOR` — bitwise exclusive-or, Java's `^`
- `y − 1`, `x − 1` — the 1-indexed statement is the only reason the
  offsets are there; the mathematics lives in 0-indexed space

**Why a senior candidate should still slow down.** The formula is one
line, but "I remember that it is XOR" is not an answer. The interview
value of this problem is entirely in Section 4: proving the mex
recurrence and the XOR closed form agree.

---

## 3. Brute force

The honest first idea: build the grid row by row and fill each cell by
scanning its row-prefix and column-prefix for the mex.

**Cost.** Filling `(y,x)` needs every cell of the `y × x` rectangle, and
each cell scans `O(y + x)` predecessors (or `O(1)` amortised with a seen
array per cell). Time `O(y · x · (y + x))`, space `O(y · x)`.

```
y = x = 10⁹
cells          = y · x = 10¹⁸
Java does ~10⁸ simple ops/s  ⇒  ~10¹⁰ s  ⇒  TLE
memory at 1 byte/cell        = 10¹⁸ B    ⇒  MLE by 10¹²×
```

**Read it as:** the rectangle alone is a billion-by-billion table, so
the brute force loses on memory before it ever loses on time.

The brute force is still worth writing **offline**: print the top-left
`16 × 16` corner, stare at it, and the XOR structure is visible in
about ten seconds. That is the intended discovery path, not the
intended submission.

---

## 4. Optimal approach

Print the top-left corner of the table and the answer stares back:

```
  x →    1  2  3  4  5  6  7  8
y = 1    0  1  2  3  4  5  6  7
    2    1  0  3  2  5  4  7  6
    3    2  3  0  1  6  7  4  5
    4    3  2  1  0  7  6  5  4
    5    4  5  6  7  0  1  2  3
    6    5  4  7  6  1  0  3  2
    7    6  7  4  5  2  3  0  1
    8    7  6  5  4  3  2  1  0
```

Two structures jump out. The main diagonal is all zeros (a position with
`r = c` XORs to 0). And the table is self-similar: the `8 × 8` block is
four `4 × 4` blocks, where the two off-diagonal blocks are the
diagonal block plus `4`. That is exactly what XOR on the top bit does.

**The claim.** With `r = y − 1` and `c = x − 1`, `g(r,c) = r XOR c`.

**Step 1 — nothing in the blocked set equals `r XOR c`.**
The blocked values are `{r XOR c′ : c′ < c}` and `{r′ XOR c : r′ < r}`.
XOR is injective in each argument: `r XOR c′ = r XOR c` forces `c′ = c`,
which is excluded. Same for the column. So `r XOR c` is *available*.

**Step 2 — every smaller value is blocked.** Take any `v < r XOR c`.
Let `d = v XOR (r XOR c)` and let `h` be the position of `d`'s highest
set bit. Because `v < r XOR c`, bit `h` of `r XOR c` is 1 and bit `h`
of `v` is 0. Bit `h` of `r XOR c` being 1 means **exactly one** of `r`,
`c` has that bit set.

```
if bit h of c is 1:   c′ = c XOR d   ⇒  c′ < c  and  r XOR c′ = v
if bit h of r is 1:   r′ = r XOR d   ⇒  r′ < r  and  r′ XOR c = v
```

**Read it as:** XOR-ing by `d` clears the coordinate's top differing bit,
which strictly decreases it, and lands the cell on the value `v`.

- `d` — the bit pattern separating `v` from `r XOR c`
- `h` — the highest bit where they differ, so `d`'s leading bit
- flipping a set bit off always decreases a number, because every bit
  below it together is worth less than that bit

Steps 1 and 2 together say: `r XOR c` is absent from the blocked set and
everything below it is present. That is the definition of mex, so
`g(r,c) = r XOR c`. ∎

**Invariant.** After filling any prefix of the grid in reading order,
every filled cell `(r,c)` holds `r XOR c` — the induction never needs
more than the two facts above.

**Sanity check with the sample.** `y=3, x=5` gives `r=2, c=4`,
`2 XOR 4 = 0b010 XOR 0b100 = 0b110 = 6`. ✓

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int y = io.nextInt();
        int x = io.nextInt();
        // Grundy value of two-pile Nim with piles (y-1, x-1)
        io.println((y - 1) ^ (x - 1));
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md) ----------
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
| Fill the `y × x` grid | `O(y·x·(y+x))` | `O(y·x)` | MLE, then TLE |
| Memoised recursion on mex | `O(y·x)` | `O(y·x)` | still `10¹⁸` cells |
| XOR closed form | `O(1)` | `O(1)` | passes with ~0 ms |

---

## 7. Gotchas

- **Subtract one from both coordinates.** `y ^ x` is wrong and the
  sample still nearly looks right by accident on some inputs: `3 ^ 5`
  is `6` too. Test `1 1` — the answer is `0`, and `1 ^ 1 = 0` as well.
  Test `2 3`: correct is `1 ^ 2 = 3`, the buggy version gives `1`.
- `y` and `x` reach `10⁹ < 2³¹`, so `int` is safe here and the XOR of
  two nonnegative ints is nonnegative. No `long` needed — one of the
  few CSES problems where that is true.
- Java's `^` on `int` is bitwise XOR. `Math.pow`-style thinking, or
  `**` from another language, does not exist here.
- There is **one** query despite the plural in the title. Reading in a
  loop until EOF also works, but do not print anything extra.
- Do not build a lookup table "for speed". Any table indexed by `y` is
  `10⁹` entries.

---

## 8. Interview angle

- The probe is **"why XOR?"**. Answer in two moves: mex over
  row-prefix and column-prefix *is* the Grundy definition, and moving
  left/up in a grid *is* two-pile Nim. Then give the two-step proof —
  availability by injectivity, and reachability by flipping the top
  differing bit.
- The natural follow-up is **three dimensions**: a cube where a cell is
  blocked along all three axes. Same argument, and the answer is
  `(x−1) XOR (y−1) XOR (z−1)` — three-pile Nim.
- A harsher follow-up: *"what if a move may take from at most two piles
  at once?"* That is Moore's Nim, and the XOR closed form dies; you
  need digit-sums mod 3. Knowing where the pattern stops is worth more
  than knowing the pattern.
- Transfers to the LeetCode bit-manipulation family — Single Number
  (136), Missing Number (268), Nim Game (292) — and to the general
  habit of printing a small table before writing any code.
