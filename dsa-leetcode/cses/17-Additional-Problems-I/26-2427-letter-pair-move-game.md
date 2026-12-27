# 26. Letter Pair Move Game

> **CSES 2427** · [Task page](https://cses.fi/problemset/task/2427)
> **Difficulty** ★★★★★ · **Pattern** Constructive puzzle, hole gadget
> **LeetCode cousin** none — pure CP
> **Harness** BufferedReader is fine

---

## 1. The problem

`2n` boxes stand in a row. Two **adjacent** boxes are empty; each other
box holds `A` or `B`, and each letter appears exactly `n−1` times. One
turn: pick two adjacent boxes that both hold letters and slide that
pair into the two empty boxes, **keeping their left-to-right order**.
Reach a position where every `A` comes before every `B`.

**Input** — line 1: `n`. Line 2: a string of `2n` characters over
`A`, `B`, `.` (a dot is an empty box).

**Output** — `k`, then `k` lines, each the whole board after that turn.
Any solution with `k ≤ 1000` is accepted. Print `-1` if none exists.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 100` |
| Letters | exactly `n−1` of each |
| Guarantee | a solution of `≤ 10n` turns exists, or none does |
| Time limit | 1.00 s |

**Example 1**

```
Input                Output
3                    2
AB..BA               ABBA..
                     A..ABB
```

Turn 1 slides the `BA` at boxes 5–6 into the hole at 3–4. Turn 2
slides the `BB` now at boxes 2–3 into the hole at 5–6, leaving
`A . . A B B` — reading only the letters, `AABB`. Sorted.

**Example 2**

```
Input                Output
3                    -1
ABAB..
```

---

## 2. What is really being asked

**Classification first.** This is a **constructive / reachability
puzzle**, not an algorithm you can name — it belongs beside
[14 — Construction Problems](../14-Construction-Problems/), and the
`-1` half of it is a plain graph search from
[04 — Graph Algorithms](../04-Graph-Algorithms/). There is no DP, no
greedy exchange argument, no data structure. It has one of the lowest
solve counts in this whole section, and the reason is that the useful
reformulation is not the one the statement suggests.

**The reformulation that unlocks it.** The statement makes it sound
like letters shuffle along the row. They do not: the pair leaves cells
`p, p+1` and lands in cells `q, q+1`, and **nothing else on the board
moves**. So a turn is exactly:

> swap the contents of the hole-domino with the contents of **any**
> other two adjacent filled cells, preserving order.

That is a 15-puzzle whose blank tile is a *domino* that can teleport to
any pair of adjacent tiles — and the blank-tile toolkit applies.

**And the answer is just a pattern.** `A` and `B` are
indistinguishable within their kind, so the goal is not a permutation —
it is "the `2n−2` filled cells, read left to right, spell
`A^(n−1) B^(n−1)`". A far weaker target than sorting distinct items,
which is why `10n` turns is so generous.

---

## 3. Brute force

The honest first idea: the position graph is **undirected** — every
turn is its own inverse, since after sliding the pair from `p` into `q`
the hole sits at `p`, and sliding it back restores the board. So BFS
from the start over all reachable positions and stop at the first
sorted one; nothing reachable ⇒ print `-1`.

**Cost.** A position is a choice of which `n−1` of the `2n−2` letter
slots hold `A`, times where the hole sits:

```
states(n) = C(2n−2, n−1) · (2n−1)

n = 5    →  70 · 9        = 630
n = 6    →  252 · 11      = 2 772
n = 100  →  about 4.5 × 10⁶⁰
```

**Read it as:** BFS is not "slow" at `n = 100`, it is physically
impossible — `4.5·10⁶⁰` states is more than the atom count of the
observable universe. Java does `~10⁸` states/s at best, so this dies
around `n = 12`.

**But do not throw the BFS away.** It is exactly right for small `n`
and it is the **only** thing that can ever answer `-1`. Keep it for
`n ≤ 5` (630 states) and construct for the rest.

---

## 4. Optimal approach

### 4.1 One turn, drawn honestly

```
 cells   1   2   3   4   5   6   7   8
       ┌───┬───┬───┬───┬───┬───┬───┬───┐
before │ B │ A │ ▒ │ ▒ │ A │ B │ B │ A │
       └───┴───┴─▲─┴─▲─┴─┬─┴─┬─┴───┴───┘
                 └───┼───┘   │  order kept: A then B
                     └───────┘
       ┌───┬───┬───┬───┬───┬───┬───┬───┐
after  │ B │ A │ A │ B │ ▒ │ ▒ │ B │ A │
       └───┴───┴───┴───┴───┴───┴───┴───┘
```

Cells 1, 2, 7, 8 never flinch. The hole and the chosen domino trade
places, and nothing else on the board is aware of it.

### 4.2 The small cases, which say who is stuck

`n = 2` — one `A`, one `B`, four cells. The only legal domino is *the
two letters themselves*, so they move as a rigid block and their order
can never change:

```
..BA  →  BA..  →  ..BA  →  …        forever
```

So `n = 2` is solvable **iff it already is sorted**. `n = 3` is the
first interesting size: of its 30 positions, exactly 10 are stuck, and
`ABAB..` is one of them. From `n = 4` upward a full BFS says every
single position is solvable, and the distance to a sorted board is only
about `n`:

```
n         2    3    4    5    6    7    8    9   10
unsolvable 3   10    0    0    0    0    0    0    0
BFS radius 0    4    5    5    6    7    8    9   10
```

**Read it as:** `-1` only ever happens for `n ≤ 3`, which the BFS
covers. Everything above needs a construction, not a search.

### 4.3 The gadget: three turns swap two dominoes

Let the hole sit at `H`; pick dominoes `P` and `Q` disjoint from each
other and from `H`:

```
turn 1   P → H      hole moves to P
turn 2   Q → P      hole moves to Q
turn 3   H → Q      hole comes home
```

After turn 3 the hole is back at `H`, `P`'s cells hold what `Q` held,
and `Q`'s cells hold what `P` held. **Three turns exchange any two
disjoint dominoes and leave the hole where it started** — so the
gadgets compose freely, with no bookkeeping between them.

Swapping `(i, i+1)` with `(r, r+1)` moves cell `i`'s letter to cell `r`
*and* cell `i+1`'s to cell `r+1`: two cell-swaps at once, enough to
drive a selection sort.

### 4.4 The construction

1. **Park the hole on the right**, at cells `2n−2, 2n−1` (0-indexed):
   one turn, or two in the single case where it straddles cell `2n−2`.
   The letters now fill cells `0 … 2n−3` with no gaps, so *every*
   adjacent pair there is a legal domino.
2. **Target**: cell `i` wants `A` for `i < a` and `B` otherwise, where
   `a = n−1`.
3. **Selection sort, left to right.** For `i = 0 … a−1`, if cell `i`
   holds `A`, skip. Otherwise find a donor cell `r ≥ i+2` holding `A`
   (preferring one whose neighbour `r+1` also matches what cell `i+1`
   wants, so one gadget fixes two cells) and swap `(i, i+1)` with
   `(r, r+1)`.
4. **Stop at `i = a`.** The `B` half needs no work: once cells
   `0 … a−1` all hold `A`, what remains is exactly the leftover
   multiset, which is all `B`.
5. **Relay, for the two cramped cases.** The donor search can fail only
   when the last usable `A` sits at cell `i+1` or at the very last cell
   `2n−3` — both are positions whose domino would overlap cell `i` or
   run off the board. Then use two gadgets: the first ferries that `A`
   to a roomy cell `z`, the second brings it home to cell `i`.

**Invariant.** After the loop body for index `i`, cells `0 … i` hold
their final letters and the hole is back at cells `2n−2, 2n−1`.

**Turn budget.** At most `a = n−1` fixes, three turns each, plus
parking and the rare relay. Measured over every position for `n ≤ 8`
and 60 000 random boards up to `n = 100`, the worst case is `3n − 2`
turns — `298` at `n = 100`, against a ceiling of `1000`.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Main {

    static char[] b;
    static List<String> log = new ArrayList<>();

    static int gap() {
        int i = 0;
        while (b[i] != '.') i++;
        return i;
    }

    // slide the letters at cells p,p+1 into the two empty cells
    static void mv(int p) {
        int g = gap();
        b[g] = b[p]; b[g + 1] = b[p + 1];
        b[p] = '.'; b[p + 1] = '.';
        log.add(new String(b));
    }

    // 3 turns: exchange two disjoint dominoes; hole ends at home
    static void swap2(int p, int r) {
        int g = gap();
        mv(p); mv(r); mv(g);
    }

    static boolean sorted(char[] c) {
        boolean sawB = false;
        for (char ch : c) {
            if (ch == 'B') sawB = true;
            else if (ch == 'A' && sawB) return false;
        }
        return true;
    }

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        String start = br.readLine().trim();
        StringBuilder sb = new StringBuilder();

        if (n <= 5) {                  // <= 630 states: just search
            List<String> path = bfs(start);
            if (path == null) { System.out.println(-1); return; }
            sb.append(path.size() - 1).append('\n');
            for (int i = 1; i < path.size(); i++)
                sb.append(path.get(i)).append('\n');
            System.out.print(sb);
            return;
        }

        b = start.toCharArray();
        int N = 2 * n, a = n - 1, last = N - 3;

        int g = gap();                 // park the hole on the right
        if (g != N - 2) {
            if (g <= N - 4) mv(N - 2);
            else { mv(N - 5); mv(N - 2); }
        }

        for (int i = 0; i < a; i++) {
            if (b[i] == 'A') continue;
            int pick = -1;
            for (int r = i + 2; r < last; r++) {
                if (b[r] != 'A') continue;
                char want = (i + 1 < a) ? 'A' : 'B';
                if (b[r + 1] == want) { pick = r; break; }
                if (pick < 0) pick = r;
            }
            if (pick >= 0) { swap2(i, pick); continue; }
            relay(i, last);            // no donor in reach: two hops
        }

        sb.append(log.size()).append('\n');
        for (String s : log) sb.append(s).append('\n');
        System.out.print(sb);
    }

    // ferry a cramped 'A' to a cell that cell i can legally reach
    static void relay(int i, int last) {
        for (int u = i + 1; u <= last; u++) {
            if (b[u] != 'A') continue;
            for (int off = 0; off <= 1; off++) {
                int d = u - off;
                if (d < 0 || d + 1 > last) continue;
                for (int z = i + 2; z < last; z++) {
                    if (!(d + 1 < z || z + 1 < d)) continue;
                    int zz = z + off;
                    if (zz < i + 2 || zz > last - 1) continue;
                    swap2(d, z);
                    swap2(i, zz);
                    return;
                }
            }
        }
    }

    // exhaustive search, only ever reached for n <= 5
    static List<String> bfs(String start) {
        Map<String, String> par = new HashMap<>();
        ArrayDeque<String> q = new ArrayDeque<>();
        par.put(start, null); q.add(start);
        String goal = null;
        while (!q.isEmpty()) {
            String u = q.poll();
            if (sorted(u.toCharArray())) { goal = u; break; }
            int g = u.indexOf('.');
            for (int i = 0; i + 1 < u.length(); i++) {
                if (u.charAt(i) == '.') continue;
                if (u.charAt(i + 1) == '.') continue;
                char[] c = u.toCharArray();
                c[g] = u.charAt(i); c[g + 1] = u.charAt(i + 1);
                c[i] = '.'; c[i + 1] = '.';
                String v = new String(c);
                if (!par.containsKey(v)) { par.put(v, u); q.add(v); }
            }
        }
        if (goal == null) return null;
        List<String> path = new ArrayList<>();
        for (String c = goal; c != null; c = par.get(c)) path.add(c);
        java.util.Collections.reverse(path);
        return path;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| BFS over all positions | `O(C(2n−2,n−1)·n²)` | same | dies past `n ≈ 12` |
| BFS for `n ≤ 5` only | `O(630 · n)` | `O(630 · n)` | instant, exact `-1` |
| Gadget construction | `O(n²)` | `O(n²)` | `≤ 3n` turns, instant |

The `O(n²)` is not the algorithm — it is printing the whole `2n`-cell
board once per turn: `100 · 200 · 3 = 60 000` characters.

---

## 7. Gotchas

- **`-1` is not a general case.** Only `n ≤ 3` can be unsolvable. If
  you reach for a parity invariant to decide it in general, you will
  burn the contest — there isn't one that fires for `n ≥ 4`.
- **The two dominoes in a swap must be disjoint from each other *and*
  from the hole.** Forgetting the second condition produces a move that
  reads fine on paper and silently corrupts the board.
- **Park the hole before you sort.** With the hole inside the letters,
  the pairs `(g−1, g)` and `(g+1, g+2)` are not dominoes, and every
  index computation in the selection sort grows a special case.
- **Do not print the move as a pair of indices.** CSES wants the whole
  board after each turn — append `new String(b)` inside the move helper
  so it is impossible to forget, and buffer it all in one
  `StringBuilder` (trap 2 in [00 — Java Toolkit](../00-Java-Toolkit.md)).

---

## 8. Interview angle

- **What is probed:** whether you re-describe a puzzle before attacking
  it. Everyone's first model is "letters shuffle"; the winning model is
  "the hole is a tile that swaps with a domino". The tell is whether
  you *draw the board* and notice the untouched cells stay put.
- **The follow-up they ask next:** *"prove your turn count is bounded"*
  — answer with the gadget: three turns per fixed cell, at most `n−1`
  cells to fix, hole invariant so the gadgets compose. That is a real
  proof, not a hand-wave, and it is what separates an accepted
  submission from a hopeful one.
- **Second follow-up:** *"when is it impossible?"* Show `n = 2`, where
  the two letters are welded into a rigid block, then say the honest
  thing: for `n ≥ 4` exhaustive search says never, so BFS the tiny
  cases rather than hunt an invariant that does not exist.
- **Transfer:** this is the reasoning style behind Sliding Puzzle (773)
  and Swap Adjacent in LR String (777) — model the move as a swap with
  a blank, find a composable gadget, then bound the move count. The
  gadget idea reappears every time you must *emit* a solution rather
  than count one.
