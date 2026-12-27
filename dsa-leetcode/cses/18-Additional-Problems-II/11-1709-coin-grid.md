# 11. Coin Grid

> **CSES 1709** · [Task page](https://cses.fi/problemset/task/1709)
> **Difficulty** ★★★★☆ · **Pattern** Bipartite matching, König cover
> **LeetCode cousin** Min Ops to Remove Adjacent Ones in Matrix (2123)
> **Harness** BufferedReader is fine

---

## 1. The problem

An `n × n` grid has coins in some squares. One move picks a **row or a
column** and removes every coin on it. Remove all coins in the minimum
number of moves, and print the moves.

**Input** — line 1: `n`. Then `n` lines of `n` characters, `.` for an
empty square and `o` for a coin.

**Output** — first `k`, the minimum number of moves. Then `k` lines,
each `1 y` for row `y` or `2 x` for column `x`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 100` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
3            2
..o          1 2
o.o          2 3
...
```

Row `2` clears the coins at `(2,1)` and `(2,3)`; column `3` clears the
one at `(1,3)`. One move cannot work, so `2` is minimum. Any minimum
set of moves is accepted.

---

## 2. What is really being asked

**Classification first.** Build a bipartite graph: **left vertices are
rows, right vertices are columns, and every coin is an edge**. A move is
"choose a vertex"; a coin is covered when one of its two endpoints is
chosen. So the task is **minimum vertex cover of a bipartite graph** —
and by **König's theorem** that equals **maximum matching**.

**Why the graph view is forced on you.** The grid is `100 × 100`, so
there are up to `10⁴` coins but only `200` possible moves. The moment
you stop thinking "which coins do I delete" and start thinking "which
of the 200 lines do I buy", the structure is a covering problem, and a
covering problem whose elements each touch exactly two sets is a graph.

**Minimum vertex cover is NP-hard in general** — that is the sentence to
have ready. It is polynomial **here** only because the graph is
bipartite, which a grid guarantees: a coin always joins a row to a
column, never a row to a row.

**The easy half of König is the lower bound.** Take any matching: its
edges pairwise share no row and no column, so no single line covers two
of them, and every cover needs at least `|M|` lines. The content of the
theorem is that `|M|` lines always **suffice**, and the proof is a
construction you can code.

---

## 3. Brute force

**The honest first idea.** Every subset of the `2n` lines is a
candidate; test them shortest-first.

**Cost.** Time `O(2^{2n} · n²)`, space `O(n²)`.

```
n = 100  ⇒  2^200 subsets
Java does ~10⁸ subsets/s  ⇒  ~10⁴⁵ years  ⇒  hopeless
```

**The tempting fix is greedy** — repeatedly take the line holding the
most remaining coins. It is the standard set-cover approximation, and it
is **wrong** here. Take

```
o o .          rows 1 and 2 cover everything  →  optimum 2
o . o
. . .
```

Column `1` holds two coins, tying the best row, so a greedy that breaks
ties toward columns takes column `1`, is left with `(1,2)` and `(2,3)`
in different rows and different columns, and pays `3`.

**Read it as:** greedy set cover is only a `ln`-factor approximation,
and this problem demands the exact optimum, so the bipartite structure
has to be used rather than ignored.

---

## 4. Optimal approach

```
grid           bipartite edges (coin = edge)
. . o          r1 — c3
o . o          r2 — c1 ,  r2 — c3
. . .          r3 — (none)

maximum matching M, size 2:    r1 = c3      r2 = c1

unmatched rows      U = { r3 }
alternating reach   Z = { r3 }   (r3 has no edges to follow)

cover = (rows ∖ Z) ∪ (cols ∩ Z)
      = { r1, r2 } ∪ { }   →  k = 2, print "1 1" and "1 2"
```

**Read it as:** keep every row that an augmenting search could **not**
reach, and every column that it could; that set is a cover, and its size
is exactly `|M|`.

1. **Match.** Run Kuhn's algorithm: for each row, depth-first search for
   an augmenting path, flipping matched and unmatched edges along it.
   `n` searches over `n²` edges.
2. **Mark.** Let `Z` be everything reachable from the **unmatched rows**
   by alternating paths — leave a row along a **non-matching** edge,
   leave a column along its **matching** edge.
3. **Cover.** Output rows **not** in `Z` and columns **in** `Z`.
4. Print `k = |cover| = |M|`, then `1 y` per row and `2 x` per column,
   converting to 1-based indices.

**Why the output is a cover.** Suppose a coin `(r, c)` were missed: then
`r ∈ Z` and `c ∉ Z`. But every edge leaving a row of `Z` puts its column
into `Z` — unless that edge is `r`'s own matching edge, in which case
`r` was entered *from* `c`, so `c ∈ Z` anyway. Contradiction.

**Why the size is `|M|`.** Every chosen row is matched (unmatched rows
are in `Z` by definition) and every chosen column is matched (a column
in `Z` is reached along a non-matching edge, and if it were unmatched
that path would be augmenting, contradicting maximality). No matching
edge is counted twice: it cannot have both a row outside `Z` and a
column inside `Z`, since a column in `Z` forces its partner row into `Z`.

**Invariant.** After processing row `r`, the matching restricted to rows
`1…r` is maximum — Kuhn never decreases the matching size.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static int n;
    static boolean[][] coin;
    static int[] mL, mR;        // row->col and col->row, -1 if free
    static boolean[] used;      // columns tried in this augmentation
    static boolean[] visL, visR;

    // Kuhn: try to find an augmenting path starting at row r
    static boolean augment(int r) {
        for (int c = 0; c < n; c++) {
            if (!coin[r][c] || used[c]) continue;
            used[c] = true;
            if (mR[c] == -1 || augment(mR[c])) {
                mR[c] = r;
                mL[r] = c;
                return true;
            }
        }
        return false;
    }

    // alternating walk from an unmatched row
    static void walk(int r) {
        visL[r] = true;
        for (int c = 0; c < n; c++) {
            if (!coin[r][c] || c == mL[r] || visR[c]) continue;
            visR[c] = true;                 // reached by a free edge
            if (mR[c] != -1) walk(mR[c]);   // leave via its match
        }
    }

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringBuilder all = new StringBuilder();
        for (String s; (s = br.readLine()) != null; )
            all.append(s).append('\n');
        StringTokenizer st = new StringTokenizer(all.toString());
        n = Integer.parseInt(st.nextToken());
        coin = new boolean[n][n];
        for (int i = 0; i < n; i++) {
            String row = st.nextToken();
            for (int j = 0; j < n; j++)
                coin[i][j] = row.charAt(j) == 'o';
        }

        mL = new int[n]; mR = new int[n];
        Arrays.fill(mL, -1); Arrays.fill(mR, -1);
        int size = 0;
        for (int r = 0; r < n; r++) {
            used = new boolean[n];
            if (augment(r)) size++;
        }

        visL = new boolean[n]; visR = new boolean[n];
        for (int r = 0; r < n; r++)
            if (mL[r] == -1 && !visL[r]) walk(r);

        StringBuilder sb = new StringBuilder();
        sb.append(size).append('\n');
        for (int r = 0; r < n; r++)
            if (!visL[r]) sb.append("1 ").append(r + 1).append('\n');
        for (int c = 0; c < n; c++)
            if (visR[c]) sb.append("2 ").append(c + 1).append('\n');
        System.out.print(sb);
    }
}
```

Slurping the whole input into a `StringTokenizer` sidesteps stray blank
lines: every token is either `n` or one full grid row.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All line subsets | `O(4ⁿ n²)` | `O(n²)` | 2²⁰⁰ — hopeless |
| Greedy max line | `O(n³)` | `O(n²)` | fast, **not optimal** |
| Kuhn + König | `O(n³)` | `O(n²)` | 10⁶ ops — AC |

`O(V · E)` with `V = n` rows and `E = n²` coins is `n³ = 10⁶`. Hopcroft-
Karp would give `O(E √V) = 10⁵`, which this `n` does not need.

---

## 7. Gotchas

- **Print the cover, not the matching.** The matched **edges** are coins,
  not moves. A solution that prints `|M|` correct-looking lines taken
  from the matching pairs fails: `r1 = c3` does not tell you whether to
  buy the row or the column.
- **`used[]` is reset per augmentation; `visL/visR` are reset once.**
  Sharing one array between the two phases is the classic bug — Kuhn
  needs a fresh visited set for every start row.
- **Do not skip the `c == mL[r]` test in `walk`.** Leaving a row by its
  own matching edge makes every column reachable and the "cover" becomes
  all `n` columns.
- **Output is 1-based** and the tag comes first: `1 y` is a row, `2 x`
  is a column. Swapping the tags is an instant wrong answer.
- **`k = 0` is legal** — a grid with no coins prints a single `0`.
- Recursion depth is at most `n = 100` here, so trap 5 in
  [00 — Java Toolkit](../00-Java-Toolkit.md) does not bite; at
  `n = 10⁵` this same code would need an explicit stack.

---

## 8. Interview angle

- **The probe is naming the theorem.** "Coins are edges, moves are
  vertices, so this is minimum vertex cover; the graph is bipartite, so
  König says it equals maximum matching." Say that and the rest is
  implementation.
- **The expected follow-up: "give me the actual lines, not the count."**
  That is the alternating-reachability construction above, and it is the
  part most candidates have never written.
- **The harder follow-up: maximum independent set.** Its complement is a
  minimum vertex cover, so the answer is `2n − |M|` on the same graph —
  and on general graphs both become NP-hard, which is worth saying out
  loud.
- Transfers to LeetCode 2123 and to every "assign tasks to workers"
  question: the same Kuhn loop, different narration.
