# 01. Counting Rooms

> **CSES 1192** · [Task page](https://cses.fi/problemset/task/1192)
> **Difficulty** ★★☆☆☆ · **Pattern** Grid flood fill, count components
> **LeetCode cousin** Number of Islands (LC 200) — same problem with
> `#`/`.` in place of `0`/`1`
> **Harness** FastIO required

---

## 1. The problem

An `n × m` grid of floor `.` and wall `#`. Two floor squares are in the
same room if you can walk between them through floor using up, down,
left, right steps. Count the rooms.

**Input.** Two integers `n` and `m` (height, width), then `n` lines of
`m` characters, each `.` or `#`.

**Output.** One integer: the number of rooms.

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
#..#...#
####.#.#
#..#...#
########

Output
3
```

Row 1 holds two pockets, `#..#` and `#...#`. The right pocket escapes
down column 6 and joins row 3's right pocket, so those count once. Row
3's left pocket is the third room.

---

## 2. What is really being asked

**Connected components in a graph wearing a grid costume.** Each floor
square is a vertex, each orthogonally adjacent floor pair an edge, and
"rooms" is "components". The building story carries no information.

**The graph is implicit — never build it.** In a flat array the
neighbours of `u` are `u−m`, `u+m`, `u−1`, `u+1`, two instructions
each. Materialising `4·10⁶` edges would cost more than the grid does.

**Component counting has exactly one shape:** scan every vertex, and
when you meet an unvisited one, increment the counter and flood its
whole component. BFS or DFS makes no difference to correctness — there
are no distances here — so pick whichever cannot blow the stack. That
choice is the only real content of this problem, and §7 is where it
bites: an all-floor `1000 × 1000` grid is one component of `10⁶` cells.

---

## 3. Brute force

**The honest first idea if flood fill does not surface:** label
propagation. Give each floor cell its own id, then sweep the grid
repeatedly, replacing each cell's label with the minimum of its own and
its floor neighbours'. Stop when a sweep changes nothing, then count
distinct labels. Correct, and it needs no stack at all.

**Cost.** Time `O((n·m)²)`, space `O(n·m)`. The killer is a serpentine
corridor — one snake of floor filling the grid — because a label
crawls a bounded distance per sweep.

```
cells        = 1000 × 1000 = 10⁶
work / sweep = 10⁶
sweeps       ≈ 10⁶ / constant
total        ≈ 10¹² operations
Java ≈ 10⁸ ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one sweep already touches a million cells, and a snake
needs on the order of a million sweeps — ten thousand seconds against
a one-second limit.

- "sweep" — one top-to-bottom, left-to-right pass over the grid
- alternating the scan direction helps the constant, not the `10⁶`

Flood fill visits each cell **once**, not once per sweep. That single
change is the whole factor of a million.

---

## 4. Optimal approach

Walk the grid in reading order. The first unvisited floor cell you meet
must start a new room — had it belonged to an earlier room, the earlier
flood would already have eaten it.

```
        c0 c1 c2 c3 c4 c5 c6 c7
   r0    #  #  #  #  #  #  #  #
   r1    #  1  1  #  2  2  2  #   ← scan hits (r1,c1) → room 1
   r2    #  #  #  #  2  #  2  #   ← scan hits (r1,c4) → room 2
   r3    #  3  3  #  2  2  2  #      flood exits down col 6,
   r4    #  #  #  #  #  #  #  #      returns west along r3
                                  ← scan hits (r3,c1) → room 3
```

Room 2 spans rows 1 and 3 though they look disjoint, and the scan never
re-counts its cells because the flood already cleared them.

**The steps.**

1. Read the grid into a flat `byte[]` of length `n·m`: `1` for floor,
   `0` for wall. Cell `(r, c)` lives at index `r·m + c`.
2. Scan `s = 0 … n·m − 1`, skipping any `s` with `g[s] == 0`.
3. Otherwise `rooms++` and flood from `s` with an explicit `int[]`
   stack — push `s` and set `g[s] = 0` **in the same breath**.
4. Pop `u`; for each of its four neighbours still holding `1`, clear it
   to `0` and push it. Repeat until the stack empties.
5. Print `rooms` once the scan finishes.

**Why mark on push, not on pop.** Clearing the flag only at pop time
lets a cell with two stacked neighbours enter the stack twice, so
`int[n·m]` can overflow. Marking at push makes the flag double as the
"already queued" bit.

**Invariant.** Every cell is pushed at most once, because `g[x] = 0` is
written at the instant of the push and nothing ever restores a `1`.
So `int[n·m]` always suffices and total work is `O(n·m)`.

Overwriting visited floor with `0` also removes the need for a separate
visited array: scan and flood then test the same condition, `g[x] == 1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();
        int sz = n * m;
        byte[] g = new byte[sz];        // 1 = unvisited floor
        for (int r = 0; r < n; r++) {
            String row = io.next();
            int base = r * m;
            for (int c = 0; c < m; c++)
                if (row.charAt(c) == '.') g[base + c] = 1;
        }

        int[] stack = new int[sz];      // mark-on-push ⇒ sz is enough
        int rooms = 0;
        for (int s = 0; s < sz; s++) {
            if (g[s] == 0) continue;
            rooms++;
            int top = 0;
            g[s] = 0;
            stack[top++] = s;
            while (top > 0) {
                int u = stack[--top];
                int c = u % m;
                if (u >= m && g[u - m] == 1) {
                    g[u - m] = 0; stack[top++] = u - m;
                }
                if (u + m < sz && g[u + m] == 1) {
                    g[u + m] = 0; stack[top++] = u + m;
                }
                if (c > 0 && g[u - 1] == 1) {
                    g[u - 1] = 0; stack[top++] = u - 1;
                }
                if (c + 1 < m && g[u + 1] == 1) {
                    g[u + 1] = 0; stack[top++] = u + 1;
                }
            }
        }
        io.println(rooms);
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
| Label propagation | `O(N²)` | `O(N)` | ~10⁴ s — TLE |
| Recursive flood fill | `O(N)` | `O(N)` frames | StackOverflow |
| Iterative flood fill | `O(N)` | `O(N)` | ~0.2 s — AC |

---

## 7. Gotchas

- **Recursive DFS dies here, and not narrowly.** An all-floor
  `1000 × 1000` grid is one component of `10⁶` cells, so recursion
  nests `10⁶` frames against a default stack holding roughly `10⁴`.
  Use the explicit `int[]` stack (toolkit §4.3, Fix B); the `1 << 26`
  thread would also survive, but Fix B is free and its cost is visible.
- **Mark on push, not on pop** — otherwise a cell enters the stack once
  per neighbour and `int[sz]` overflows. Same bug shape as omitting the
  visited check before enqueueing in BFS.
- **`n` and `m` are independent.** `1 × 1000` and `1000 × 1` are both
  legal; indexing with `r * n` instead of `r * m` passes the sample and
  fails test 2.
- **Read rows with `next()`, not `nextInt()`** — they are character
  strings. A grid with no floor at all is valid and must print `0`,
  which the scan handles with no special case.

---

## 8. Interview angle

- **This is LC 200, and the interviewer knows it.** The question is not
  "can you flood fill" but "which traversal, and why". Answer:
  iterative DFS, because the worst case is one component covering the
  whole grid and recursion would overflow the stack.
- **First follow-up: 8-directional connectivity.** Your code should
  change in exactly one place, the neighbour list. If it does not, your
  neighbour generation is tangled with your traversal.
- **Second follow-up: streaming.** "The grid does not fit in memory,
  you get one row at a time." That is union-find over the previous
  row's labels — two-pass component labelling — a genuinely different
  answer rather than a tweak, and saying so scores.
- **Transfers to:** LC 130 Surrounded Regions, LC 695 Max Area of
  Island, LC 547 Number of Provinces — same scan-then-flood skeleton,
  different payload.
