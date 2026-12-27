# 20. Knight Moves Grid

> **CSES 3217** · [Task page](https://cses.fi/problemset/task/3217)
> **Difficulty** ★★☆☆☆ · **Pattern** Single-source BFS on an implicit grid
> **LeetCode cousin** Minimum Knight Moves (1197)
> **Harness** FastIO required

---

## 1. The problem

There is a knight on an `n×n` chessboard. For **every** square, print
the minimum number of knight moves needed to reach the **upper-left**
corner from that square.

A knight moves in an L: two squares along one axis and one along the
other, eight targets in all, and it may not leave the board.

**Input** — one line with the integer `n`.

**Output** — `n` lines of `n` integers: the move count for each
square, in row-major order.

| Quantity | Bound |
|---|---|
| `n` | `4 ≤ n ≤ 1000` |
| Squares | up to `10⁶` |
| Largest answer | 667 at `n = 1000` (measured) |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input   Output
8       0 3 2 3 2 3 4 5
        3 4 1 2 3 4 3 4
        2 1 4 3 2 3 4 5
        3 2 3 2 3 4 3 4
        2 3 2 3 4 3 4 5
        3 4 3 4 3 4 5 4
        4 3 4 3 4 5 4 5
        5 4 5 4 5 4 5 6
```

The corner itself costs `0`. Its eight neighbours-at-distance-1 are
`(1,2)` and `(2,1)`, and the printed grid shows `1` at exactly those
two cells. The square directly right of the corner, `(0,1)`, needs
**3** moves — a knight cannot step one square sideways.

---

## 2. What is really being asked

**Every "minimum number of moves" question on an unweighted graph is
breadth-first search in a costume.** Here the graph is never built:
the vertices are the `n²` squares and the edges are implied by the
eight knight offsets. You walk the graph by arithmetic.

**The trap is the phrase "for every square".** Read literally it asks
for `n²` shortest-path queries. But knight moves are **symmetric** —
if a knight can go from `u` to `v` it can go from `v` to `u` — so the
graph is undirected and `dist(square → corner) = dist(corner →
square)`. That flips `n²` searches into one: a single BFS rooted at
the corner labels every square in one sweep. Everything after that
sentence is I/O engineering.

**And the I/O is the hard part in Java.** At `n = 1000` the answer is
a million numbers, roughly 4 MB of text. One `println` per number is a
million syscalls and a certain TLE, so the output is built once and
written once — see §5.

---

## 3. Brute force

**The honest first idea.** Take the statement at its word: for each of
the `n²` squares, run a BFS to the corner and print the answer.

**Cost.** Time `O(n⁴)`, space `O(n²)`.

```
n = 1000  ⇒  n² = 10⁶ source squares
each BFS touches 10⁶ squares × 8 edges = 8 × 10⁶ steps
⇒ 8 × 10¹² operations
Java does ~10⁸ simple ops/s ⇒ ~80 000 s ⇒ TLE (limit 1.00 s)
```

**Read it as:** repeating the search once per source is five orders of
magnitude over budget, so the reversal argument is not a nice-to-have
optimisation — it is the entire solution.

- `n⁴` — `n²` sources times `O(n²)` work per BFS

**The intermediate idea that also fails: memoised DFS.** Memoisation
does **not** give shortest paths on a cyclic graph, and the knight
graph is full of cycles, so `memo[u] = 1 + min(memo[v])` either loops
forever or records a non-minimal value. Saying you rejected DFS
*because of the cycles* is worth more than the BFS itself.

**A second tempting shortcut: the closed form.** There is an `O(1)`
formula for knight distance on an *infinite* board, and it is wrong
near the corner — the edge removes moves the formula assumes, which is
why `(0,1)` costs 3 and not 2. Do not reach for it.

---

## 4. Optimal approach

One BFS from `(0,0)`. The frontier expands in rings of equal distance:

```
   the eight knight offsets from (r, c)

            (r-2,c-1)   (r-2,c+1)
       (r-1,c-2)             (r-1,c+2)
                    ( r , c )
       (r+1,c-2)             (r+1,c+2)
            (r+2,c-1)   (r+2,c+1)


   BFS wavefront on the 8×8 board, first three layers

      ┌───┬───┬───┬───┬───┐
      │ 0 │ 3 │ 2 │ 3 │ 2 │   layer 0 : the corner
      ├───┼───┼───┼───┼───┤   layer 1 : (1,2) and (2,1)
      │ 3 │ ▪ │ 1 │ 2 │ 3 │   layer 2 : (0,2),(2,0),(1,4),(4,1),…
      ├───┼───┼───┼───┼───┤   layer 3 : everything one step further
      │ 2 │ 1 │ ▪ │ 3 │ 2 │
      ├───┼───┼───┼───┼───┤   ▪ = a square only reachable later,
      │ 3 │ 2 │ 3 │ 2 │ 3 │       because the knight's parity
      └───┴───┴───┴───┴───┘       and the board edge both bite
```

**Read it as:** BFS pops squares in non-decreasing distance order, so
the first time a square is written that value is already minimal and
never needs revisiting.

**The algorithm.**

1. Flatten the board: square `(r, c)` becomes index `r·n + c`. One
   `int[n*n]` for distances, filled with `-1` for "unvisited".
2. Set `dist[0] = 0` and push index `0` onto an `int[n*n]` ring-free
   queue — a plain array with a `head` and a `tail` cursor, never a
   `java.util.Queue`.
3. Pop `cur`, decode `r = cur / n`, `c = cur % n`, and for each of the
   eight offsets compute `(nr, nc)`.
4. Skip it if it falls off the board or if `dist` is already set.
   Otherwise write `dist = dist[cur] + 1` and push it.
5. When the queue drains, print `dist` row by row.

**Invariant.** When a square is popped from the queue, `dist` holds
its true shortest distance from the corner, and the queue contains
only squares whose distances are `dist[cur]` or `dist[cur] + 1`. That
two-value window is what makes a plain FIFO enough — no priority queue
is needed because every edge costs exactly 1.

**Why the queue never overflows.** A square is pushed only when its
`dist` flips from `-1`, so at most once — `n*n` slots always suffice.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int[] DR = {-2, -2, -1, -1, 1, 1, 2, 2};
    static final int[] DC = {-1, 1, -2, 2, -2, 2, -1, 1};

    public static void main(String[] args) throws IOException {
        int n = readInt();
        int sq = n * n;
        int[] dist = new int[sq];
        Arrays.fill(dist, -1);
        int[] queue = new int[sq];
        int head = 0, tail = 0;
        dist[0] = 0;
        queue[tail++] = 0;

        while (head < tail) {
            int cur = queue[head++];
            int r = cur / n, c = cur % n;
            int d = dist[cur] + 1;
            for (int k = 0; k < 8; k++) {
                int nr = r + DR[k], nc = c + DC[k];
                if (nr < 0 || nr >= n || nc < 0 || nc >= n) continue;
                int id = nr * n + nc;
                if (dist[id] >= 0) continue;   // already minimal
                dist[id] = d;
                queue[tail++] = id;
            }
        }

        // one byte buffer, one write: 4 bytes/cell covers "999 "
        byte[] out = new byte[sq * 4 + n + 16];
        int p = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                int v = dist[i * n + j];
                if (v >= 100) out[p++] = (byte) ('0' + v / 100);
                if (v >= 10) out[p++] = (byte) ('0' + v / 10 % 10);
                out[p++] = (byte) ('0' + v % 10);
                out[p++] = ' ';
            }
            out[p++] = '\n';
        }
        System.out.write(out, 0, p);
        System.out.flush();
    }

    // tiny reader: the input is a single integer
    static int readInt() throws IOException {
        DataInputStream in = new DataInputStream(System.in);
        int c = in.read();
        while (c <= ' ') c = in.read();
        int x = 0;
        while (c >= '0') { x = x * 10 + c - '0'; c = in.read(); }
        return x;
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 1000 |
|---|---|---|---|
| BFS per square | `O(n⁴)` | `O(n²)` | ~80 000 s, TLE |
| One BFS + `println` | `O(n²)` | `O(n²)` | 10⁶ syscalls, TLE |
| One BFS + byte buffer | `O(n²)` | `O(n²)` | ~0.15 s, AC |

`O(n²)` here means `8n²` edge relaxations — `8 × 10⁶` steps, nothing.
Memory: two `int[10⁶]` arrays is 8 MB, and the output buffer is 4 MB.
Comfortable inside 512 MB.

---

## 7. Gotchas

- **Output dominates the runtime.** A BFS with `println` inside the
  double loop TLEs. Even `StringBuilder.append(int)` for `10⁶` values
  costs an 8 MB `char[]` plus an 8 MB `String` copy on flush — it
  passes, but the raw `byte[]` above is half the memory and about
  twice the speed. This is the one problem here where it is worth
  beating the toolkit's default `StringBuilder`.
- **Size the output buffer from the real maximum.** At `n = 1000` the
  largest distance is **667** — three digits plus a space. Change the
  board shape and you must re-measure before trusting `sq * 4`.
- **`dist[id] >= 0` is the visited test.** A separate `visited[]`
  doubles cache traffic on a 4 MB working set for no benefit.
- **Do not use `Queue<Integer>`.** A million boxed pushes is trap 7 in
  00-Java-Toolkit.md; the `int[]` queue with `head`/`tail` cursors is
  the standard CP shape.
- **The corner is `(0,0)`, the top-left.** Reading it as bottom-left
  transposes the grid: the numbers still look plausible but the first
  row is wrong — a nasty almost-right bug.
- **`n ≥ 4` is a guarantee, not an accident.** On smaller boards some
  squares are unreachable and `-1` would leak into the output.

---

## 8. Interview angle

- **The probe is whether you notice the reversal.** Say it explicitly:
  *"knight moves are symmetric, so distance-to-corner equals
  distance-from-corner, and one BFS answers all `n²` queries."* That
  single sentence is the interview.
- **The follow-up is "what if the knight had one-way moves?"** Then
  the graph is directed, the reversal breaks, and the right answer is
  to BFS on the **reverse graph** from the corner. Same cost, and it
  shows you know why the symmetry mattered rather than that it
  happened to.
- **The second follow-up is weighted edges.** Different costs per move
  type makes it Dijkstra; costs of only 0 or 1 makes it 0-1 BFS with a
  deque. Knowing which of the three applies is a standard senior
  sorting question.
- **Transfers to** LeetCode 1197 (Minimum Knight Moves), 542 (01
  Matrix — the identical multi-source version of this trick), 994
  (Rotting Oranges), and 286 (Walls and Gates). All four are "BFS from
  the targets instead of from each source".
