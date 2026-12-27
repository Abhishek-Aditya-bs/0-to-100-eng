# 06. Grid Paths I

> **CSES 1638** · [Task page](https://cses.fi/problemset/task/1638)
> **Difficulty** ★★☆☆☆ · **Pattern** 2-D grid path counting
> **LeetCode cousin** Unique Paths II (LC 63) — the same DP with
> obstacles, without the modulus
> **Harness** BufferedReader is fine

---

## 1. The problem

An `n × n` grid is given as `n` rows of `n` characters: `.` is a free
square and `*` is a trap. Starting in the upper-left corner, count the
paths to the lower-right corner that move only **right** or **down**
and never step on a trap. Print the count modulo `10⁹ + 7`.

**Input.** Line 1: `n`. Next `n` lines: the grid.

**Output.** One integer: the number of paths, mod `10⁹ + 7`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` (grid side) | `1 ≤ n ≤ 1000` |
| Grid characters | `.` free, `*` trap |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
4
....
.*..
...*
*...

Output
3
```

Three routes survive. The trap at row 1 column 1 blocks the whole
"hug the diagonal" family, the trap at row 2 column 3 blocks the
right edge, and the trap at row 3 column 0 blocks the left edge — so
every survivor threads the middle.

---

## 2. What is really being asked

**This is Pascal's triangle with holes punched in it.** On an empty
grid the answer is the binomial coefficient `C(2n-2, n-1)`: every path
is a choice of which `n-1` of the `2n-2` moves are "down". Traps break
that closed form, and the DP is what replaces it.

**The move set is what makes a DP legal.** You may only go right or
down, so a path can never return to a square it has left. The grid is
therefore a DAG, and the natural row-major sweep is a topological
order — every cell's two predecessors sit above it and to its left,
already computed.

**Each cell is reached from exactly two places.** `(i,j)` is entered
by a down-move from `(i-1,j)` or a right-move from `(i,j-1)`, never
both at once for the same path. Two sources, disjoint, exhaustive —
the licence to add, again. A trap is a cell that contributes zero to
everything downstream.

---

## 3. Brute force

**The honest first idea.** Depth-first search from `(0,0)`, at each
step try right then down, count the arrivals at `(n-1, n-1)`.
Perfectly correct, and it enumerates one path per unit of work.

**Cost.** Time `O(C(2n-2, n-1))`, space `O(n)` stack.

```
n = 4    ⇒ C(6,3)      = 20 paths          (instant)
n = 10   ⇒ C(18,9)     = 48 620            (instant)
n = 20   ⇒ C(38,19)    ≈ 3.5 × 10¹⁰        ≈ 350 s
n = 1000 ⇒ C(1998,999) ≈ 10^600
Java ≈ 10⁸ ops/s ⇒ dead by n = 20
```

**Read it as:** the number of monotone lattice paths is the central
binomial coefficient, which roughly quadruples for every extra row.
Enumeration is hopeless before the grid is even 5% of full size.

- `C(a,b)` — "a choose b", the count of ways to pick `b` items from
  `a` without regard to order
- again the modulus in the output spec is the giveaway: the true count
  has 600 digits

**The saving structure.** Every path reaching `(i,j)` is
interchangeable from there on — only the cell matters, not the
history. With just `n² = 10⁶` cells, memoising on the cell turns the
exponent into a product. (Four-directional moves would break this:
counting paths in a general graph is `#P`-hard.)

---

## 4. Optimal approach

**The DP, stated precisely.**

```
state      dp[i][j] = number of trap-free right/down
                      paths from (0,0) to (i,j), mod 1e9+7
transition dp[i][j] = 0                     if (i,j) is '*'
                    = dp[i-1][j] + dp[i][j-1]  otherwise
                      (out-of-grid terms read as 0)
base       dp[0][0] = 1 if (0,0) is '.', else 0
answer     dp[n-1][n-1]
order      row-major: i ascending, j ascending
```

**Read it as:** a path arriving at a free cell arrived from above or
from the left, so add those two counts; a trap kills every path
through it, so its cell is zero.

- treating off-grid neighbours as `0` removes every special case for
  row 0 and column 0 — no separate prefix-fill loop is needed
- if `(0,0)` or `(n-1,n-1)` is a trap the answer is `0`, and the rule
  above already produces that with no extra code

**The two in-arrows:**

```
              dp[i-1][j]
                  │  (move down)
                  ▼
 dp[i][j-1] ───▶ dp[i][j]
        (move right)

 dp[i][j] = dp[i-1][j] + dp[i][j-1]     if '.'
 dp[i][j] = 0                           if '*'
```

**The table for the sample** (`■` marks a trap):

```
        j=0   j=1   j=2   j=3
      ┌─────┬─────┬─────┬─────┐
 i=0  │  1  │  1  │  1  │  1  │
      ├─────┼─────┼─────┼─────┤
 i=1  │  1  │  ■  │  1  │  2  │
      ├─────┼─────┼─────┼─────┤
 i=2  │  1  │  1  │  2  │  ■  │
      ├─────┼─────┼─────┼─────┤
 i=3  │  ■  │  1  │  3  │  3  │ ◀ answer = 3
      └─────┴─────┴─────┴─────┘
```

**Read it as:** row 0 is all 1s because there is exactly one way to
walk along the top edge. `dp[1][2] = 1` rather than 2 because its left
neighbour is the trap. The final cell inherits only from its left,
since the cell above it is a trap: `0 + 3 = 3`.

**The `O(n)` memory version.** The recurrence reads only the current
row and the one above it, so a single `int[n]` suffices if you update
left to right. At the moment you touch `dp[j]` it still holds row
`i-1`'s value ("above") while `dp[j-1]` already holds row `i`'s value
("left") — exactly the two terms you need.

**The steps.**

1. Read `n`, allocate `int[] dp = new int[n]`.
2. For each row: read the line, then for `j = 0 … n-1` set `dp[j] = 0`
   on a trap; else add `dp[j-1]` into `dp[j]` when `j > 0`; seed
   `dp[0] = 1` at the very first free cell `(0,0)`.
3. Print `dp[n-1]`.

**Invariant.** After finishing row `i`, `dp[j]` holds the number of
trap-free paths from `(0,0)` to `(i,j)`, for every `j`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());

        int[] dp = new int[n];       // one rolling row

        for (int i = 0; i < n; i++) {
            String row = br.readLine();
            for (int j = 0; j < n; j++) {
                if (row.charAt(j) == '*') {
                    dp[j] = 0;       // trap kills every path
                } else if (i == 0 && j == 0) {
                    dp[0] = 1;       // start cell, free
                } else if (j > 0) {
                    // dp[j] is "above", dp[j-1] is "left"
                    int v = dp[j] + dp[j - 1];
                    dp[j] = v >= MOD ? v - MOD : v;
                }
                // j == 0, i > 0: dp[0] already = above
            }
        }

        System.out.println(dp[n - 1]);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Path enumeration | `O(C(2n-2,n-1))` | `O(n)` | **TLE** past `n ≈ 18` |
| 2-D table | `O(n²)` | `O(n²)` | Accepted, 4 MB |
| Rolling row | `O(n²)` | `O(n)` | **Accepted**, 4 kB |

---

## 7. Gotchas

- **Do not pre-fill row 0 and column 0 with 1s.** That is the classic
  obstacle-free shortcut and it is wrong here: the first trap in row 0
  must zero out *every* cell to its right. Let the recurrence do it,
  with off-grid neighbours read as 0.
- **The start square can be a trap.** Then the answer is `0`. The
  `'*'` branch must be checked *before* the `dp[0][0] = 1` seed, or
  you count phantom paths.
- **Modulus, not raw addition.** `C(1998,999)` has 600 digits; an
  `int` wraps and so does a `long`. Reduce at every cell.
- **The conditional subtract is safe.** `dp[j] + dp[j-1]` is at most
  `2·(MOD-1) ≈ 2.0·10⁹`, just under `Integer.MAX_VALUE`. It beats `%`
  and is the standard CP idiom.
- **Read rows with `readLine`** — the grid has no separators, so
  `charAt(j)` is the right access; never index past `n-1`, which also
  sidesteps a stray `\r`. And `n = 1` is legal: `.` prints `1`, `*`
  prints `0`.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you notice that the
  right/down restriction is what makes counting tractable at all, and
  whether you handle the obstacle edge cases without a pile of `if`s.
  "Off-grid reads as zero" is the clean formulation.
- **The follow-up they ask next.** "Reduce the memory." One rolling
  row, updated left to right, is `O(n)` — and being able to say
  *which* value is stale at the moment you read it (the cell itself is
  still the row above) is the part people fumble.
- **The counting follow-up.** "No traps — closed form?"
  `C(2n-2, n-1)` mod `10⁹ + 7`, via factorials and a Fermat inverse
  (toolkit §6). Spotting that a DP is really a binomial is a level-up.
- **Where the pattern transfers.** Unique Paths II (LC 63) is this
  exact problem; Minimum Path Sum (LC 64) swaps `+` for `min`; Dungeon
  Game (LC 174) reverses the sweep direction. One grid template, three
  aggregations.
