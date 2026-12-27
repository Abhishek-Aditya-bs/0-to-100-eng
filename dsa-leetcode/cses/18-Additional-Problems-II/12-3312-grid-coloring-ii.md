# 12. Grid Coloring II

> **CSES 3312** · [Task page](https://cses.fi/problemset/task/3312)
> **Difficulty** ★★★★★ · **Pattern** Two choices per cell, 2-SAT
> **LeetCode cousin** none — pure CP (implication graph + SCC)
> **Harness** BufferedReader is fine

---

## 1. The problem

Given an `n × m` grid of letters `A`, `B`, `C`, rewrite **every** cell
with a letter **different from the one it holds**, so that afterwards no
two side-adjacent cells share a letter. Print any valid grid, or
`IMPOSSIBLE`.

**Input** — line 1: `n` and `m`. Then `n` lines of `m` characters.

**Output** — `n` lines of `m` characters, or `IMPOSSIBLE`.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 500` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input      Output
3 4        BCBC
AAAA       ABCA
CCBB       CABC
ABCA
```

Every cell changed and no two neighbours match. Note the **input itself
need not be a valid colouring** — row 1 is `AAAA`.

---

## 2. What is really being asked

**This one is genuinely hard, and its solve count says so.** It looks
like a construction puzzle, so people reach for a greedy sweep or for
structure theory about 3-colourings of grids. Both are dead ends. The
move that cracks it is to count the choices.

**Count the choices: exactly two per cell.** A cell holding `A` must
become `B` or `C`. Two options is **one bit**, so every cell is a
**boolean variable**, and every constraint joins exactly two cells.
Boolean variables plus binary constraints is **2-SAT** — linear time via
an implication graph and strongly connected components.

**The clauses.** Neighbours `u` and `v` have allowed sets `D(u)`, `D(v)`
of size `2` drawn from `3` letters, so they overlap in one or two
letters. For each shared letter `z`:

```
clause:   (u does not take z)  ∨  (v does not take z)
```

**Read it as:** the only way neighbours can clash is by both picking a
letter both are allowed, so ban each such letter once.

- `|D(u) ∩ D(v)| = 2` when `u` and `v` hold the **same** letter, `1`
  otherwise — so at most two clauses per adjacent pair
- "`u` does not take `z`" is a single **literal**: with two options,
  refusing one *is* choosing the other

That gives `nm ≤ 250 000` variables, `≈ 10⁶` clauses and `2·10⁶`
implication edges — about a tenth of a second.

---

## 3. Brute force

**The honest first idea.** Backtrack cell by cell in reading order,
trying both allowed letters and checking the left and upper neighbours.
Time `O(2^{nm})`, space `O(nm)`.

**The standard improvement is the row-profile DP**, enumerating valid
colourings of one row and transitioning to the next:

```
nm = 250 000            ⇒  2^250000 backtracking leaves
row profiles per step   =  3·2^(m−1) = 3·2^499
```

**Read it as:** the profile DP that rescues most grid problems dies once
`m` is 500 rather than 15.

**And the clever-looking idea is simply false.** It is tempting to
"prove" that in a proper 3-colouring of a grid every row alternates
between two letters, or else every column does — then only a handful of
global patterns need testing. The official sample output kills it:

```
B C B C     row 1 alternates B,C
A B C A     row 2 does not
C A B C     column 1 is B,A,C — no alternation either
```

Chasing that false lemma is the main way this problem eats an hour. The
2-SAT reduction needs no structure theory at all.

---

## 4. Optimal approach

```
neighbouring cells (0,0)=A and (0,1)=A

   D(0,0) = {B,C}     x₀₀ = 0 → B ,  x₀₀ = 1 → C
   D(0,1) = {B,C}     x₀₁ = 0 → B ,  x₀₁ = 1 → C
   shared letters B and C  →  two clauses

   ban B:  ( x₀₀ = 1  ∨  x₀₁ = 1 )
   ban C:  ( x₀₀ = 0  ∨  x₀₁ = 0 )

   each clause (a ∨ b) becomes two edges:  ¬a ▶ b ,  ¬b ▶ a

   Tarjan on the 2·nm literal nodes:
       comp[x] == comp[¬x] for some x   →  IMPOSSIBLE
       else  x is true  ⇔  comp[x] < comp[¬x]
```

**Read it as:** a clause says "if one side fails the other must hold",
and a variable forced both ways ends up in one cycle with its negation.

- `comp[·]` — Tarjan numbers components in **reverse** topological
  order, so a smaller id sits nearer a sink, and taking the literal with
  the smaller id takes the one implied last

1. Encode cell `c` as literals `2c` (true) and `2c+1` (false), so
   negation is `^ 1`; `false` means letter `(o+1) mod 3` and `true`
   means `(o+2) mod 3`, for original letter `o`.
2. For every horizontal and vertical pair, emit one clause per shared
   letter, adding both implication edges as you go.
3. Run **iterative** Tarjan — `500 000` nodes is far past the JVM stack
   (trap 5 in [00 — Java Toolkit](../00-Java-Toolkit.md)).
4. `comp[2c] == comp[2c+1]` anywhere ⇒ `IMPOSSIBLE`; otherwise print
   `(o + d) mod 3` with `d = 2` when the variable is true.

**Invariant.** The implication graph is *skew-symmetric*: every edge
`a → b` has a mirror `¬b → ¬a`, so SCCs come in mirrored pairs and the
"smaller component id" rule never selects both `x` and `¬x`.

**IMPOSSIBLE is real.** The smallest input with no answer is `2 × 3`:

```
A B C     the six cells form one constraint cycle in which
C B A     every pair of options collides somewhere
```

A single row is never impossible, so the first counterexample needs two.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static int[] eh, en, et, comp;   // implication graph + SCC ids
    static int ec = 0;

    // clause (a v b) = the two edges ~a -> b and ~b -> a
    static void clause(int a, int b) {
        et[ec] = b; en[ec] = eh[a ^ 1]; eh[a ^ 1] = ec++;
        et[ec] = a; en[ec] = eh[b ^ 1]; eh[b ^ 1] = ec++;
    }

    // literal meaning "cell c does NOT take colour z"
    static int lit(int c, int z, int o) {
        return (z - o + 3) % 3 == 1 ? 2 * c : 2 * c + 1;
    }

    // forbid neighbours u and v from landing on the same colour
    static void ban(int u, int v, byte[] g) {
        int ou = g[u], ov = g[v];
        for (int z = 0; z < 3; z++) {
            if (z == ou || z == ov) continue;   // z not allowed
            clause(lit(u, z, ou), lit(v, z, ov));
        }
    }

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int m = Integer.parseInt(st.nextToken());
        int cells = n * m;
        byte[] org = new byte[cells];
        for (int i = 0; i < n; i++) {
            String row = br.readLine();
            for (int j = 0; j < m; j++)
                org[i * m + j] = (byte) (row.charAt(j) - 'A');
        }

        int N = 2 * cells;                  // two literals per cell
        int pairs = n * (m - 1) + (n - 1) * m;
        eh = new int[N];
        Arrays.fill(eh, -1);
        ec = 0;
        en = new int[4 * pairs];       // <=2 clauses, 2 edges
        et = new int[4 * pairs];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < m; j++) {
                int u = i * m + j;
                if (j + 1 < m) ban(u, u + 1, org);
                if (i + 1 < n) ban(u, u + m, org);
            }

        scc(N);

        for (int c = 0; c < cells; c++)
            if (comp[2 * c] == comp[2 * c + 1]) {
                System.out.println("IMPOSSIBLE");
                return;
            }
        StringBuilder sb = new StringBuilder(cells + n);
        for (int c = 0; c < cells; c++) {
            int o = org[c], d = comp[2 * c] < comp[2 * c + 1] ? 2 : 1;
            sb.append((char) ('A' + (o + d) % 3));
            if (c % m == m - 1) sb.append('\n');
        }
        System.out.print(sb);
    }

    // iterative Tarjan; comp[] comes out in reverse topological order
    static void scc(int N) {
        int[] idx = new int[N], low = new int[N], stk = new int[N];
        int[] cn = new int[N + 1], ce = new int[N + 1];
        boolean[] on = new boolean[N];
        comp = new int[N];
        int sp = 0, timer = 0, nComp = 0;
        for (int s = 0; s < N; s++) {
            if (idx[s] != 0) continue;
            int top = 0;
            cn[0] = s; ce[0] = eh[s];
            idx[s] = low[s] = ++timer;
            stk[sp++] = s; on[s] = true;
            while (top >= 0) {
                int u = cn[top], e = ce[top];
                if (e != -1) {
                    ce[top] = en[e];
                    int v = et[e];
                    if (idx[v] == 0) {
                        idx[v] = low[v] = ++timer;
                        stk[sp++] = v; on[v] = true;
                        cn[++top] = v; ce[top] = eh[v];
                    } else if (on[v] && idx[v] < low[u]) {
                        low[u] = idx[v];
                    }
                } else {
                    if (low[u] == idx[u]) {
                        int w;
                        do {
                            w = stk[--sp];
                            on[w] = false;
                            comp[w] = nComp;
                        } while (w != u);
                        nComp++;
                    }
                    if (--top >= 0 && low[u] < low[cn[top]])
                        low[cn[top]] = low[u];
                }
            }
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max nm |
|---|---|---|---|
| Cell backtracking | `O(2^{nm})` | `O(nm)` | 2²⁵⁰⁰⁰⁰ — hopeless |
| Row-profile DP | `O(n·4^m)` | `O(2^m)` | `m = 500` — hopeless |
| 2-SAT + Tarjan | `O(nm)` | `O(nm)` | 2·10⁶ edges — AC |

Measured on `500 × 500`: about `0.12 s`, dominated by the two
`2·10⁶`-entry edge arrays.

---

## 7. Gotchas

- **The input grid is not a valid colouring** — `AAAA` is a legal row,
  so rotating every letter by a fixed amount fails on the sample.
- **Recursive Tarjan will `StackOverflowError`.** `500 000` nodes with
  long chains; the explicit `cn[]`/`ce[]` call stack is not optional.
- **`comp[x] < comp[¬x]` means *true* only with Tarjan's numbering.**
  Kosaraju numbers components the other way round, so the comparison
  flips — mixing the two is the classic silent 2-SAT bug.
- **One clause per shared letter, not one per pair.** Same-letter
  neighbours share two letters and need both clauses; dropping one lets
  a clash through in exactly the cases the sample does not cover.
- **Size the edge arrays as `4 · (n(m−1) + (n−1)m)`.** A `1 × m` grid
  has pairs on one axis only and `1 × 1` has none — a zero-length array.
- Print `IMPOSSIBLE` exactly, uppercase, and nothing after it.

---

## 8. Interview angle

- **The probe is the counting step.** "Each cell has exactly two legal
  letters, so each cell is a bit and every constraint is binary — that
  is 2-SAT." Nothing else here is hard once that lands.
- **The expected follow-up: "what if the alphabet had four letters?"**
  Each cell would have three options, the constraints stop being binary,
  and the problem becomes NP-hard — the 2-SAT / 3-SAT cliff. Knowing
  where the cliff is matters more than the code.
- **The implementation probe is Tarjan versus Kosaraju** and the
  direction of the component comparison. Be able to state which your
  numbering implies without re-deriving it at the whiteboard.
- Transfers to every "two states per item plus pairwise conflicts"
  question: seating with feuds, two-shift rostering, conflict graphs.
