# 15. Coin Arrangement

> **CSES 2180** · [Task page](https://cses.fi/problemset/task/2180)
> **Difficulty** ★★★★☆ · **Pattern** Prefix-balance sweep with a greedy vertical match
> **LeetCode cousin** Super Washing Machines (517) — the one-row cousin
> **Harness** FastIO required

## 1. The problem

A `2 × n` grid holds exactly `2n` coins, spread over the cells in any
way at all (a cell may hold zero coins or many). One **move** takes one
coin and slides it to an orthogonally adjacent cell. Find the minimum
number of moves that leaves **exactly one coin in every cell**.

**Input.** First line `n`. Then two lines of `n` integers: the coin
count of every cell, row by row.

**Output.** One integer: the minimum number of moves.

| Symbol | Meaning | Range |
|---|---|---|
| `n` | grid width | `1 ≤ n ≤ 10⁵` |
| total coins | guaranteed | exactly `2n` |

**Example**

```
Input             Output
4                 5
0 1 0 1
2 0 1 3
```

The empty cells are `(0,0)`, `(0,2)` and `(1,1)`; the spares are one
at `(1,0)` and two at `(1,3)`. Send `(1,0) → (0,0)` for 1 move, and
`(1,3) → (1,1)` and `(1,3) → (0,2)` for 2 moves each: `1 + 2 + 2 = 5`.

## 2. What is really being asked

**Strip the story: this is a min-cost transportation problem.** Give
every cell a *balance* = (coins it has) − 1. Cells with a positive
balance are sources, cells with a negative balance are sinks, and the
cost of shipping one coin from cell `p` to cell `q` is the grid
distance `|Δrow| + |Δcol|`. Minimum moves = minimum-cost matching of
surplus units to deficit units.

**Why that does not need a flow solver.** In a `2 × n` grid, look at
any vertical cut between column `i` and column `i + 1`. Everything on
the left of the cut has a fixed total imbalance, and the *only* way to
fix it is to push that many coins across the cut. So the horizontal
traffic across each cut has a hard lower bound you can compute from a
prefix sum. The single degree of freedom left is **how much you move
vertically, and where**.

**So the whole problem is one decision per column:** should a surplus
in row 0 travel sideways, or drop into a deficit in row 1 right here?
Drop it. A vertical move costs 1 and cancels two units of horizontal
traffic that would otherwise each cost at least 1. That greedy, run as
a left-to-right sweep carrying two running balances, is the solution.

## 3. Brute force

**The honest first idea.** Expand the grid into a list of surplus units
and a list of deficit units and try every matching between them.

**Cost.** Time `O(m!)` where `m` is the number of surplus units, space
`O(m)`.

```
n = 10⁵  ⇒  m can be close to 2·10⁵
m! for m = 20 already exceeds 2·10¹⁸
Java does ~10⁸ simple ops/s  ⇒  hopeless past m ≈ 11
```

**The respectable brute force** is min-cost max-flow: source → every
surplus cell with its capacity, every cell → its neighbours with cost
1 and infinite capacity, every deficit cell → sink. That is `O(V·E·f)`
with `f` up to `2·10⁵` and `V = 2n`, so roughly `10¹⁵` — still far
past the 1.00 s budget, and 200 lines of code you do not need.

## 4. Optimal approach

Let `s[r][i] = grid[r][i] - 1` be the local balance. Sweep columns left
to right carrying `c0`, `c1` — the coins that row 0 and row 1 owe to
the right of the previous cut (negative = they are owed coins).

```
 col:        0        1        2        3
 row 0:      0        1        0        1
 row 1:      2        0        1        3

 x = c0+s0  -1        0       -1       -1
 y = c1+s1  +1       -1       -1       +1
 signs      x<0,y>0   same     same    x<0,y>0
 vertical   move 1 up   -        -      move 1 up    → 2
 carry out  (0, 0)   (0,-1)  (-1,-1)   (0, 0)
 horizontal    0     0+1=1    1+1=2       0          → 3

 total = 2 vertical + 3 horizontal = 5
```

**Read it as:** at each column combine the carry with the local
balance; if the two rows disagree in sign, cancel as much as you can
vertically; whatever survives is carried right at one move per coin.

- `x`, `y` — net coins row 0 / row 1 must still dispose of at column `i`
- a positive value is a surplus, a negative one a deficit

### Why the greedy is right

Let `A_i` and `B_i` be the prefix sums of `s[0][·]` and `s[1][·]`, and
let `V_i` be the **net number of coins moved downward inside columns
`0..i`** — the only real decision variable. Then the coins crossing cut
`i` are `A_i − V_i` in row 0 and `B_i + V_i` in row 1, so

```
cost(V) = Σ |V_i − V_{i−1}|  +  Σ ( |A_i − V_i| + |B_i + V_i| )
            vertical moves          horizontal moves at cut i
```

**Read it as:** vertical cost is the total variation of `V`, horizontal
cost is what the two rows still have to push sideways.

- `Σ` — sum over all columns `i`, with `V₋₁ = 0`

Two observations finish it.

1. `|A_i − V_i| + |B_i + V_i| ≥ |A_i + B_i|`, with equality exactly
   when `V_i` lies in the interval `I_i` with endpoints `A_i` and
   `−B_i`. Moving `V_i` one unit toward `I_i` cuts the horizontal term
   by **2** and raises the two neighbouring vertical terms by at most
   **2**, so some optimum keeps every `V_i` inside `I_i`.
2. Restricted to `V_i ∈ I_i`, the objective is just "minimise total
   variation inside a tube", and the clamp `V_i = clamp(V_{i−1}, I_i)`
   is optimal: the clamp always lands *between* `V_{i−1}` and any
   feasible `V_i`, so `|V_i − V_{i−1}| ≥ |G_i − V_{i−1}| + |V_i − G_i|`
   and an induction on `i` shows the greedy prefix is never behind.

**And the clamp is exactly the code.** `x > 0, y < 0` means
`V_{i−1}` sits below `I_i`, so clamp up; `x < 0, y > 0` means it sits
above, so clamp down; anything else means it is already inside and no
vertical move happens.

**Invariant.** After column `i`, `c0 + c1 = A_i + B_i` and at most one
of `c0`, `c1` is non-zero — so the horizontal cost paid at that cut is
exactly the unavoidable `|A_i + B_i|`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] r0 = new int[n], r1 = new int[n];
        for (int i = 0; i < n; i++) r0[i] = io.nextInt();
        for (int i = 0; i < n; i++) r1[i] = io.nextInt();

        long cost = 0, c0 = 0, c1 = 0;     // carries into column i
        for (int i = 0; i < n; i++) {
            long x = c0 + r0[i] - 1;       // row 0 balance here
            long y = c1 + r1[i] - 1;       // row 1 balance here
            if (x > 0 && y < 0) {          // ship down
                long t = Math.min(x, -y);
                cost += t; x -= t; y += t;
            } else if (x < 0 && y > 0) {   // ship up
                long t = Math.min(-x, y);
                cost += t; x += t; y -= t;
            }
            cost += Math.abs(x) + Math.abs(y);   // ship right
            c0 = x; c1 = y;
        }
        io.println(cost);
        io.flush();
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

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁵ |
|---|---|---|---|
| Try every matching | `O(m!)` | `O(m)` | dead past `m ≈ 11` |
| Min-cost max-flow | `O(V·E·f)` ≈ `10¹⁵` | `O(n)` | TLE, and overkill |
| Prefix-balance sweep | `O(n)` | `O(n)` | ~15 ms, AC |

## 7. Gotchas

- **The answer needs `long`.** A single coin can travel `n − 1 ≈ 10⁵`
  columns and there can be `~2·10⁵` coins in flight, so the total
  reaches `~2·10¹⁰` — ten times past `int` (toolkit §4.1).
- **Carries are signed.** `c0` and `c1` can be negative (a row owes
  coins to the left) and both can be negative at once. Storing them
  unsigned, or clamping them at zero, silently loses moves.
- **Only cancel when the signs differ.** If both rows have a surplus,
  a vertical move just shuffles the problem and costs a move for
  nothing. The `else if` matters.
- **Read row 1 fully before sweeping.** The input gives all of row 0
  then all of row 1, not column by column — a common misread that
  produces a plausible but wrong answer.
- **`n = 1` is legal.** Then both cells must end with one coin, the
  grid is a single column, and the answer is purely vertical.
- **No `-1` case.** The total is guaranteed to be `2n`, so a solution
  always exists; do not add a feasibility branch.

## 8. Interview angle

- The move that impresses is **naming the object**: "this is min-cost
  transportation, and on a `2 × n` grid the cuts are one-dimensional,
  so I can sweep instead of running flow." Say that before writing any
  code.
- The expected follow-up is **"what about a `k × n` grid?"** The sweep
  generalises to `k` running balances per column, but choosing the
  vertical moves inside a column stops being a single greedy match —
  it becomes a small transportation problem per column, and for large
  `k` you really do want min-cost flow.
- Second follow-up: **"what if moves are counted in parallel rounds
  instead of total?"** That is exactly LeetCode 517, Super Washing
  Machines, and the answer switches from a sum to a max.
- The transferable pattern is the **prefix-balance sweep**: whenever
  the cost of an item is its travel distance on a line, the answer is
  `Σ |prefix imbalance|` — the same identity behind "minimum moves to
  equalise an array" and the classic candy-passing problem.
