# 02. Labyrinth

> **CSES 1193** · [Task page](https://cses.fi/problemset/task/1193)
> **Difficulty** ★★★☆☆ · **Pattern** Grid BFS with path reconstruction
> **LeetCode cousin** Shortest Path in Binary Matrix (LC 1091) — same
> BFS, but LC 1091 wants only the length, not the moves
> **Harness** FastIO required

---

## 1. The problem

An `n × m` grid of floor `.`, wall `#`, a single start `A` and a single
end `B`. Moving one step up, down, left or right onto floor, find a
shortest route from `A` to `B` and print the moves themselves.

**Input.** Two integers `n` and `m`, then `n` lines of `m` characters
from `. # A B`. Exactly one `A` and exactly one `B` exist.

**Output.** `YES` and, on the next two lines, the shortest path length
and a string of `L R U D` describing it — or `NO` if `B` is
unreachable. Any shortest path is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 1000` |
| Cells | up to `10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 8
########
#.A#...#
#.##.#B#
#......#
########

Output
YES
9
LDDRRRRRU
```

`A` is walled in on three sides, so the only move is `L`. From there
the route drops to the bottom corridor, runs east along it, and steps
up into `B`: nine moves, and no shorter route exists.

---

## 2. What is really being asked

**Single-source shortest path on an unweighted implicit graph.** Every
floor square is a vertex; every orthogonal floor-to-floor step is an
edge of weight exactly `1`. "Shortest route" is shortest path, and
because all weights are equal, BFS is not merely *adequate* — it is
optimal, with no priority queue and no `log` factor.

**The new demand over problem 01 is the path, not the distance.** You
must print the moves. That means storing, for every visited cell, *how
you first arrived at it*, then walking that chain backwards from `B`.
One `byte` per cell — a direction code in `1…4` — is enough, and it is
`10⁶` bytes rather than the `4·10⁶` a parent-index `int[]` would cost.

**Why "first arrived" is the right thing to record.** BFS reaches each
cell exactly once, on the earliest wavefront that touches it, so the
first arrival is by construction along a shortest path. Recording it
once and never updating is what makes the reconstruction correct.

---

## 3. Brute force

**The idea you would say first:** backtracking. Walk from `A`, trying
all four directions, keeping a `visited` set along the current path so
you never revisit a cell, and record the shortest completed route to
`B`. It is the standard "enumerate all simple paths" recursion.

**Cost.** Time `O(3^(n·m))` in the worst case, space `O(n·m)` for the
recursion. In an open room, every step has up to three fresh
directions, and the number of simple paths explodes.

```
open 20 × 20 room  ⇒  roughly 3⁴⁰⁰ simple paths
3⁴⁰⁰               ≈ 10¹⁹⁰
Java ≈ 10⁸ ops/s   ⇒  heat death of the universe  ⇒  TLE
```

**Read it as:** counting *paths* instead of *cells* is the mistake;
the path count is exponential in the cell count while the cell count
itself is only a million.

- `3` — the branching factor, since you never step straight back
- the cell count `n·m` reaches `10⁶`, so recursion depth alone would
  also overflow the JVM stack long before the time limit mattered

**The near-miss variant: Dijkstra.** It is correct, and reviewers often
reach for it reflexively. But with unit weights the priority queue is
pure overhead — `4·10⁶` relaxations, each a boxed `PriorityQueue`
operation, which the toolkit's budget puts at roughly `10⁷` boxed ops
per second. That is a real risk of TLE for zero benefit. Say out loud
in an interview: *equal weights ⇒ the BFS queue is already sorted.*

---

## 4. Optimal approach

Flood outward from `A` in rings. Every cell in ring `d` is exactly `d`
moves from `A`, and the first ring containing `B` gives the answer.

```
        c0 c1 c2 c3 c4 c5 c6 c7
   r0    #  #  #  #  #  #  #  #
   r1    #  1  A  #  8  9 10  #     A = 0
   r2    #  2  #  #  7  #  B  #     B = 9
   r3    #  3  4  5  6  7  8  #
   r4    #  #  #  #  #  #  #  #
```

`B` at `(r2,c6)` is entered from `(r3,c6)` at distance `8`, not from
`(r1,c6)` at distance `10` — the wavefront simply arrives from below
first. Chasing the stored arrivals back from `B` gives
`(r2,c6) ← (r3,c6) ← (r3,c5) ← … ← (r1,c1) ← A`, which reversed and
translated to letters is `LDDRRRRRU`.

**The steps.**

1. Flatten the grid to a `byte[]` of length `n·m`; find the index of
   `A` and of `B` while reading.
2. BFS from `A` with an `int[]` queue and `head`/`tail` cursors. Mark
   a cell visited by **overwriting it with `#` at push time**, so the
   grid doubles as the visited array.
3. For each cell `v` you push, store `from[v] = dir + 1`, the direction
   code you moved in to get there. `0` therefore means "unvisited".
4. If `from[B] == 0` after the queue drains, print `NO`.
5. Otherwise walk `B → A` once to count the moves, allocate a
   `char[]` of that length, then walk again filling it back to front.

**The reverse step is arithmetic, not a lookup.** If you entered `v` by
moving in direction `i`, the cell you came from is
`v − dr[i]·m − dc[i]`. No parent array is needed at all.

**Invariant.** The queue holds cells in non-decreasing distance from
`A`, and `from[v]` is written exactly once — at the moment `v` is first
discovered, which is on a shortest path to `v`. Therefore the chain of
`from` links out of any visited cell is a shortest path to it.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static final int[] DR = {1, -1, 0, 0};
    static final int[] DC = {0, 0, 1, -1};
    static final char[] CH = {'D', 'U', 'R', 'L'};

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();
        int sz = n * m;
        byte[] g = new byte[sz];
        int start = -1, goal = -1;
        for (int r = 0; r < n; r++) {
            String row = io.next();
            int base = r * m;
            for (int c = 0; c < m; c++) {
                char ch = row.charAt(c);
                g[base + c] = (byte) ch;
                if (ch == 'A') start = base + c;
                else if (ch == 'B') goal = base + c;
            }
        }

        byte[] from = new byte[sz];     // 0 = unvisited, else dir + 1
        int[] q = new int[sz];
        int head = 0, tail = 0;
        q[tail++] = start;
        g[start] = '#';                 // mark on push
        while (head < tail) {
            int u = q[head++];
            int r = u / m, c = u - r * m;
            for (int i = 0; i < 4; i++) {
                int nr = r + DR[i], nc = c + DC[i];
                if (nr < 0 || nr >= n || nc < 0 || nc >= m) continue;
                int v = nr * m + nc;
                if (g[v] == '#') continue;
                g[v] = '#';
                from[v] = (byte) (i + 1);
                q[tail++] = v;
            }
        }

        if (from[goal] == 0) {
            io.println("NO");
            io.flush();
            return;
        }
        int cnt = 0;                    // pass 1: measure the chain
        for (int cur = goal; cur != start; ) {
            int i = from[cur] - 1;
            cur -= DR[i] * m + DC[i];
            cnt++;
        }
        char[] path = new char[cnt];    // pass 2: fill back to front
        int cur = goal;
        for (int p = cnt - 1; p >= 0; p--) {
            int i = from[cur] - 1;
            path[p] = CH[i];
            cur -= DR[i] * m + DC[i];
        }
        io.println("YES");
        io.println(cnt);
        io.println(new String(path));
        io.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

Let `N = n·m ≤ 10⁶`.

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Backtracking all paths | `O(3^N)` | `O(N)` | hopeless — TLE |
| Dijkstra with a heap | `O(N log N)` | `O(N)` | boxing risk — TLE |
| BFS + `byte[]` parents | `O(N)` | `O(N)` | ~0.25 s — AC |

BFS space is `10⁶` bytes of grid, `10⁶` bytes of `from`, and one
`int[10⁶]` queue: about 6 MB against a 512 MB limit.

---

## 7. Gotchas

- **Store the direction, not the parent index.** A `byte[]` costs
  `10⁶` bytes; an `int[]` parent array costs `4·10⁶`. Both fit here,
  but the byte version also gives you "unvisited" for free as `0`,
  which an index array cannot (index `0` is a real cell).
- **Reconstruct back to front, and do not forget to reverse.** Walking
  from `B` yields the moves in reverse order. Filling a `char[]` from
  `cnt−1` down to `0` reverses it with no extra pass; a `StringBuilder`
  plus `.reverse()` also works, but never build the string by
  prepending — that is `O(len²)` copying.
- **Mark visited at push, not at pop.** Marking at pop lets the same
  cell enter the queue from several neighbours, which both breaks the
  `int[sz]` queue bound and can overwrite `from` with a longer route.
- **`B` is a walkable cell, not a wall.** The test must be `g[v] ==
  '#'`, never `g[v] != '.'` — the latter refuses to step onto `B` and
  prints `NO` on every solvable test.
- **Print `NO` alone.** Do not print a length or an empty path line
  after it. And `n = m = 1` is legal input, though it cannot contain
  both `A` and `B`, so it never reaches the unreachable branch.

---

## 8. Interview angle

- **The probe is "BFS or Dijkstra, and why".** The answer they want is
  that unit edge weights make the FIFO queue a correct priority queue
  already, so Dijkstra's heap buys nothing and costs a `log`. Anyone
  who reaches for a heap without noticing the weights is flagged.
- **The follow-up is weighted terrain** — say, floor costs `1` and mud
  costs `2`. That is 0-1 BFS with a deque when the two costs are `0`
  and `1`, and genuine Dijkstra otherwise. Knowing where the boundary
  sits is the senior-level signal.
- **The second follow-up is path reconstruction under memory
  pressure**: "you may not store a parent per cell." Answer:
  meet-in-the-middle BFS from both ends, or recompute the path by
  descending the distance field from `B`, using only the `dist` array.
- **Transfers to:** LC 1091 Shortest Path in Binary Matrix, LC 542 01
  Matrix, LC 994 Rotting Oranges — all multi-source or single-source
  unweighted BFS on a grid.
