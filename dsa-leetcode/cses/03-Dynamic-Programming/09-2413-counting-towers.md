# 09. Counting Towers

> **CSES 2413** · [Task page](https://cses.fi/problemset/task/2413)
> **Difficulty** ★★★★☆ · **Pattern** Two-state row DP (profile DP)
> **LeetCode cousin** Domino and Tromino Tiling — LC 790
> **Harness** BufferedReader is fine

## 1. The problem

You build a tower of width `2` and height `n` out of rectangular
blocks whose side lengths are integers. Blocks may be any size that
fits inside the 2-wide frame. Two towers are different if they look
different — mirror images count separately. Count the towers modulo
`10⁹ + 7`, for each of `t` independent queries.

**Input.** First line: `t`, the number of tests. Then `t` lines, each
with one integer `n` — the height of that tower.

**Output.** For each test, one line: the number of distinct towers of
height `n`, modulo `10⁹ + 7`.

| Quantity | Bound |
|---|---|
| `t` | `1 ≤ t ≤ 100` |
| `n` | `1 ≤ n ≤ 10⁶` |
| Modulus | `10⁹ + 7` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3
2
6
1337

Output:
8
2864
640403945
```

For `n = 2` the eight towers split as **5 whose top row is two
separate cells** and **3 whose top row is one 1×2 block** — the DP
table in section 4 shows exactly that split.

## 2. What is really being asked

**Forget "blocks".** A tower is nothing but a partition of a `2 × n`
grid into axis-aligned rectangles. Drawing it is the same as deciding,
for every internal grid edge, whether a wall is there or not. Counting
towers = counting wall patterns that carve the grid into rectangles.

**The rectangle rule is what makes it a DP.** Scan the grid one row at
a time from the bottom. Everything you need to know about the rows
already placed is **the shape of the current top surface** — and there
are only two possible shapes: the top row is two separate 1×1 cells,
or it is a single 1×2 cell. Nothing else about the history matters,
because a new block can only ever touch the top surface.

**So this is a profile DP with a two-bit profile,** which collapses to
two numbers per row. The classic family is tiling/ tromino counting
(LC 790); the variant here is **count, not minimise**, and the
"profile" is the horizontal cut line rather than a jagged frontier.

**The second half of the problem is the query structure.** `t ≤ 100`
queries against `n ≤ 10⁶` means you precompute the whole answer array
once and then every query is an array lookup. Recomputing per query is
`10⁸` row steps and will not survive 1.00 s.

## 3. Brute force

**The honest first idea.** Enumerate wall patterns. A `2 × n` grid has
`n − 1` horizontal cut positions per column (`2(n − 1)` decisions) and
`n` vertical cut positions (one per row). Try every subset, then check
that the resulting regions are rectangles, and count the valid ones.

**Cost.** Time `O(2^(3n) · n)`, space `O(n)`.

```
decisions  = 2(n-1) + n  =  3n - 2
n = 10     ⇒  2²⁸  ≈ 2.7·10⁸ patterns, each validated
Java does ~10⁸ simple ops/s   ⇒  tens of seconds at n = 10
n = 10⁶    ⇒  not a number anyone writes down   ⇒  TLE
```

It dies around `n = 9`, and memoising on "the set of cut positions" is
hopeless because that state *is* the input. **The fix in one sentence:**
a future row can only see the top surface, so drop the rest.

## 4. Optimal approach

**The two surfaces.** After placing rows `1..i`, the top edge of the
tower is in exactly one of two states:

```
  state 0 — SPLIT                 state 1 — WIDE
  ┌───┬───┐                       ┌───────┐
  │ L │ R │  two cells,           │   W   │  one 1×2 cell,
  ├───┴───┤  independent tops     ├───────┤  single top
  │  ...  │                       │  ...  │
```

**A height-3 tower in full:**

```
   ┌───┬───┐   ← row 3 : SPLIT
   │   │   │
   ├───┴───┤   ← row 2 : WIDE   (one 1×2 block)
   │       │
   ├───┬───┤   ← row 1 : SPLIT
   │   │   │
   └───┴───┘
```

### The DP, stated exactly

```
state      dp[i][0] = towers of height i whose top row is SPLIT
           dp[i][1] = towers of height i whose top row is WIDE

transition dp[i][0] = 4·dp[i-1][0] + 1·dp[i-1][1]
           dp[i][1] = 1·dp[i-1][0] + 2·dp[i-1][1]

base       dp[1][0] = 1     dp[1][1] = 1

answer     ans[n] = (dp[n][0] + dp[n][1]) mod (10⁹ + 7)

order      i ascending, 1 → n   (row i needs only row i-1)
```

**Read it as:** each row is appended on top of the previous surface,
and the multiplier counts how many ways that append can be drawn.

- `dp[i][0]`, `dp[i][1]` — counts, already reduced mod `10⁹ + 7`
- the four coefficients `4, 1, 1, 2` are the four cases below

**Where the coefficients come from.**

1. **SPLIT → SPLIT (×4).** The surface below is two independent cells.
   The new left cell either *extends* the block under it or *starts* a
   new block: 2 choices. Same for the right cell, independently.
   `2 × 2 = 4`.
2. **WIDE → SPLIT (×1).** The surface below is one 1×2 block. A split
   row cannot extend it — a rectangle cannot fork. Both new cells must
   start fresh. Exactly 1 way.
3. **SPLIT → WIDE (×1).** A 1×2 block laid across two separate cells
   cannot extend either of them, so it is a brand-new block. 1 way.
4. **WIDE → WIDE (×2).** Either extend the block below (making it one
   taller) or cap it and start a new 1×2. 2 ways.

**Invariant.** After step `i`, `dp[i][0] + dp[i][1]` is the exact count
of towers of height `i`, and the pair `(dp[i][0], dp[i][1])` is the
only information any taller tower can depend on.

### The table for the sample, `n = 6`

```
  i │ dp[i][0]   dp[i][1] │ ans[i] = sum
 ───┼─────────────────────┼──────────────
  1 │     1          1    │      2
  2 │     5          3    │      8    ← sample
  3 │    23         11    │     34
  4 │   103         45    │    148
  5 │   457        193    │    650
  6 │  2021        843    │   2864    ← sample
```

Row 2 checks by hand: `4·1 + 1 = 5` split-topped towers and
`1 + 2·1 = 3` wide-topped ones, total `8` ✓.

**Answering the queries.** Build `ans[1..10⁶]` once — `10⁶` iterations
of four multiplies — then each of the `t ≤ 100` queries is `ans[n]`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int MOD = 1_000_000_007;
    static final int MAXN = 1_000_001;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int t = Integer.parseInt(br.readLine().trim());

        // precompute every answer once: ans[i] for i in 1..10^6
        int[] ans = new int[MAXN];
        long split = 1, wide = 1;        // height 1 base case
        ans[1] = 2;
        for (int i = 2; i < MAXN; i++) {
            long ns = (4 * split + wide) % MOD;
            long nw = (split + 2 * wide) % MOD;
            split = ns;                  // both updates use old row
            wide = nw;
            ans[i] = (int) ((split + wide) % MOD);
        }

        StringBuilder sb = new StringBuilder();
        while (t-- > 0) {
            int n = Integer.parseInt(br.readLine().trim());
            sb.append(ans[n]).append('\n');
        }
        System.out.print(sb);            // one syscall, not t of them
    }
}
```

`split` and `wide` are `long` only so that `4 * split` (up to
`4·10⁹`) does not overflow before the modulo. The stored answers fit
an `int`, which halves the array to 4 MB.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 10⁶ |
|---|---|---|---|
| Enumerate cut patterns | `O(2^3ⁿ·n)` | `O(n)` | Dies past n ≈ 9 |
| DP per query | `O(t·n)` | `O(1)` | `10⁸` steps, TLE risk |
| Precompute + lookup | `O(N + t)` | `O(N)` | Accepted, ~10⁶ steps |

`N = 10⁶` is the constraint ceiling, not the largest `n` in the input.

## 7. Gotchas

- **Update both states from the old row.** Writing `split = ...;` and
  then using `split` in the `wide` line uses the new value and gives a
  wrong, plausible-looking count. Compute into temporaries first.
- **`4 * split` overflows `int`.** With `split` near `10⁹` the product
  is `4·10⁹`. Keep the running states as `long`, reduce, then narrow
  to `int` only when storing.
- **Precompute to `10⁶`, not to `max(n)` of the queries** — or do, but
  then you must read all queries before answering. Reading `t`, then
  looping and printing is simpler; the fixed `MAXN` costs 4 MB.
- **One `StringBuilder`, one print** — trap 2 in 00-Java-Toolkit.md.
  With `t ≤ 100` either way passes; build the habit anyway.
- **Mirror images count separately,** so there is no division by 2 and
  no symmetry class to worry about. Read that sentence in the
  statement before you start inventing Burnside's lemma.

## 8. Interview angle

- **What is probed:** can you find the *minimal* state. Most people
  reach for "remember the heights of the two columns" and get an
  `O(n²)` state. The insight is that only the shape of the cut line
  survives, and it has two values.
- **The follow-up:** "now the width is `k`, not 2." The state becomes a
  set partition of `k` columns into contiguous groups — that is
  profile DP with `2^(k-1)` states, and the transition becomes a
  precomputed `2^(k-1) × 2^(k-1)` matrix.
- **The follow-up after that:** "now `n ≤ 10¹⁸`." The recurrence is
  linear with constant coefficients, so raise the 2×2 matrix
  `[[4,1],[1,2]]` to the power `n − 1` by binary exponentiation —
  `O(log n)`, using `power` from 00-Java-Toolkit.md §6.
- **Transfers to:** LC 790 (Domino and Tromino Tiling), LC 1411 (Number
  of Ways to Paint N×3 Grid) — both are "two or three surface states,
  count the transitions" in different costumes.
