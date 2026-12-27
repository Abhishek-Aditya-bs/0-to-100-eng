# 06. Number Spiral

> **CSES 1071** · [Task page](https://cses.fi/problemset/task/1071)
> **Difficulty** ★★☆☆☆ · **Pattern** Closed form from layer index
> **LeetCode cousin** Spiral Matrix (LC 54) in shape only — there you
> walk the spiral, here you must not
> **Harness** FastIO required

---

## 1. The problem

An infinite grid is filled in a spiral whose upper-left cell is `1`.
Given a cell `(y, x)` — row `y`, column `x` — print the number written
in it. There are `t` independent queries.

**Input.** First line: `t`. Then `t` lines, each with `y` and `x`.

**Output.** For each query, the number in row `y`, column `x`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 10⁵` |
| `y`, `x` | `1 ≤ y, x ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input        Output
3            8
2 3          1
1 1          15
4 2
```

Row 2, column 3 holds `8`; the corner cell holds `1`; row 4, column 2
holds `15`. The grid below shows why.

---

## 2. What is really being asked

**You can never touch the grid.** With `y, x ≤ 10⁹` the answer can be
near `10¹⁸`, so anything that walks, fills or even counts cells one at
a time is dead before you write it. Combined with `t ≤ 10⁵`, the
statement is asking for `O(1)` per query — a closed form.

**The spiral is built from nested L-shaped hooks.** Every cell belongs
to the hook `k = max(y, x)`: row `k` from column `1` to `k`, plus
column `k` from row `1` to `k`. Hook `k` has `2k − 1` cells, and the
hooks are filled in order, so hook `k` contains exactly the values
`(k−1)² + 1 … k²`.

**Everything else is which end the hook starts from.** Odd hooks run
bottom-left to top-right, even hooks the other way. So the whole
problem is: find `k`, find the anchor, add a signed offset.

---

## 3. Brute force

**The honest first idea.** Simulate: start at `(1,1)` with value `1`,
follow the spiral path, stop at the queried cell.

**Cost.** Time `O(k²)` per query with `k = max(y, x)`, space `O(1)` if
you only track the walker — `O(k²)` if you materialise the grid:

```
k    = 10⁹
k²   = 10¹⁸ cells to walk, per query
t    = 10⁵ queries  ⇒  10²³ steps
Java ≈ 10⁸ ops/s    ⇒  ~10¹⁵ s  ≈ 30 million years
```

**Read it as:** reaching the cell costs the square of the coordinate,
so one query alone needs a billion billion steps — no amount of
constant-factor tuning rescues this shape.

- `k` — the hook index `max(y, x)`, derived in section 4

**The half-clever version is still dead.** Jumping hook to hook,
`2k − 1` cells at a time, drops the cost to `O(k)` per query — still
`10⁹` steps *each*. Going from `O(k²)` to `O(k)` feels like progress
and changes nothing: the fix has to be `O(1)`.

---

## 4. Optimal approach

Here is the corner of the grid, with the hooks marked:

```
         x=1   x=2   x=3   x=4   x=5
  y=1 │   1     2     9    10    25
  y=2 │   4     3     8    11    24
  y=3 │   5     6     7    12    23
  y=4 │  16    15    14    13    22
  y=5 │  17    18    19    20    21

  hook k = max(y, x):  row k (cols 1..k) + col k (rows 1..k)
  hook 1 = {1}         hook 2 = {2,3,4}      hook 3 = {5..9}
```

**Step 1 — which hook.** `k = max(y, x)`. Hook `k` has `2k − 1` cells,
and hooks `1 … k` together hold

```
Σ (2j − 1) for j = 1..k  =  2·(k(k+1)/2) − k  =  k²
```

**Read it as:** the odd numbers `1, 3, 5, …, 2k−1` sum to exactly `k²`,
so the first `k` hooks fill the top-left `k × k` square — hook `k`
therefore holds the values `(k−1)² + 1` through `k²`.

- `Σ` — sum over the hooks `j = 1 … k`
- `k(k+1)/2` — the Gauss sum from file 02

**Step 2 — which direction.** Hook `3` starts at `(3,1) = 5`, runs
right to the diagonal `(3,3) = 7`, then turns up to `(1,3) = 9`. Hook
`4` starts at `(1,4) = 10`, runs down to `(4,4) = 13`, then turns left
to `(4,1) = 16`. Odd hooks start on the bottom row, even hooks on the
right column — that flip is what makes the spiral a spiral.

**Step 3 — the offset.** With `s = (k−1)²`, the largest value below
this hook:

```
k odd :  on row k    (y = k):  v = s + x
         on col k    (x = k):  v = k² − y + 1
k even:  on col k    (x = k):  v = s + y
         on row k    (y = k):  v = k² − x + 1
```

**Read it as:** you start counting at the hook's first cell and walk
toward the diagonal, so on the starting arm the offset is added and on
the finishing arm it is subtracted from the hook's last value `k²`.

- the diagonal cell `(k,k)` is covered by both lines, and they agree:
  both give `k² − k + 1`

**Trace the samples.**

| Query | `k` | Parity | Arm | Value |
|---|---|---|---|---|
| `(2,3)` | 3 | odd | `x = k` | `9 − 2 + 1 = 8` |
| `(1,1)` | 1 | odd | `y = k` | `0 + 1 = 1` |
| `(4,2)` | 4 | even | `y = k` | `16 − 2 + 1 = 15` |

**Invariant.** Every cell lies on exactly one hook, and its value is
that hook's anchor plus a signed distance along one arm — so the four
cases are exhaustive, with nothing left over.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        while (t-- > 0) {
            long y = io.nextInt();
            long x = io.nextInt();
            long k = Math.max(y, x);     // hook index
            long v;
            if ((k & 1) == 1) {          // odd hook: starts on row k
                v = (x == k) ? k * k - y + 1
                             : (k - 1) * (k - 1) + x;
            } else {                     // even hook: starts on col k
                v = (y == k) ? k * k - x + 1
                             : (k - 1) * (k - 1) + y;
            }
            io.println(v);
        }
        io.flush();                      // nothing prints without it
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

---

## 6. Complexity

`k = max(y, x)`, up to `10⁹`; `t` up to `10⁵`.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Walk the spiral | `O(t · k²)` | `O(1)` | TLE by ~10¹⁵ |
| Hook by hook | `O(t · k)` | `O(1)` | TLE (~10¹⁴ steps) |
| Closed form | `O(t)` | `O(1)` | **Accepted**, ~30 ms |

---

## 7. Gotchas

- **`long` everywhere in the formula.** `k² = 10¹⁸` fits in a `long`
  (max `9.2·10¹⁸`) and overflows an `int` by a factor of `4·10⁸`.
  Reading `y` and `x` into `int` is fine; squaring them in `int` is
  not. Declare `k` as `long` before you ever multiply.
- **`(y, x)` is row then column.** The spiral is not symmetric across
  the diagonal, so swapping them returns the mirrored cell's value —
  and still passes the `(1,1)` sample line by luck.
- **The parity is of the hook `k`, not of `y` or `x`.** A common bug
  is branching on `y % 2`, which is right only when `y ≥ x`.
- **`t = 10⁵` lines of output.** One `StringBuilder`, one flush;
  `println` per query is toolkit trap 2 and `Scanner` on `2·10⁵`
  tokens is trap 1. Both cost you the whole second.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you decompose the shape
  before coding. "Which layer, where does it start, which way does it
  run" is the standard attack on every spiral and diagonal-traversal
  indexing question, and it is reusable in a way a memorised formula
  is not.
- **The follow-up they ask next.** "Invert it: given `v`, return
  `(y, x)`." Take `k = ⌈√v⌉` to identify the hook, then undo the
  offset on the correct arm. Running the map backwards proves you
  understood it rather than fitted it.
- **Where the pattern transfers.** LC 54 and LC 59 walk spirals for
  real; LC 885 (Spiral Matrix III) is the closest to this one. The
  transferable habit is the closed form: when coordinates reach `10⁹`,
  stop simulating and start indexing.
