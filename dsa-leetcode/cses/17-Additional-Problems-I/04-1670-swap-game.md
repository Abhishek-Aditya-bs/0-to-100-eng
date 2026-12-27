# 04. Swap Game

> **CSES 1670** · [Task page](https://cses.fi/problemset/task/1670)
> **Difficulty** ★★★☆☆ · **Pattern** BFS over an implicit state graph
> **LeetCode cousin** Sliding Puzzle (773)
> **Harness** BufferedReader is fine

---

## 1. The problem

A `3×3` grid holds the numbers `1…9`, each exactly once. One move swaps
the contents of two squares that share an edge. Print the minimum
number of moves needed to reach

```
1 2 3
4 5 6
7 8 9
```

**Input** — three lines, three integers each.

**Output** — one integer: the minimum number of moves.

| Quantity | Bound |
|---|---|
| Grid | fixed `3×3` |
| Contents | a permutation of `1…9` |
| Distinct states | `9! = 362 880` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input        Output
2 1 3        4
7 5 9
8 4 6
```

Four swaps do it: `9↔6`, then `8↔4`, then `7↔4`, then `2↔1`. Every
intermediate grid is legal, and no three-move sequence works.

---

## 2. What is really being asked

**Classify it first: this is a shortest-path problem, and the grid is
scenery.** Nothing about rows and columns matters except which pairs of
squares are adjacent. The real object is a graph whose **vertices are
the `9!` arrangements** and whose **edges are the 12 legal swaps**.
That puts it in [04 — Graph Algorithms], next to the BFS problems — it
has nothing to do with the grid-walking problems it superficially
resembles.

**Every edge costs 1, so BFS is the algorithm.** No weights, no
Dijkstra. The only real work is naming a state so that "have I seen
this one?" is an array lookup.

**The size is the whole point.** `9! = 362 880` is tiny — a 2 MB
array. The space of *move sequences* is not: 12 moves available,
answers up to 16 deep, `12¹⁶ ≈ 1.8·10¹⁷`. The problem is easy the
moment you search states instead of sequences.

**Why no clever formula exists.** In one dimension, "minimum adjacent
swaps to sort" is exactly the inversion count. That closed form dies
here because the swap graph is 2-D — a vertical swap moves an element
three positions in row-major order, so the inversion-parity argument no
longer tracks the move count. Search is the intended answer.

---

## 3. Brute force

**The honest first idea.** Iterative deepening over move *sequences*:
try every sequence of 1 move, then every sequence of 2, and stop at the
first depth that reaches the goal.

**Cost.** Time `O(12^d)` where `d` is the answer, space `O(d)`.

```
branching factor = 12 legal swaps
deepest reachable state (verified by full BFS) = 16 moves
⇒ 12¹⁶ ≈ 1.8 × 10¹⁷ sequences
Java does ~10⁸ simple ops/s  ⇒  ~57 years  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the search tree is exponential in the answer depth even
though the search *graph* is small, because the same grid is reached
over and over down different paths. Memoising states collapses
`1.8·10¹⁷` into `362 880`.

- `12` — 6 horizontal plus 6 vertical adjacent pairs
- `d` — answer depth, at most 16 over all `9!` starts

**The half-fix that is still wrong.** Greedy — "always swap the pair
that cuts total Manhattan distance the most" — gets stuck. Half the
total Manhattan distance *is* a valid lower bound (one swap changes the
total by at most 2), so it makes a fine A\* heuristic; it is not a
valid greedy rule, because some optimal first moves make the bound
worse before they make it better.

---

## 4. Optimal approach

Number the squares row-major `0…8`. The 12 edges are fixed:

```
   ┌───┬───┬───┐          0 ── 1 ── 2
   │ 0 │ 1 │ 2 │          │    │    │
   ├───┼───┼───┤          3 ── 4 ── 5
   │ 3 │ 4 │ 5 │          │    │    │
   ├───┼───┼───┤          6 ── 7 ── 8
   │ 6 │ 7 │ 8 │
   └───┴───┴───┘      6 horizontal + 6 vertical = 12
```

**Read it as:** one move picks one of these 12 edges and exchanges the
two numbers sitting on its ends.

Run a plain BFS from the start arrangement. The layers grow and then
run out of room, because the whole graph is only `9!` vertices:

```
 layer 0      1 state      (the start)
 layer 1     12 states
 layer 2     88 states     (not 144 — paths already collide)
 layer 3    470 states
   …
 layer 9   83 000 states   ← the fattest layer
   …
 layer 16      1 state     ← 9 8 7 / 6 5 4 / 3 2 1
```

**Read it as:** the branching factor of 12 survives for exactly one
layer; after that, collisions dominate and the frontier is bounded by
the `362 880` vertices, not by `12ᵈ`. The single worst input is the
fully reversed grid, at 16 swaps.

**Step 1 — pack the state into one `long`.** Each square holds a value
in `1…9`, which fits in 4 bits. Nine squares fit in 36 bits.

```
state = Σ over cell k of  value(k) << (4·k)
```

**Read it as:** the grid becomes a single 36-bit integer, so a swap is
a handful of shifts and a comparison is one `==`.

- `k` — square index, `0…8` in row-major order
- `<<` — left shift; `4·k` is where square `k`'s nibble lives

**Step 2 — index `dist` by the permutation's rank, not by the packed
value.** The packed value ranges over `36` bits, far too wide for an
array. Instead use the **factorial number system**: the rank of a
permutation of `9` symbols is a number in `0 … 362 879`.

```
rank = Σ over i = 0..8 of  c_i · (8 − i)!
c_i  = how many of the values after position i are smaller
       than the value at position i
```

**Read it as:** at each position, count how many still-unused values
are smaller than the one you placed there; that digit multiplies the
factorial of the number of positions left.

- `c_i` — the Lehmer-code digit at position `i`, in `0 … 8−i`
- `(8−i)!` — arrangements of the remaining suffix

Computing `c_i` with a "values used so far" bitmask makes each rank
9 iterations of a `bitCount`, so ranking is effectively free.

**Step 3 — BFS.** Queue of packed `long`s, `int[362880] dist` filled
with `-1`, pop, generate the 12 neighbours, keep the unseen ones. Stop
when the goal pops.

**Invariant.** When a state is popped from the queue, `dist[rank]`
already holds the true minimum number of swaps from the start — the
standard BFS guarantee, valid because every edge has weight 1.

**A useful sanity fact.** Adjacent transpositions generate the whole
symmetric group `S₉`, so every one of the `362 880` arrangements is
reachable and the answer is never "impossible". Contrast the 15-puzzle,
where sliding moves reach only half the states.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static final int[] FACT =
            {1, 1, 2, 6, 24, 120, 720, 5040, 40320};
    static final int[][] EDGE = {
        {0, 1}, {1, 2}, {3, 4}, {4, 5}, {6, 7}, {7, 8},
        {0, 3}, {3, 6}, {1, 4}, {4, 7}, {2, 5}, {5, 8}
    };

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        long start = 0;
        int cell = 0;
        for (int r = 0; r < 3; r++) {
            StringTokenizer st =
                    new StringTokenizer(br.readLine());
            for (int c = 0; c < 3; c++) {
                long v = Long.parseLong(st.nextToken());
                start |= v << (4 * cell);
                cell++;
            }
        }
        long goal = 0;
        for (int k = 0; k < 9; k++) goal |= (long) (k + 1) << (4 * k);

        int[] dist = new int[362880];
        Arrays.fill(dist, -1);
        long[] queue = new long[362880];
        int head = 0, tail = 0;
        queue[tail++] = start;
        dist[rank(start)] = 0;

        while (head < tail) {
            long s = queue[head++];
            int d = dist[rank(s)];
            if (s == goal) {
                System.out.println(d);
                return;
            }
            for (int[] e : EDGE) {
                long t = swap(s, e[0], e[1]);
                int rt = rank(t);
                if (dist[rt] < 0) {
                    dist[rt] = d + 1;
                    queue[tail++] = t;
                }
            }
        }
    }

    // exchange the nibbles of cells a and b
    static long swap(long s, int a, int b) {
        int sa = 4 * a, sb = 4 * b;
        long va = (s >>> sa) & 15L;
        long vb = (s >>> sb) & 15L;
        s &= ~((15L << sa) | (15L << sb));
        return s | (vb << sa) | (va << sb);
    }

    // Lehmer rank of the permutation, 0 .. 362879
    static int rank(long s) {
        int r = 0, used = 0;
        for (int i = 0; i < 9; i++) {
            int v = (int) ((s >>> (4 * i)) & 15L) - 1;
            int smaller = Integer.bitCount(used & ((1 << v) - 1));
            r += (v - smaller) * FACT[8 - i];
            used |= 1 << v;
        }
        return r;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict |
|---|---|---|---|
| IDDFS over sequences | `O(12ᵈ)` | `O(d)` | `10¹⁷`, hopeless |
| BFS + `HashSet<String>` | `O(9!·12)` boxed | `O(9!)` | AC but ~0.5 s |
| BFS + packed + rank | `O(9!·12)` | `O(9!)` ints | ~0.05 s, AC |

The state count `9!` and the branching factor 12 are both constants, so
the real complexity is `O(1)` — a fixed `4.35·10⁶` edge relaxations no
matter what the input is.

---

## 7. Gotchas

- **Do not index `dist` by the packed 36-bit value.** It needs
  `2³⁶` slots. The Lehmer rank is what compresses `36` bits of packed
  state into the `362 880` values that actually occur.
- **`FACT` is indexed `FACT[8 - i]`, so it needs entries `0…8`** —
  nine entries, `{1,1,2,…,40320}`.
- **`(1 << v) - 1` with `v = 0` is `0`, which is correct** — nothing is
  smaller than the smallest. An off-by-one here corrupts the rank
  silently, and BFS then merges two distinct states.
- **`15L`, not `15`, in the mask.** `~(15 << sa)` with an `int` literal
  sign-extends and wipes the high nibbles of the `long`.
- **The answer can be `0`.** Test the goal when a state *pops*, before
  the neighbour loop, or an already-sorted input prints nothing.
- **One `readLine()` per row.** The input is three lines; pulling nine
  tokens from a single line's tokenizer throws.

---

## 8. Interview angle

- **The probe is "what is the graph?"** The interviewer wants to hear,
  unprompted, "vertices are board states, edges are moves, weights are
  1, therefore BFS" — before you write a line. The rest is encoding
  hygiene.
- **The follow-up is `4×4`.** `16! ≈ 2·10¹³` states kills BFS. Answer
  **bidirectional BFS** (meet in the middle, roughly `√` the states) or
  **IDA\*** with the half-Manhattan lower bound from §3. Knowing which
  bound is admissible is the real content of that follow-up.
- **The second follow-up: precompute everything.** The target is fixed,
  so one BFS *from the goal* fills a `362 880`-entry table and answers
  any board in `O(1)` — the right move for many queries.
- **Transfers to** LeetCode 773 (Sliding Puzzle — same BFS, `2×3`
  board, state encoded as a string), 854 (K-Similar Strings), and 127
  (Word Ladder) — all "implicit graph, unit edges, BFS".
