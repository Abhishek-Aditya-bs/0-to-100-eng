# 32. Knight's Tour

> **CSES 1689** · [Task page](https://cses.fi/problemset/task/1689)
> **Difficulty** ★★★★☆ · **Pattern** Backtracking with Warnsdorff
> **LeetCode cousin** LC 37 Sudoku Solver — backtracking ordered by
> the most-constrained choice first, which is the same idea
> **Harness** BufferedReader is fine

---

## 1. The problem

A knight starts on a given square of an 8×8 chessboard. Move it so
that it lands on **every square exactly once** — an open knight's
tour. Print the board with each square labelled by the move number on
which the knight arrived there.

**Input.** One line with two integers `x` and `y`: the starting
square. `x` is the **column**, `y` is the **row**.

**Output.** Eight lines of eight integers — the visiting order of each
square. Any valid tour is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| Board | fixed 8×8 |
| `x`, `y` | `1 ≤ x,y ≤ 8` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
2 1

Output
8 1 10 13 6 3 20 17
11 14 7 2 19 16 23 4
26 9 12 15 24 5 18 21
49 58 25 28 51 22 33 30
40 27 50 59 32 29 52 35
57 48 41 44 37 34 31 62
42 39 46 55 60 63 36 53
47 56 43 38 45 54 61 64
```

The `1` sits in **row 1, column 2** — that is `x = 2`, `y = 1`, so `x`
really is the column. The `2` is at row 2, column 4: one row down, two
columns across, a legal knight move. The `64` is the last square.

---

## 2. What is really being asked

**This is a Hamiltonian path on the knight-move graph, and it is
solvable only because the graph is fixed and tiny.** Build a graph
whose 64 vertices are squares and whose edges are legal knight moves.
The tour is a Hamiltonian path from the given start. Hamiltonicity is
NP-complete in general — but `n = 64` on one specific, very
well-behaved graph is a different animal.

**Unlike CSES 1690, there is no subset DP escape.** `2⁶⁴` states is
not a number you build a table for. The only tool left is search, so
the real question becomes: *how do you make a search of depth 64 not
explode?*

**The answer is a move-ordering heuristic, not a pruning rule.**
Warnsdorff's rule: from the current square, always step onto the
unvisited square that has the **fewest** unvisited exits of its own.
It does not cut branches — it just tries the most promising branch
first. On an 8×8 board that reorders a multi-second search into a few
microseconds.

**The intuition is corner starvation.** A square with one remaining
exit is about to be orphaned: if you do not enter it now, you will
never be able to enter it at all, because its single door will close
behind some other move. Visiting the most-constrained square first is
exactly the MRV heuristic every Sudoku solver uses.

---

## 3. Brute force

**The honest first idea: plain depth-first backtracking.** Try the
eight knight moves in a fixed order, recurse, undo on failure. Depth
is 64, branching is at most 8. It is correct — it will find a tour if
one exists.

**Cost.** Time `O(8⁶⁴)` as a bound, but the interesting numbers are
measured, not derived. Running exactly that program on this machine:

```
start x=2 y=1  →      5 201 828 nodes   0.12 s   (the sample!)
start x=1 y=1  →     17 739 768 nodes   0.37 s
start x=4 y=4  →     11 051 911 nodes   0.20 s
start x=3 y=3  →    210 977 633 nodes   4.47 s   ⇒ TLE (limit 1.00 s)
```

**Read it as:** naive backtracking passes the sample comfortably and
then dies on an ordinary interior square, which is the worst kind of
bug — the one your own testing does not find.

- `nodes` — calls to the recursive function, i.e. squares stepped on
  including every step later undone
- the spread is 40× between two starting squares four moves apart

**Why the spread.** From a corner the knight has only two exits, so
the search is forced and mistakes surface within a few plies. From the
middle it has eight, so a wrong first move buys millions of nodes of
doomed exploration before the recursion unwinds far enough to matter.

---

## 4. Optimal approach

Keep the backtracking. Change only the **order** in which candidate
moves are tried: sort them by how many unvisited exits each one has,
smallest first. That is Warnsdorff's rule.

```
       ┌──┬──┬──┬──┬──┐
       │  │ ×│  │ ×│  │      × = the eight squares a knight
       ├──┼──┼──┼──┼──┤          standing on N can reach
       │ ×│  │  │  │ ×│
       ├──┼──┼──┼──┼──┤
       │  │  │ N│  │  │
       ├──┼──┼──┼──┼──┤
       │ ×│  │  │  │ ×│
       ├──┼──┼──┼──┼──┤
       │  │ ×│  │ ×│  │
       └──┴──┴──┴──┴──┘
```

Degrees on an **empty** board — how many moves each square offers:

```
   col:  1  2  3  4  5  6  7  8
row 1    2  3  4  4  4  4  3  2
row 2    3  4  6  6  6  6  4  3
row 3    4  6  8  8  8  8  6  4
row 4    4  6  8  8  8  8  6  4
row 5    4  6  8  8  8  8  6  4
row 6    4  6  8  8  8  8  6  4
row 7    3  4  6  6  6  6  4  3
row 8    2  3  4  4  4  4  3  2
```

**Read it as:** the four corners have only two exits each and the rim
is starved throughout, while the 4×4 core has eight. Squares near the
rim are the ones that get orphaned, so they are the ones Warnsdorff
visits first.

- degree of a square = unvisited neighbours it currently has; these
  numbers shrink as the tour fills the board
- the corner `2` is the extreme case: miss both of its neighbours and
  that corner can never be entered, killing the whole branch

**Steps.**

1. Convert `(x, y)` to `row = y − 1`, `col = x − 1`. Getting this
   backwards still produces a valid tour — for the *wrong* starting
   square — so it is a silent wrong answer.
2. Mark the current square with the step number.
3. Collect every in-board, unvisited knight move from it. For each,
   count its own unvisited neighbours — its current degree.
4. Sort the candidates by degree ascending. Pack `degree`, `row` and
   `col` into one `int` so the sort is a primitive sort of at most
   eight elements, no objects (trap 4 in 00-Java-Toolkit.md).
5. Recurse into each candidate in that order. If a candidate
   eventually succeeds, propagate `true` upward immediately.
6. If every candidate fails, unmark the square and return `false`.
7. At step 64 the board is full — print it.

**Invariant.** The marked squares always form a valid knight's walk
from the start square to the current square, with no repeats; the
recursion only ever extends or retracts that walk by one square.

**Why keep the backtracking at all.** Pure Warnsdorff with an
arbitrary tie-break is *not* proven to succeed from every square, and
the tie-break in the code below is one of the ones that fails: from
`x=4 y=4` the greedy-only walk strands itself. The undo path costs
nothing on the 61 squares where the heuristic is right first time, and
it turns a heuristic into an algorithm that cannot be wrong. Measured
numbers for all 64 squares are in §6.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static final int[] DR = {-2, -2, -1, -1, 1, 1, 2, 2};
    static final int[] DC = {-1, 1, -2, 2, -2, 2, -1, 1};
    static final int[] board = new int[64];   // 0 = unvisited

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int x = Integer.parseInt(st.nextToken());   // column!
        int y = Integer.parseInt(st.nextToken());   // row!

        solve(y - 1, x - 1, 1);

        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (c > 0) sb.append(' ');
                sb.append(board[r * 8 + c]);
            }
            sb.append('\n');
        }
        System.out.print(sb);          // one write, one flush
    }

    // unvisited knight moves available from (r, c)
    static int degree(int r, int c) {
        int d = 0;
        for (int k = 0; k < 8; k++) {
            int nr = r + DR[k], nc = c + DC[k];
            if (nr >= 0 && nr < 8 && nc >= 0 && nc < 8
                    && board[nr * 8 + nc] == 0) d++;
        }
        return d;
    }

    // Warnsdorff ordering + backtracking safety net
    static boolean solve(int r, int c, int step) {
        board[r * 8 + c] = step;
        if (step == 64) return true;

        int[] cand = new int[8];       // deg<<8 | row<<4 | col
        int cnt = 0;
        for (int k = 0; k < 8; k++) {
            int nr = r + DR[k], nc = c + DC[k];
            if (nr < 0 || nr > 7 || nc < 0 || nc > 7) continue;
            if (board[nr * 8 + nc] != 0) continue;
            cand[cnt++] = (degree(nr, nc) << 8) | (nr << 4) | nc;
        }
        Arrays.sort(cand, 0, cnt);     // fewest exits tried first

        for (int i = 0; i < cnt; i++) {
            int nr = (cand[i] >> 4) & 15;
            int nc = cand[i] & 15;
            if (solve(nr, nc, step + 1)) return true;
        }
        board[r * 8 + c] = 0;          // undo and report failure
        return false;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at worst start |
|---|---|---|---|
| Plain backtracking | `O(8⁶⁴)` bound | `O(64)` | `2.1·10⁸` nodes, 4.5 s |
| Warnsdorff + undo | no useful bound | `O(64)` | `6.8·10⁴` nodes — AC |

The second row has no honest closed form, so here is the measurement
over all 64 starting squares with the tie-break in the code above:

```
61 squares →     64 nodes   (perfect: zero backtracking)
 x=1 y=4   →    157 nodes
 x=2 y=7   →    302 nodes
 x=4 y=4   →  67 771 nodes   ← the heuristic's only real miss
```

**Read it as:** Warnsdorff walks straight to a tour from 61 of the 64
squares, and on the three where it does not, the undo path finishes
the job in under 70 000 nodes — four orders of magnitude cheaper than
naive backtracking's worst square, and comfortably inside 1.00 s.

- "nodes" = calls to `solve`, i.e. squares stepped on including
  every step later retracted

---

## 7. Gotchas

- **`x` is the column, `y` is the row.** The sample proves it: input
  `2 1` puts the `1` in row 1, column 2. Swapping them produces a
  perfectly valid tour from the transposed square, which the checker
  rejects — and the failure is invisible on symmetric inputs like
  `4 4`, so it survives casual testing.
- **Sort candidates, do not just pick the minimum.** Picking only the
  single best move and never reconsidering is pure Warnsdorff with no
  safety net, and with this tie-break it genuinely fails: starting
  from `x=4 y=4` the greedy-only version walks into a dead board. The
  measured cost of keeping the undo path is 67 771 nodes on that one
  square and exactly 64 on 61 of the other 63 — see §6.
- **The degree must count only *unvisited* neighbours.** Using the
  static empty-board degree table is a common shortcut and it destroys
  the heuristic — the whole point is that degrees shrink as the board
  fills, which is what makes squares become urgent.
- **Recursion is safe here, and that is worth saying out loud.** Depth
  is exactly 64, so neither the iterative rewrite nor the `1 << 26`
  stack thread from 00-Java-Toolkit.md §4.3 is needed. That toolkit
  rule is about `n = 2·10⁵`; a fixed 8×8 board is the opposite regime,
  and applying the rule reflexively here just adds noise.
- **Any valid tour is accepted.** Do not try to reproduce the sample
  grid digit for digit — a different move ordering gives a different
  board and both pass.
- **Build the output in one `StringBuilder`.** Sixty-four `print`
  calls is trap 2. It will not TLE on 64 numbers, but the habit is the
  point and the fix is one line.

---

## 8. Interview angle

- **The probe is "your backtracking is exponential — make it fast
  without changing what it explores."** Move ordering is the answer
  the interviewer wants, and Warnsdorff is its named instance. If you
  reach for pruning or memoisation first, you are solving a different
  problem.
- **Expect "why does least-exits-first work?"** Because a square whose
  degree drops to one must be entered immediately or it is stranded
  forever — the heuristic is a greedy defence against creating a dead
  square. That argument generalises: it is exactly MRV (minimum
  remaining values) from constraint satisfaction.
- **Expect "does it always work?"** No. It is a heuristic with known
  failures on larger boards and on some tie-break orders. The
  professional answer is the one in the code: keep the heuristic for
  speed, keep the backtracking for correctness.
- **Transfers to** LC 37 Sudoku Solver (fill the most-constrained cell
  first), LC 51 N-Queens (same undo-on-failure skeleton), and LC 980
  Unique Paths III, which is this problem with counting instead of
  construction.
