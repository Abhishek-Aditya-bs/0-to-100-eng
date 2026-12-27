# 12. Rectangle Cutting

> **CSES 1744** · [Task page](https://cses.fi/problemset/task/1744)
> **Difficulty** ★★★☆☆ · **Pattern** 2D interval DP over guillotine cuts
> **LeetCode cousin** Tiling a Rectangle with the Fewest Squares — LC 1240
> **Harness** BufferedReader is fine

## 1. The problem

You have an `a × b` rectangle and you want to cut it into squares.
One **move** takes any current rectangle and splits it into two
rectangles along a straight line, with all side lengths staying
integers. Find the minimum number of moves.

**Input.** The only input line has two integers `a` and `b`.

**Output.** One integer: the minimum number of moves.

| Quantity | Bound |
|---|---|
| `a` | `1 ≤ a ≤ 500` |
| `b` | `1 ≤ b ≤ 500` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3 5

Output:
3
```

Cut off a `3×3`, leaving `3×2`; cut that into `2×2` and `1×2`; cut the
`1×2` into two `1×1`. Three moves, four squares — and no two-move
sequence can finish a `3×5`.

## 2. What is really being asked

**Moves and squares are the same number, offset by one.** Every move
turns one piece into two, so the piece count rises by exactly 1. If
the final dissection has `S` squares, you made `S − 1` moves.
Minimising moves = minimising squares.

**The cut is a guillotine cut** — edge to edge, inside one piece. That
is a real restriction: the famous 6-square dissection of `11 × 13` is
not reachable this way, so general "minimum number of squares" results
do not apply. It is also what makes the DP clean.

**Why a DP at all.** After the first cut the two halves are completely
independent — no later cut can span both. Independence plus "a piece
is described by its two sides only" gives `500 × 500` states.

**So this is interval DP in two dimensions** — the same shape as
matrix-chain multiplication or optimal BST, with the split point
ranging over *two* axes instead of one.

## 3. Brute force

**The honest first idea** is a greedy: repeatedly slice off the
largest square that fits. On `3 × 5` it gives `3 × 3`, then `2 × 2`,
then two `1 × 1` — three moves, which is optimal, so the greedy looks
right.

**It is wrong, and the smallest witness is `5 × 6`:**

```
greedy      5×6 → 5×5 + 1×5 → then four cuts on the 1×5
            total 5 moves  (6 squares)

optimal     5×6 → 2×6 + 3×6            (1 move)
            3×6 → 3×3 + 3×3            (1 move)
            2×6 → 2×2 + 2×2 + 2×2      (2 moves)
            total 4 moves  (5 squares)
```

The optimal first cut makes **neither** piece a square. Greedy cannot
see that, and no local rule can.

**The exhaustive version.** Recurse over every cut, no memo:

```
f(i, j) = 0 if i == j
        = 1 + min over k of  f(k, j) + f(i-k, j)     horizontal
                             f(i, k) + f(i, j-k)     vertical
```

**Cost.** Every call fans out `a + b` ways to a depth of `a + b`.

```
a = b = 500  ⇒  branching ~10³, depth ~10³
Java does ~10⁸ simple ops/s  ⇒  hopeless; a = b = 12 already
                                takes seconds  ⇒  TLE
```

**The repair:** `f` depends only on `(i, j)` and there are `250 000`
such pairs, so memoising collapses the tree into a table.

## 4. Optimal approach

**One cut, two independent halves.** Every move is one of two kinds:

```
  horizontal cut at k          vertical cut at k
  ┌───────────────┐            ┌──────┬────────┐
  │     k × j     │            │      │        │
  ├───────────────┤            │ i×k  │ i×(j-k)│
  │   (i-k) × j   │            │      │        │
  └───────────────┘            └──────┴────────┘
   cost 1 + f(k,j)              cost 1 + f(i,k)
            + f(i-k,j)                 + f(i,j-k)
```

**The sample, cut by cut** (`3` tall, `5` wide):

```
 ┌─────────────┐      ┌─────────┬───┐
 │             │      │         │   │
 │     3×5     │  →   │   3×3   │3×2│      move 1
 │             │      │         │   │
 └─────────────┘      └─────────┴───┘

 ┌─────────┬───┐      ┌─────────┬───┐
 │         │2×2│      │         │2×2│
 │   3×3   ├───┤  →   │   3×3   ├─┬─┤      moves 2, 3
 │         │1×2│      │         │ │ │
 └─────────┴───┘      └─────────┴─┴─┘
```

### The DP, stated exactly

```
state      dp[i][j] = fewest moves to cut an i × j
                      rectangle into squares

transition dp[i][j] = 1 + min(
             min over k = 1..i/2  of dp[k][j] + dp[i-k][j],
             min over k = 1..j/2  of dp[i][k] + dp[i][j-k] )

base       dp[i][i] = 0          a square needs no cut

answer     dp[a][b]

order      i ascending outer, j ascending inner
           (both halves have a strictly smaller side)
```

**Read it as:** pay 1 for the cut, then pay independently for the two
pieces it creates, and take the cheapest cut over both orientations.

- `k` — the position of the cut, measured from one edge
- `k ≤ i/2` — cutting at `k` and at `i − k` produces the same pair of
  pieces, so half the loop is redundant

**The steps.** Iterate `i = 1..a`, `j = 1..b`; write `0` on the
diagonal; otherwise scan every horizontal and vertical cut, keep the
smallest sum of the two halves, and store it `+ 1`.

**Invariant.** When `dp[i][j]` is written, every `dp[k][j]` with
`k < i` and every `dp[i][k]` with `k < j` is already final — which is
exactly the set of cells the transition reads.

### The table for the sample

`dp[i][j]` for `i, j ≤ 5` — rows are the height, columns the width:

```
        1   2   3   4   5
    1   0   1   2   3   4
    2   1   0   2   1   3
    3   2   2   0  [3] [3]  ← dp[3][5] = 3, the answer
    4   3   1   3   0   4
    5   4   3   3   4   0
```

The table is symmetric (`dp[i][j] = dp[j][i]`), the diagonal is zero,
and row 1 is `j − 1` because a `1 × j` strip can only be sliced one
unit square at a time.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int a = Integer.parseInt(st.nextToken());
        int b = Integer.parseInt(st.nextToken());

        int[][] dp = new int[a + 1][b + 1];
        for (int i = 1; i <= a; i++) {
            for (int j = 1; j <= b; j++) {
                if (i == j) continue;          // square: dp = 0
                int best = Integer.MAX_VALUE;
                for (int k = 1; k <= i / 2; k++) {     // horizontal
                    int c = dp[k][j] + dp[i - k][j];
                    if (c < best) best = c;
                }
                for (int k = 1; k <= j / 2; k++) {     // vertical
                    int c = dp[i][k] + dp[i][j - k];
                    if (c < best) best = c;
                }
                dp[i][j] = best + 1;
            }
        }
        System.out.println(dp[a][b]);
    }
}
```

`continue` leaves the diagonal at the array's default `0`, which is
already the base case. `best` never stays at `MAX_VALUE`: when
`i != j` at least one side exceeds 1, so at least one cut loop runs.

## 6. Complexity

| Approach | Time | Space | Verdict at a = b = 500 |
|---|---|---|---|
| Greedy (largest square) | `O(a + b)` | `O(1)` | Fast and **wrong** |
| Recursion, no memo | exponential | `O(a+b)` | Dies past ~12 |
| 2D interval DP | `O(a·b·(a+b))` | `O(a·b)` | Accepted, ~6·10⁷ |

Halving both cut loops turns `1.25·10⁸` inner steps into `6.25·10⁷` —
the difference between "probably TLE" and "comfortable" on a 1.00 s
limit with Java's `10⁸` ops/s budget.

## 7. Gotchas

- **Do not trust the greedy because the sample passes.** `3 × 5` is
  one of the cases where greedy is optimal; `5 × 6` is the smallest
  case where it is not. Sample-driven development fails here.
- **Cut loops run to `i/2` inclusive.** For even `i` the middle cut is
  often the optimal one (`4 × 2` → two `2 × 2`); stopping at
  `i/2 - 1` loses it.
- **`dp[i][j]` needs `dp[k][j]` for all `k < i` in the same column,**
  so the loop order must fill smaller `i` first. A column-major order
  works too; a diagonal order does not.
- **`Integer.MAX_VALUE + 1` overflows.** Add `1` only after the `min`
  has been taken over at least one real candidate, exactly as the code
  does — never inside the comparison.
- **`a` and `b` need not be ordered.** Do not assume `a ≤ b`; the DP
  is symmetric, but an `int[a+1][b+1]` indexed as `dp[b][a]` is an
  out-of-bounds waiting to happen.

## 8. Interview angle

- **What is probed:** telling a greedy that works on the example from
  a greedy that works. Saying "let me try a case where the best first
  cut leaves two non-squares" out loud is most of the interview.
- **The follow-up:** "print the actual cuts." Store the winning `k`
  and orientation per cell, then recurse from `(a, b)` — the same
  path-recovery move as problem 11.
- **The second follow-up:** "drop the guillotine rule." The problem
  becomes tiling a rectangle with the fewest squares (LC 1240), which
  has no known polynomial DP — you backtrack over a skyline with
  pruning, and `13 × 11` is the famous hard case.
- **Transfers to:** LC 1240 (Tiling a Rectangle), matrix-chain
  multiplication, and LC 312 (Burst Balloons) — all "choose a split
  point, recurse on both sides" interval DPs.
