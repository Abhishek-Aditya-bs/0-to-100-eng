# 21. Grid Coloring I

> **CSES 3311** · [Task page](https://cses.fi/problemset/task/3311)
> **Difficulty** ★★☆☆☆ · **Pattern** Bipartite grid, split the palette
> **LeetCode cousin** Is Graph Bipartite? (785)
> **Harness** BufferedReader is fine

---

## 1. The problem

You are given an `n×m` grid where every cell holds one of the four
letters `A`, `B`, `C`, `D`. Recolour **every** cell so that:

1. each cell's new letter **differs from its own old letter**, and
2. no two orthogonally adjacent cells share a letter.

Print any grid that satisfies both rules, or `IMPOSSIBLE`.

**Input** — first line `n m`. Then `n` lines of `m` letters.

**Output** — `n` lines of `m` letters, any valid answer. `IMPOSSIBLE`
if none exists.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 500` |
| Cells | up to `250 000` |
| Alphabet | `A`, `B`, `C`, `D` — exactly 4 |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
3 4          CDCD
AAAA         DCDC
BBBB         ABAB
CCDD
```

Check the top-left cell: old `A`, new `C` — rule 1 holds. Its right
neighbour is `D` and its down neighbour is `D`, both different from
`C` — rule 2 holds. Every other cell checks out the same way. This
solution's output differs from the sample and is equally correct.

---

## 2. What is really being asked

**Two constraints of completely different shapes are stacked on one
grid, and the trick is to satisfy one of them structurally so the
other becomes trivial.**

**Constraint 2 is graph colouring on a grid graph.** Vertices are
cells, edges join orthogonal neighbours. That graph is **bipartite**:
colour cells by the parity of `i + j` and every edge joins an even
cell to an odd cell, exactly like a chessboard.

**Constraint 1 is local and has nothing to do with neighbours.** It
only says "not what was there before" — a single forbidden letter per
cell, independent of everything else.

**So split the palette in half along the bipartition.** Give every
even cell a letter from `{A, B}` and every odd cell a letter from
`{C, D}`. Adjacent cells now draw from **disjoint** pools, so
constraint 2 is satisfied automatically and permanently. Each cell
still has two free choices, and constraint 1 forbids at most one of
them — so a legal choice always exists.

**Therefore `IMPOSSIBLE` never happens.** The statement offers it, and
it is a decoy. Being able to say *why* it is a decoy in one sentence
is the point of the problem.

---

## 3. Brute force

**The honest first idea.** Walk the cells in row-major order and, at
each cell, try `A`, `B`, `C`, `D` in turn; keep the first letter that
differs from the old letter, from the already-fixed left neighbour,
and from the already-fixed upper neighbour. Backtrack if nothing fits.

**Cost.** Time `O(4^(nm))` in the worst case, space `O(nm)`.

```
n = m = 500  ⇒  nm = 250 000 cells
a blind backtracker faces 4^250000 colourings
Java does ~10⁸ ops/s ⇒ the number has ~150 000 digits ⇒ hopeless
```

**Read it as:** the exponential bound is what you would quote if the
search could actually branch — but on this problem it never does.

- `4^(nm)` — four letter choices at each of `nm` cells

**Why the backtracker never backtracks.** When you reach a cell, at
most **three** letters are forbidden: its old letter, its left
neighbour's new letter, and its upper neighbour's new letter. Three
forbidden out of four available means **at least one always remains**.
By pigeonhole the greedy scan succeeds at every cell, so the search
tree is a single path and the true cost is `O(4·nm)` — about `10⁶`
steps, well under the limit.

**So brute force IS the intended solution here**, in the precise sense
that a left-to-right greedy with no lookahead is already correct and
already fast. §4 does not make it faster; it makes it *provable* and
removes the dependency on neighbours entirely.

**The naive-but-worse variant, for contrast.** Colour the grid to
satisfy rule 2 only (a plain chessboard of two letters), then walk it
repairing cells that violate rule 1. Each repair can break a
neighbour, so the process has **no termination bound** — it is the
local-search trap that constructive problems are designed to punish.

---

## 4. Optimal approach

Two pictures. First, the bipartition:

```
      j=0  1   2   3
    ┌───┬───┬───┬───┐
i=0 │ ● │ ○ │ ● │ ○ │   ● = (i+j) even  → pool {A, B}
    ├───┼───┼───┼───┤   ○ = (i+j) odd   → pool {C, D}
i=1 │ ○ │ ● │ ○ │ ● │
    ├───┼───┼───┼───┤   every edge joins a ● to a ○,
i=2 │ ● │ ○ │ ● │ ○ │   so the pools never touch
    └───┴───┴───┴───┘
```

**Read it as:** on a chessboard no two squares of the same colour
share an edge, so assigning each colour class its own private pair of
letters makes an adjacency violation impossible by construction.

Second, the per-cell decision — a four-row lookup table, no
neighbours consulted:

```
  parity        old letter      new letter
  ──────        ──────────      ──────────
  even (●)          A                B
  even (●)       B, C, D             A
  odd  (○)          C                D
  odd  (○)       A, B, D             C
```

**Read it as:** inside its own pool each cell has two candidates and
at most one is banned, so pick the other; if neither is banned, pick
the first.

**The algorithm.**

1. Read `n`, `m`, then the `n` rows as strings.
2. For each cell `(i, j)` compute `p = (i + j) & 1`.
3. If `p == 0`, emit `'B'` when the old letter is `'A'`, else `'A'`.
4. If `p == 1`, emit `'D'` when the old letter is `'C'`, else `'C'`.
5. Append the row to one `StringBuilder`; print it once at the end.

**Invariant.** Every emitted cell with `(i + j)` even lies in `{A, B}`
and every cell with `(i + j)` odd lies in `{C, D}`, and no emitted
letter equals the letter that was there before.

**Why the invariant finishes the proof.** Adjacency: neighbours differ
in `i + j` by exactly 1, so their parities differ, so their pools are
disjoint, so their letters differ. Self-difference: the rule in steps
3 and 4 tests the old letter directly. Both rules hold, for every
input, so `IMPOSSIBLE` is unreachable.

**Bonus property.** The decision depends only on `(i, j)` and the old
letter — never on another output cell. The whole grid could be
recoloured in parallel, one thread per cell, with no synchronisation.
The greedy of §3 cannot say that.

---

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
        int n = Integer.parseInt(st.nextToken());
        int m = Integer.parseInt(st.nextToken());

        StringBuilder sb = new StringBuilder((m + 1) * n);
        for (int i = 0; i < n; i++) {
            String row = br.readLine();
            for (int j = 0; j < m; j++) {
                char old = row.charAt(j);
                // even cells draw from {A,B}, odd cells from {C,D}
                if (((i + j) & 1) == 0) {
                    sb.append(old == 'A' ? 'B' : 'A');
                } else {
                    sb.append(old == 'C' ? 'D' : 'C');
                }
            }
            sb.append('\n');
        }
        System.out.print(sb);
        System.out.flush();
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at 500×500 |
|---|---|---|---|
| Repair loop | unbounded | `O(nm)` | may never terminate |
| Greedy + backtrack | `O(4·nm)` | `O(nm)` | ~10⁶ ops, AC |
| Parity pools | `O(nm)` | `O(m)` | ~2.5·10⁵ ops, AC |

The parity version keeps only the current input row in memory instead
of the whole output grid, so its working set is `O(m)` beyond the
output buffer. At these bounds that is a detail, not a necessity.

---

## 7. Gotchas

- **`IMPOSSIBLE` is a decoy — but only because there are four letters
  and the grid is bipartite.** With three letters the construction
  breaks (`{A,B}` and `{C}` leaves odd cells with no alternative to
  `C`), and a cell already holding `C` would be stuck. Know which fact
  is doing the work before you delete the branch.
- **Do not `trim()` the input rows and then index them.** Trimming is
  harmless here, but the safe habit is to read the row and index only
  `j < m`, which ignores a trailing `\r` from Windows line endings
  without touching the payload.
- **Read `n` and `m` with a tokenizer, not two `readLine` calls.**
  They are on the same line; a second `readLine` would silently eat
  the first grid row.
- **`old` reads like a keyword but is a legal Java identifier.** If it
  bothers you, rename it — just do not rename it to `char`.
- **This is a checker-judged problem.** Your grid will not match the
  sample byte for byte. Verify locally by re-reading your own output
  and asserting both rules, never by `diff` against the sample.
- **`n = 1` or `m = 1` still works.** A single row is a path graph,
  still bipartite, and the same parity rule applies unchanged.

---

## 8. Interview angle

- **The probe is "is this graph bipartite, and can you exploit it?"**
  Saying "grid graphs are bipartite by `i + j` parity" in the first
  thirty seconds is the whole signal. Everything after it is
  bookkeeping.
- **The follow-up is the counting argument.** "Why can you always
  choose?" — three forbidden letters, four available, pigeonhole. Have
  the number `3 < 4` on your lips; it generalises instantly to "a
  graph of maximum degree `Δ` is greedily `(Δ+1)`-colourable", which
  is the classic result they are fishing for.
- **The sharp follow-up is three letters.** With `{A, B, C}` and the
  must-change rule, the answer is *not* always possible — pin down
  when it fails and you have shown you understand which slack the
  fourth letter was buying.
- **Transfers to** LeetCode 785 (Is Graph Bipartite?), 886 (Possible
  Bipartition), and 1349 (Maximum Students Taking Exam) — all three
  start by two-colouring a grid or graph and letting the structure do
  the constraint checking.
