# 17. Chessboard and Queens

> **CSES 1624** · [Task page](https://cses.fi/problemset/task/1624)
> **Difficulty** ★★☆☆☆ · **Pattern** Row-by-row backtracking, conflict sets
> **LeetCode cousin** N-Queens II (52)
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given an 8×8 chessboard. Some squares are **reserved** and a
queen may not stand on them. Place eight queens so that no two attack
each other — same row, same column, or same diagonal — and count how
many distinct placements exist.

A reserved square blocks *occupation only*. It does **not** block a
line of attack: two queens on the same diagonal still attack each
other even if a reserved square sits between them.

**Input** — eight lines of eight characters. `.` is free, `*` is
reserved.

**Output** — one integer: the number of legal placements.

| Quantity | Value |
|---|---|
| Board | fixed 8×8 |
| Queens to place | exactly 8 |
| Square states | `.` free, `*` reserved |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input
........
........
..*.....
........
........
.....**.
...*....
........

Output
65
```

Without any reserved squares there are **92** solutions. Knocking out
those four squares kills 27 of them, leaving 65.

---

## 2. What is really being asked

**This is the textbook N-Queens problem with a mask on top.** Nothing
about the counting changes; a single extra `if` rejects a square that
the input marked `*`.

**Eight queens on eight rows means exactly one queen per row.** Two
queens in the same row attack each other, so eight queens on eight
rows forces one per row. That single observation converts "choose 8
squares out of 64" into "choose a column for each row" — a decision
tree of depth 8 with branching factor 8, not a subset problem.

**The constraint is a three-way conflict test.** Two queens at
`(r1,c1)` and `(r2,c2)` attack each other iff `c1 = c2` (same column),
or `r1 + c1 = r2 + c2` (same anti-diagonal), or `r1 - c1 = r2 - c2`
(same main diagonal). Three integer keys, three boolean arrays, done.

**The size is fixed.** There is no `n`. The whole problem is a
constant-size search, which is why this sits in Introductory: the
skill being tested is writing a clean backtracker, not choosing an
asymptotically better one.

---

## 3. Brute force

**The honest first idea.** Enumerate every 8-element subset of the 64
squares and check each one for conflicts.

**Cost.** Time `O(C(64,8) · 8²)`, space `O(1)`.

```
C(64,8) = 4 426 165 368  ≈ 4.4 × 10⁹ subsets
each checked in ~28 pair tests
⇒ ~1.2 × 10¹¹ operations
Java does ~10⁸ simple ops/s ⇒ ~1200 s ⇒ TLE (limit 1.00 s)
```

**Read it as:** treating the board as an unordered subset problem is
roughly a thousand times over budget, so the very first structural
observation has to be made before writing any code.

- `C(64,8)` — the binomial coefficient, "64 choose 8"

**Second idea — one queen per row.** Fix a column for each of the
eight rows independently and validate at the end.

```
8⁸ = 16 777 216 column assignments
validation ~28 tests each ⇒ ~4.7 × 10⁸ ops ⇒ ~5 s ⇒ still TLE
```

**Read it as:** the row insight cuts the space by 264×, but building
a full assignment before testing it still wastes almost all the work.

**So the intended solution here IS brute force** — you just have to
test the constraint *as you place*, not after. That is backtracking,
and for this board it is not an optimisation for style points; it is
the difference between five seconds and a millisecond.

---

## 4. Optimal approach

Three conflict sets, indexed by the three attack keys:

```
        c=0  1   2   3   4   5   6   7
      ┌───┬───┬───┬───┬───┬───┬───┬───┐
 r=0  │   │   │   │   │ Q │   │   │   │   col[4]=true
      ├───┼───┼───┼───┼───┼───┼───┼───┤   d1[0+4]=true
 r=1  │   │ Q │   │   │ ✗ │   │   │   │   d2[0-4+7]=true
      ├───┼───┼───┼───┼───┼───┼───┼───┤
 r=2  │   │ ✗ │ * │ ✗ │ ✗ │ ✗ │   │   │
      ├───┼───┼───┼───┼───┼───┼───┼───┤
 r=3  │   │ ✗ │   │   │ ✗ │   │   │ ✗ │
      └───┴───┴───┴───┴───┴───┴───┴───┘
        ✗ = attacked      * = reserved

 key 1  col   = c              range 0..7    (8 slots)
 key 2  d1    = r + c          range 0..14  (15 slots)
 key 3  d2    = r - c + 7      range 0..14  (15 slots)
```

**Read it as:** every square on one anti-diagonal shares the same
`r + c`; every square on one main diagonal shares the same `r - c`.
Adding 7 to `r - c` shifts its range from `-7..7` up to `0..14` so it
can index a plain array.

- `d1` — anti-diagonal set, the "↙ ↗" direction
- `d2` — main diagonal set, the "↘ ↖" direction

**The algorithm.**

1. Read the eight input rows into a `char[8][8]`.
2. Call `place(0)`.
3. `place(r)`: if `r == 8`, one full placement survived — increment
   the counter and return.
4. Otherwise loop `c` from `0` to `7`. Skip `c` if the square is `*`,
   or if `col[c]`, `d1[r+c]` or `d2[r-c+7]` is already set.
5. Mark all three sets, recurse into `place(r+1)`, then **unmark all
   three**. That unmark is the whole of backtracking.

**Invariant.** On entry to `place(r)`, rows `0 … r-1` hold exactly one
queen each, no two of them attack each other, and the three boolean
arrays contain precisely the keys of those `r` queens — nothing more.

**Why it is fast.** Pruning at depth means a bad column choice at row
1 kills all `8⁶` assignments below it immediately. The unrestricted
8-queens tree visits about **2057 nodes** in total. Reserved squares
only prune further. The search finishes in well under a millisecond.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    static final int N = 8;
    static char[][] g = new char[N][];
    static boolean[] col = new boolean[N];
    static boolean[] d1 = new boolean[2 * N - 1];  // r + c
    static boolean[] d2 = new boolean[2 * N - 1];  // r - c + 7
    static int count = 0;

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        for (int r = 0; r < N; r++) {
            g[r] = br.readLine().trim().toCharArray();
        }
        place(0);
        System.out.println(count);
    }

    // place one queen in row r, then recurse into row r + 1
    static void place(int r) {
        if (r == N) { count++; return; }
        for (int c = 0; c < N; c++) {
            if (g[r][c] == '*') continue;
            int a = r + c, b = r - c + N - 1;
            if (col[c] || d1[a] || d2[b]) continue;
            col[c] = d1[a] = d2[b] = true;
            place(r + 1);
            col[c] = d1[a] = d2[b] = false;   // undo: backtrack
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict |
|---|---|---|---|
| All 8-subsets | `O(C(64,8)·64)` | `O(1)` | ~1200 s, TLE |
| Assign then check | `O(8⁸·64)` | `O(1)` | ~5 s, TLE |
| Backtracking | ~2057 nodes | `O(1)` | < 1 ms, AC |

The backtracking bound is `O(N!)` in the worst case for an `N×N`
board, but `N` is nailed to 8 here, so the honest statement is
"constant time with a small constant".

---

## 7. Gotchas

- **Reserved squares block standing, not attacking.** Do not write a
  ray-casting attack check that stops at a `*`. Two queens on the same
  diagonal conflict regardless of what lies between them.
- **`r - c` is negative.** Indices run `-7 … 7`. Add `N - 1 = 7`
  before touching the array, or you get an
  `ArrayIndexOutOfBoundsException` on the very first row.
- **Unmark all three sets on the way out.** Forgetting one — most
  often `d2` — gives a silently too-small answer. On the empty board
  a correct solver prints 92; test that before submitting.
- **`readLine()` can carry a trailing `\r`** if you paste Windows
  line endings into a local test. `.trim()` costs nothing and removes
  a class of confusing failures.
- **Do not `continue` past the `*` check without also testing the
  conflict sets.** A reserved square and an attacked square are two
  independent reasons to skip; both must be checked.

---

## 8. Interview angle

- **The probe is "why one queen per row?"** State it out loud before
  writing code. An interviewer who hears "eight queens, eight rows,
  pigeonhole" knows you will not write the subset enumeration.
- **The follow-up is the bitmask version.** Replace the three boolean
  arrays with three `int` masks and recurse on
  `int avail = ~(col | d1 | d2) & 0xFF;` picking the lowest set bit
  with `avail & -avail`. Same tree, no array indexing, and it is the
  standard answer to "make it faster".
- **The second follow-up is symmetry.** The 92 solutions form 12
  equivalence classes under the board's 8 symmetries. Ask whether they
  want distinct placements or distinct shapes — the reserved squares
  in *this* problem break the symmetry, so here you must count all 65.
- **Transfers to** LeetCode 51/52 (N-Queens), 37 (Sudoku Solver), and
  980 (Unique Paths III): identical skeleton of mark → recurse →
  unmark, differing only in what the conflict set stores.
