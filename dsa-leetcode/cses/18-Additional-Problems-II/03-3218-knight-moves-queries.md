# 03. Knight Moves Queries

> **CSES 3218** · [Task page](https://cses.fi/problemset/task/3218)
> **Difficulty** ★★★★☆ · **Pattern** Closed-form knight distance + corner cases
> **LeetCode cousin** Minimum Knight Moves (1197)
> **Harness** FastIO required

## 1. The problem

A knight stands on an infinite chessboard whose rows and columns are
1-indexed — so the board has a **top-left corner** at `(1,1)` and
extends forever down and to the right. For each query position `(x,y)`,
print the minimum number of knight moves needed to reach `(1,1)`.

**Input.** First line `n`, the number of queries. Then `n` lines, each
with two integers `x y`.

**Output.** For each query, one integer: the minimum move count.

| Quantity | Range |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `x`, `y` | `1 ≤ x, y ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input        Output
4            0
1 1          1
2 3          3
4 1          669
42 1337
```

`(2,3)` is one knight move from `(1,1)`. `(4,1)` needs three: the
knight has to leave the top row and come back, because `(1,1) → (4,1)`
is a pure three-square slide and no knight move is horizontal.

## 2. What is really being asked

**Only the offset matters.** Shift so the corner is the origin:
`a = x − 1`, `b = y − 1`. The question is the knight distance from
`(0,0)` to `(a,b)` on the quarter-plane `a, b ≥ 0`.

**BFS is the definition, not the algorithm.** With `a, b ≤ 10⁹` the
board is `10¹⁸` squares; no search touches it. What saves you is that
knight distance on an unbounded board is **eventually linear**: far
from the origin the knight just repeats two move types, and the answer
is a simple function of `a` and `b` with a small periodic correction.

**Two regimes, one boundary.** Set `a ≥ b` after a swap and let
`d = a − b`.

- If `b > d` (the target is near the main diagonal, `2b > a`), the
  knight makes progress on both axes at once using `(2,1)` and `(1,2)`.
  Each such move adds `3` to `a + b`, so the cost is about `(a+b)/3`.
- If `b ≤ d` (the target is flat, `a ≥ 2b`), the knight must throw away
  vertical progress, pairing `(2,1)` with `(2,-1)`. Each pair advances
  `a` by `4` in two moves, so the cost is about `a/2`.

**And the corner bites.** Because the board *has* a corner, three
offsets near it cost more than the infinite-plane formula says: the
cheap detour would need a negative row or column. Those three are
hard-coded.

## 3. Brute force

BFS from `(1,1)` over the board, answering each query by lookup.

**Cost.** Time `O(x·y)` per distinct region reached, space the same.

```
x = y = 10⁹  ⇒  x · y = 10¹⁸ squares
Java does ~10⁸ simple ops/s  ⇒  ~3·10² years  ⇒  TLE
memory: 10¹⁸ ints = 4·10⁹ GB  ⇒  MLE long before that
```

**Read it as:** BFS is not slow here, it is impossible — the state
space does not fit in the universe, let alone 512 MB.

The half-measure — BFS a `K × K` window and fall back to a formula
outside — is worse than useless: you still need the formula, and now
you also need to know how big `K` must be. Derive the formula and use
BFS only **offline, on your own machine, to validate it.** That is
exactly how this file was checked: a `201 × 201` quarter-plane BFS
against the closed form, zero mismatches.

## 4. Optimal approach

Here is the true distance table for offsets `0..7` (row = `a`, column
= `b`). Stare at it before reading the formula — every claim below is
visible in it.

```
  b:  0  1  2  3  4  5  6  7
a=0   0  3  2  3  2  3  4  5
a=1   3  4  1  2  3  4  3  4
a=2   2  1  4  3  2  3  4  5
a=3   3  2  3  2  3  4  3  4
a=4   2  3  2  3  4  3  4  5
a=5   3  4  3  4  3  4  5  4
a=6   4  3  4  3  4  5  4  5
a=7   5  4  5  4  5  4  5  6
```

Three entries are anomalies against the smooth pattern: `(0,1) = 3`,
`(1,1) = 4`, `(2,2) = 4`. Everything else obeys the two regimes.

```
      b
      ↑
      │  near-diagonal regime          b > d
      │  cost ≈ (a+b)/3                (2b > a)
      │      ╱
      │    ╱   ← boundary b = d, i.e. a = 2b
      │  ╱
      │╱        flat regime            b ≤ d
      └──────────────────────────→ a   cost ≈ a/2
```

**The steps.**

1. `a = x − 1`, `b = y − 1`; swap so `a ≥ b`.
2. Handle the three corner anomalies: `(1,0) → 3`, `(1,1) → 4`,
   `(2,2) → 4`.
3. Let `d = a − b`.
4. If `b > d`, answer `d − 2·⌊(d − b)/3⌋`.
5. Otherwise, answer `d − 2·⌊(d − b)/4⌋`.

```
b > d :  moves = d + 2·⌈(b − d)/3⌉
b ≤ d :  moves = d − 2·⌊(d − b)/4⌋
```

**Read it as:** `d` is the free part of the trip — the excess of `a`
over `b`, coverable by `(1,0)`-flavoured pairs. The second term is the
correction for the leftover, rounded to the nearest reachable parity.

- `d = a − b` — the imbalance between the two axes
- `⌈ ⌉`, `⌊ ⌋` — ceiling and floor of an integer division
- the `3` and the `4` are the per-move gains of the two regimes:
  `(1,2) + (2,1)` advances `a+b` by `3`; `(2,1) + (2,-1)` advances `a`
  by `4` over two moves

**Why floor, not truncation.** In the `b > d` branch `d − b` is
negative, and Java's `/` rounds toward zero. `(-1)/3` is `0` in Java
but `⌊-1/3⌋ = -1`. Use `Math.floorDiv`, or the formula is wrong for
every near-diagonal query — including `(3,3)`, whose answer is `2`.

**Invariant.** Both branches return a value with the right parity: a
knight flips square colour every move, so the answer is congruent to
`a + b` modulo 2, and both expressions preserve that.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = (int) io.nextLong();
        while (n-- > 0) {
            long a = io.nextLong() - 1;
            long b = io.nextLong() - 1;
            io.println(moves(a, b));
        }
        io.flush();
    }

    static long moves(long a, long b) {
        if (a < b) { long t = a; a = b; b = t; }  // a >= b
        if (a == 1 && b == 0) return 3;           // corner traps:
        if (a == 1 && b == 1) return 4;           // the cheap detour
        if (a == 2 && b == 2) return 4;           // leaves the board
        long d = a - b;
        if (b > d) {
            // d - b < 0 here: floorDiv, not '/'
            return d - 2 * Math.floorDiv(d - b, 3);
        }
        return d - 2 * ((d - b) / 4);
    }

    // ---------- reusable harness ----------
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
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

## 6. Complexity

| Approach | Time | Space | Verdict at max x |
|---|---|---|---|
| BFS over the board | `O(x·y)` | `O(x·y)` | `10¹⁸` — TLE + MLE |
| BFS a `K×K` window | `O(K²+n)` | `O(K²)` | wrong outside window |
| Closed form | `O(n)` | `O(1)` | `10⁵` ops — AC |

With `n = 10⁵` output lines, the `StringBuilder` in the harness matters
more than the arithmetic does. A `System.out.println` per query is the
realistic way to TLE this problem.

## 7. Gotchas

- **The board has a corner, so `(1,1) → (2,2)` costs 4, not 2.** On a
  fully infinite plane (LeetCode 1197) the knight can dip to row 0 and
  the answer is 2. Here row 0 does not exist. Three offsets are
  affected: `(1,0)`, `(1,1)`, `(2,2)`. Miss them and the sample still
  passes — none of the four sample queries touches them.
- **`Math.floorDiv`, not `/`.** Java truncates toward zero, so
  `(d - b) / 3` with `d < b` silently drops the correction and returns
  a too-small answer on every near-diagonal query.
- **Swap first, branch second.** The formula assumes `a ≥ b`. Applying
  it to `(1, 5)` without swapping gives a negative `d` and nonsense.
- **`x, y ≤ 10⁹` fits in an `int`**, but the intermediate
  `d - 2·⌊…⌋` and the answer are cleaner as `long` and cost nothing.
  The answer itself is at most about `5·10⁸`.
- **`n = 10⁵` lines of output demands one flush.** This is the FastIO
  harness from `00-Java-Toolkit.md` verbatim, minus the unused methods.

## 8. Interview angle

- Nobody expects you to *recall* this formula. They expect you to
  **derive the two regimes**: "near the diagonal I use `(1,2)` and
  `(2,1)`, which cost `(a+b)/3`; far out I pair `(2,1)` with `(2,-1)`,
  which costs `a/2`." Saying that, then admitting "the residues need a
  small correction I would check with a BFS", is a strong answer.
- The follow-up is always the corner: "does the boundary change
  anything?" The right move is to **BFS a small window and diff it
  against your formula** — which is a genuinely useful habit, not a
  trick. Three cells differ; name them.
- The other follow-up is the query count: `10⁵` queries means `O(1)`
  per query, which is what forces the closed form rather than a
  memoised BFS.
- Transfers to LeetCode 1197 *Minimum Knight Moves* — same derivation,
  one fewer exception because that board really is infinite in all
  directions.
