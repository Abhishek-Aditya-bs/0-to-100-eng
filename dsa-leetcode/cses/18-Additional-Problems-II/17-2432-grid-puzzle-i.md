# 17. Grid Puzzle I

> **CSES 2432** · [Task page](https://cses.fi/problemset/task/2432)
> **Difficulty** ★★★☆☆ · **Pattern** Gale–Ryser greedy row filling
> **LeetCode cousin** Reconstruct a 2-Row Binary Matrix (1253) — same idea, 2 rows
> **Harness** BufferedReader is fine

## 1. The problem

Choose some squares of an `n × n` grid so that row `i` contains exactly
`a_i` chosen squares and column `j` contains exactly `b_j` chosen
squares. Print the grid with `X` for chosen and `.` for not chosen, or
`-1` if the requirements cannot be met.

**Input.** Line 1: `n`. Line 2: `a_1 … a_n`. Line 3: `b_1 … b_n`.

**Output.** `n` lines of `n` characters. *"You can print any valid
solution."* If it is impossible, print only `-1`.

| Symbol | Meaning | Range |
|---|---|---|
| `n` | grid side | `1 ≤ n ≤ 50` |
| `a_i` | required count in row `i` | `0 ≤ a_i ≤ n` |
| `b_j` | required count in column `j` | `0 ≤ b_j ≤ n` |

**Example**

```
Input             Output
5                 .....
0 1 3 2 0         ..X..
1 2 2 0 1         .XX.X
                  XX...
                  .....
```

Row counts read `0, 1, 3, 2, 0` and column counts read `1, 2, 2, 0, 1`
— both match the input exactly.

## 2. What is really being asked

**Drop the grid and you have a bipartite graph.** Put the `n` rows on
the left and the `n` columns on the right. A chosen square `(i, j)` is
an edge between row `i` and column `j`, and a square can be chosen at
most once, so the graph is **simple** — no repeated edges. The question
becomes: *is there a simple bipartite graph whose left degrees are `a`
and right degrees are `b`, and if so build one?*

**That is a named theorem.** A degree pair `(a, b)` is realisable
exactly when the totals agree and the **Gale–Ryser condition** holds:

```
Σ a_i = Σ b_j        and, with a sorted descending, for every k:
a_1 + … + a_k  ≤  Σ_j min(b_j, k)
```

**Read it as:** the `k` hungriest rows together want `a_1 + … + a_k`
squares, and the columns can serve at most `min(b_j, k)` of them each,
because one column can meet those `k` rows at most `k` times.

- `Σ` — sum over all indices
- `k` — how many of the biggest rows you look at, from 1 to `n`

**You never have to code that test.** The constructive greedy below
succeeds precisely when the condition holds, so "did the greedy finish
with every column at zero?" *is* the feasibility check.

## 3. Brute force

**The honest first idea.** For each row independently pick which `a_i`
of the `n` columns it uses, then verify the column totals.

**Cost.** Time `O(C(n, a)ⁿ · n)`, space `O(n²)`.

```
n = 50, a_i = 25  ⇒  C(50,25) ≈ 1.26·10¹⁴ choices per row
                     raised to the 50th row  ⇒  ~10⁷⁰⁰
Java does ~10⁸ simple ops/s  ⇒  not a TLE, an impossibility
```

**The respectable brute force** is max-flow: source → row `i` with
capacity `a_i`, row `i` → column `j` with capacity **1** (that unit cap
is what forbids choosing a square twice), column `j` → sink with
capacity `b_j`. A saturating flow is a valid grid. With `n = 50` that
is `2500` middle edges and Dinic finishes instantly — it is a perfectly
good answer and you should say so in an interview. It is also 80 lines
of code for something a 15-line greedy settles.

## 4. Optimal approach

Keep a residual demand `rem[j]`, initially `b_j`. Walk the rows in any
order; for row `i`, hand its `a_i` squares to the `a_i` columns with the
**largest residual demand**, and decrement those.

```
 a = 0 1 3 2 0        rem starts as b = 1 2 2 0 1

 row 1 (needs 0)  rem 1 2 2 0 1   →  .....
 row 2 (needs 1)  take col 3      →  ..X..
                  rem 1 2 1 0 1
 row 3 (needs 3)  take cols 2,3,5 →  .XX.X
                  rem 1 1 0 0 0
 row 4 (needs 2)  take cols 1,2   →  XX...
                  rem 0 0 0 0 0
 row 5 (needs 0)                  →  .....
```

**Why "largest residual" is the right choice.** Suppose a valid
completion exists for the current residuals, and it gives row `i` a
column `q` but not a column `p` with `rem[p] ≥ rem[q]`. Among the rows
still to come, `p` is used `rem[p]` times and `q` only `rem[q] − 1`
times, and `rem[p] ≥ rem[q] > rem[q] − 1`, so **some later row `r` uses
`p` but not `q`**. Swap the two: row `i` takes `p` instead of `q`, row
`r` takes `q` instead of `p`. No row gains a duplicate square, every
row and column count is unchanged, and row `i` is now one step closer
to the top-`a_i` set. Repeat the swap until row `i` holds exactly the
`a_i` largest. ∎

Steps:

1. `rem[j] = b_j`.
2. For each row `i`: sort the columns by `rem` descending, take the
   first `a_i`, mark them `X`, decrement their `rem`.
3. If at any point the `k`-th largest residual is already `0` while the
   row still needs a square, there is no solution — print `-1`.
4. After all rows, if any `rem[j] ≠ 0`, print `-1`. Otherwise print the
   grid.

**Invariant.** Before row `i` is processed, the residual vector `rem` is
realisable by the rows `i … n` if and only if the original instance was
realisable. The exchange argument above is exactly the induction step.

For the sort, pack `(rem[j] << 8) | j` into one `int` and use
`Arrays.sort` — `rem ≤ 50` and `j < 50`, so eight bits for the index is
plenty and the packed order is "by residual, then by index".

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(
                new BufferedReader(new InputStreamReader(System.in)));
        in.nextToken();
        int n = (int) in.nval;
        int[] a = new int[n], rem = new int[n];
        for (int i = 0; i < n; i++) {
            in.nextToken(); a[i] = (int) in.nval;
        }
        for (int j = 0; j < n; j++) {
            in.nextToken(); rem[j] = (int) in.nval;
        }

        char[][] g = new char[n][n];
        for (char[] row : g) Arrays.fill(row, '.');
        int[] ord = new int[n];
        boolean ok = true;

        for (int i = 0; i < n && ok; i++) {
            for (int j = 0; j < n; j++) ord[j] = (rem[j] << 8) | j;
            Arrays.sort(ord);             // ascending by residual
            for (int k = 0; k < a[i]; k++) {
                int e = ord[n - 1 - k];   // k-th largest residual
                if ((e >> 8) <= 0) { ok = false; break; }
                int j = e & 255;
                g[i][j] = 'X';
                rem[j]--;
            }
        }
        for (int j = 0; j < n; j++) if (rem[j] != 0) ok = false;

        StringBuilder sb = new StringBuilder();
        if (!ok) sb.append(-1).append('\n');
        else for (int i = 0; i < n; i++) sb.append(g[i]).append('\n');
        System.out.print(sb);
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 50 |
|---|---|---|---|
| Enumerate each row's subset | `O(C(n,a)ⁿ·n)` | `O(n²)` | impossible |
| Dinic max-flow | `O(V²E)` ≈ `10⁸` | `O(n²)` | AC, but 80 lines |
| Gale–Ryser greedy | `O(n² log n)` | `O(n²)` | ~2 ms, AC |

## 7. Gotchas

- **The unit capacity is the whole problem.** Without "each square at
  most once" any `a`, `b` with equal sums would work. Every correct
  solution — greedy or flow — exists only to enforce that.
- **Check `Σ a = Σ b` implicitly.** The final "every `rem[j]` is zero"
  sweep covers both the unequal-totals case and the ran-out-of-columns
  case, so you do not need a separate sum check.
- **Re-sort per row.** The residuals change after every row, so a sort
  done once up front is wrong. It is `n` sorts of `n` items — at
  `n = 50` that is nothing.
- **Do not skip columns with `rem = 0`.** Reaching one means the row
  cannot be satisfied at all; print `-1` rather than quietly placing
  fewer than `a_i` squares.
- **`a_i = 0` and `b_j = 0` are legal**, and so is the all-zero
  instance, whose answer is an all-dots grid, not `-1`.
- **Print exactly `n` lines of exactly `n` characters** — or the single
  line `-1` with nothing after it.

## 8. Interview angle

- Say **"bipartite degree sequence"** in the first thirty seconds.
  Everything after that — Gale–Ryser, the greedy, the flow model — is
  standard once the object is named.
- The expected follow-up is **"prove your greedy"**. The swap argument
  above is the answer, and it is the same shape as the exchange proof
  for the Havel–Hakimi algorithm on ordinary graphs.
- Second follow-up: **"now each square has a value and you want the
  most valuable choice"**. The greedy dies instantly and you need
  min-cost max-flow — that is exactly the next file, Grid Puzzle II.
- Transfers to Reconstruct a 2-Row Binary Matrix (LC 1253), which is
  this problem with `n = 2` rows, and to any "build a matrix from
  margins" question, which is always a flow or a Gale–Ryser greedy in
  disguise.
