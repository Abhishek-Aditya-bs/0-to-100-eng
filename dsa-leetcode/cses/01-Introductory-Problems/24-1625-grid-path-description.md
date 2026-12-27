# 24. Grid Path Description

> **CSES 1625** · [Task page](https://cses.fi/problemset/task/1625)
> **Difficulty** ★★★★☆ · **Pattern** Backtracking with split pruning
> **LeetCode cousin** Unique Paths III (980)
> **Harness** BufferedReader is fine

---

## 1. The problem

On a `7×7` grid, a path starts at the **upper-left** corner, ends at
the **lower-left** corner, and visits every square **exactly once**.
With 49 squares such a path makes exactly 48 moves, and there are
**88 418** of them. Each is written as a 48-character string over
`D`, `U`, `L`, `R`. You are given a 48-character *description* that
may also contain `?`, a wildcard for any move; count how many of the
88 418 paths match it.

**Input** — one line: a 48-character string over `{D, U, L, R, ?}`.

**Output** — one integer: the number of matching paths.

| Quantity | Value |
|---|---|
| Board | fixed `7×7`, 49 squares |
| Description length | exactly 48 |
| Alphabet | `D` `U` `L` `R` `?` |
| Paths matching all `?` | 88 418 |
| Time limit | 1.00 s |

**Example**

```
Input
??????R??????U??????????????????????????LD????D?

Output
201
```

Of the 88 418 full paths, exactly 201 have `R` as move 7, `U` as move
14, `L D` as moves 41–42 and `D` as move 47.

---

## 2. What is really being asked

**Strip the string and this is Hamiltonian path counting on a grid
graph with a prefix filter bolted on.** That is `#P`-complete in
general — no polynomial algorithm exists. What makes it solvable is
that the board never grows: `7×7` forever.

**So the answer is exhaustive search, and the entire problem is
constant factors.** There is no clever reformulation waiting to be
found. What separates AC from TLE is (a) how much of the search tree
you cut, and (b) how few instructions each surviving node costs.

**The description string is a filter, not a complication.** At step
`i` it names one direction or allows all four, so it only narrows the
branching factor — the all-`?` input is the worst case to design for.

**The two levers are pruning and representation.** §4 gives one prune
that removes 99.6% of the tree and one board representation that
halves what remains. Both are measured, not guessed.

---

## 3. Brute force

**The honest first idea.** Generate every string matching the
description and check each one against the board.

**Cost.** Time `O(4⁴⁸ · 48)`, space `O(1)`.

```
all-? description ⇒ 4⁴⁸ ≈ 7.9 × 10²⁸ candidate strings
Java does ~10⁸ simple ops/s ⇒ ~10²¹ s ⇒ far past the age of
                               the universe (~4 × 10¹⁷ s)
```

**Read it as:** generating strings and testing them afterwards is not
slow, it is impossible — almost every one of the `4⁴⁸` strings walks
off the board within a few moves.

**The real first idea — walk the board instead.** Depth-first search
extending only along moves that stay on the board and do not revisit a
square, killing illegal strings the moment they become illegal.
Measured, with no further pruning:

```
 description      nodes explored        wall clock
 ───────────      ──────────────        ──────────
 all ?            10 944 913 053        ~84 s      TLE
 the sample          628 742 187        ~6.1 s     TLE
```

**Read it as:** self-avoiding walks turn an impossible problem into a
merely-too-slow one — a factor of `10¹⁸`, still 84× over the limit.

**So brute force IS the intended solution here**: no polynomial
algorithm exists and the accepted answer really is a depth-first
search. §4 adds no new algorithm, only two ways to make this one 300
times faster.

---

## 4. Optimal approach

### Prune 1 — the path reaches the goal too early

The lower-left corner is where the path **ends**. If the search steps
onto it before move 48 the walk is dead: it cannot continue through a
square it has just used, and it cannot come back later. So on reaching
the goal, count it only at step 48 and return either way.

### Prune 2 — the free area splits in two

```
                ▓                ▓ = wall or already-visited
            ·   ●   ·            ● = the path is here now
                ▓                · = free square

 up and down are closed; left and right are open.
 The path must commit to one side, and ● — the only square
 joining them — has just been consumed. The other side is
 stranded, so no completion exists ⇒ cut the branch.
```

**Read it as:** when the current square has walls above and below and
open squares to both sides, it is a bottleneck the path is in the act
of destroying, so whatever it does not enter now it can never reach.
The transposed case is the same rule rotated: walls left and right,
open above and below.

**Why this prune is provably safe — and how to check it.** The
condition reads only the current square, the visited set and the step
number; it **never looks at the description string**. And every path
matching any description also matches the all-`?` description. So one
experiment certifies the prune for every possible input: run the
pruned search on all `?` and confirm it still prints **88 418**, the
count the statement itself gives. If a valid path were ever cut, it
would be cut there too. It is not — verified, and the tree drops from
10 944 913 053 nodes to 46 816 433, a 234× reduction.

### Representation — pad the board so walls are free

The inner loop asks "is this square off the board, or used?" four
times per node. Both halves collapse into one array read if you
surround the `7×7` board with a one-square border and mark that border
**visited** before starting: a wall is then just a square that is
permanently used.

```
        0  1  2  3  4  5  6  7  8     index = r·9 + c
   0    ▓  ▓  ▓  ▓  ▓  ▓  ▓  ▓  ▓     ▓ = border, pre-marked
   1    ▓  S  ·  ·  ·  ·  ·  ·  ▓     S = start, grid (0,0)
   …    ▓  ·   the real 7×7   ·  ▓     G = goal,  grid (6,0)
   7    ▓  G  ·  ·  ·  ·  ·  ·  ▓     U = −9   D = +9
   8    ▓  ▓  ▓  ▓  ▓  ▓  ▓  ▓  ▓     L = −1   R = +1
```

**Read it as:** with a padded board the bounds comparisons disappear,
a move is a single integer addition, and the 81-entry board fits in a
handful of cache lines.

- `W = 9` — padded row width; `START = 10`, `GOAL = 64`

Measured on all `?`: `0.51 s` with a `boolean[7][7]` and explicit
bounds checks, `0.29 s` padded — same 46 816 433 nodes.

**Invariant.** On entry to `dfs(u, step)` the squares marked visited
are exactly the `step + 1` squares of the current partial path plus
the border, and `u` is the last square of that path.


## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int W = 9;             // 7x7 board + 1 border ring
    static final int START = 1 * W + 1; // grid (0,0)
    static final int GOAL = 7 * W + 1;  // grid (6,0)

    static char[] p;
    static boolean[] vis = new boolean[W * W];
    static int count = 0;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        p = br.readLine().trim().toCharArray();
        // a wall is just a square that is permanently "visited"
        for (int i = 0; i < W * W; i++) {
            int r = i / W, c = i % W;
            if (r == 0 || r == W - 1 || c == 0 || c == W - 1) {
                vis[i] = true;
            }
        }
        vis[START] = true;
        dfs(START, 0);
        System.out.println(count);
    }

    static void dfs(int u, int step) {
        if (u == GOAL) {            // the path must END here
            if (step == 48) count++;
            return;
        }
        if (step == 48) return;
        boolean up = vis[u - W], dn = vis[u + W];
        boolean lf = vis[u - 1], rt = vis[u + 1];
        // closed above and below, open on both sides: area splits
        if (up && dn && !lf && !rt) return;
        if (lf && rt && !up && !dn) return;
        char ch = p[step];
        if ((ch == 'U' || ch == '?') && !up) move(u - W, step);
        if ((ch == 'D' || ch == '?') && !dn) move(u + W, step);
        if ((ch == 'L' || ch == '?') && !lf) move(u - 1, step);
        if ((ch == 'R' || ch == '?') && !rt) move(u + 1, step);
    }

    static void move(int u, int step) {
        vis[u] = true;
        dfs(u, step + 1);
        vis[u] = false;             // undo: backtrack
    }
}
```

---

## 6. Complexity

| Approach | Nodes | Space | Verdict on all `?` |
|---|---|---|---|
| All `4⁴⁸` strings | `7.9 × 10²⁸` | `O(1)` | impossible |
| DFS, no pruning | `1.09 × 10¹⁰` | `O(1)` | ~84 s, TLE |
| DFS + prunes | `4.68 × 10⁷` | `O(1)` | ~0.51 s, AC |
| + padded board | `4.68 × 10⁷` | `O(1)` | ~0.29 s, AC |

The board is constant-size, so the honest bound is "`O(1)` with a
constant of about `5 × 10⁷` node visits". Depth is at most 48, so the
default JVM stack is never at risk.

---

## 7. Gotchas

- **Reaching the goal early must terminate the branch, not just fail
  to count.** Falling through and continuing the walk explores a huge
  dead subtree and is the single most common reason this problem
  TLEs even with the split prune in place.
- **Compute `up`/`dn`/`lf`/`rt` once, before any recursive call.**
  They stay valid across all four because `move` restores `vis[u]` on
  the way out.
- **Verify against `88418`, never against the sample alone.** The
  sample's 201 is reachable with a buggy prune that also drops valid
  paths; the all-`?` count is the test that certifies correctness for
  every input, for the reason given in §4.
- **A third prune is a trap.** Rejecting a branch when a neighbouring
  free square has no other exit cuts the tree from 46.8 M to 29.4 M
  nodes — and the wall clock does not move (345 ms vs 358 ms),
  because the check costs what it saves. Measure before you add.
- **`D` is row `+1`.** Swapping `U` and `D` still yields a
  plausible-looking number, which makes it hard to spot.

---

## 8. Interview angle

- **The probe is recognising there is no clever answer.** "Counting
  Hamiltonian paths is `#P`-complete, the board is fixed, so this is
  search plus pruning" in the first minute is the senior response.
  Hunting for a closed form is the trap.
- **The follow-up is "how do you know your pruning is correct?"**
  This is the best part of the problem. The answer — the prune ignores
  the input string, so validating it once on the unconstrained input
  validates it for all inputs — is a real testing argument, and it is
  the kind of reasoning that transfers straight to production work.
- **Transfers to** LeetCode 980 (Unique Paths III — the same
  visit-every-square backtracker), 37 (Sudoku Solver) and 51
  (N-Queens): the same mark → recurse → unmark skeleton, and the same
  lesson that the prune, not the recursion, is the algorithm.
