# 07. Monsters

> **CSES 1194** · [Task page](https://cses.fi/problemset/task/1194)
> **Difficulty** ★★★★☆ · **Pattern** Multi-source BFS, then gated BFS
> **LeetCode cousin** Escape the Spreading Fire (LC 2258) — the same
> two-BFS gate, with a maximise-the-wait twist on top
> **Harness** FastIO required

---

## 1. The problem

An `n × m` labyrinth of floor `.`, wall `#`, exactly one start `A` and
any number of monsters `M`. Each turn you move one step (up, down,
left, right) and every monster also moves one step. Monsters move
optimally and know your route in advance. Escape through any boundary
square, or report that you cannot.

**Input.** Two integers `n` and `m`, then `n` lines of `m` characters
from `. # A M`.

**Output.** `YES`, then the number of moves and a string of `D U L R`
describing a safe route out — or `NO`. Any safe route is accepted, and
its length must not exceed `n·m`.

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
#M..A..#
#.#.M#.#
#M#..#..
#.######

Output
YES
5
RRDDR
```

`A` sits at row 1, column 4. Stepping down onto the monster at
`(2,4)` is instant death, so the route goes east twice, drops two rows
down column 6, and exits east through the open boundary at `(3,7)`.

---

## 2. What is really being asked

**Two independent BFS runs, joined by one inequality.** Monsters never
chase you — "optimal, knowing your route" just means every monster is
already as close as it could possibly be, which is a distance, not a
strategy. So precompute `md[v]`, the earliest turn any monster can
stand on `v`, with a single **multi-source BFS**: seed the queue with
every `M` at distance `0` and flood. One pass, `O(n·m)`, no matter how
many monsters there are.

**Then your own BFS is the same BFS with a gate.** You may occupy `v`
at turn `t` only if `t < md[v]`. Strictly less, never `≤`: arriving on
the same turn as a monster means sharing the square, which the
statement forbids. Everything else — queue, parent array, reconstruct
backwards — is problem 02 verbatim.

**Why the gate is sound.** If your BFS says you can be at `v` at turn
`pd[v] < md[v]`, then by definition no monster can be on `v` at any
turn `≤ pd[v]`, so the prefix of the route is safe; and the same holds
for every cell on it. A greedy "get there as early as possible" is
optimal because waiting never helps — monsters only get closer.

---

## 3. Brute force

**The idea you would say first:** simulate the game turn by turn.
Track the set of squares you could be on and the set monsters could be
on, advance both one turn, delete any of your positions a monster has
reached, and stop when one of yours is on the boundary.

That is correct — it is just BFS written expensively, recomputing the
monster frontier every turn instead of once.

**Cost.** Time `O((n·m)²)` worst case, space `O(n·m)`.

```
cells        = 1000 × 1000 = 10⁶
turns        up to n·m = 10⁶
work / turn  = 10⁶  (re-scan both frontiers over the grid)
total        = 10¹² operations
Java ≈ 10⁸ ops/s  ⇒  ~10⁴ s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** a turn-by-turn simulation that rescans the grid costs a
million per turn and there can be a million turns.

**The other tempting wrong turn is one BFS per monster** — up to `10⁶`
floods of `10⁶` cells. Multi-source BFS produces the identical `md[]`
in one flood, because seeding every source at distance `0` computes the
pointwise minimum by construction. That is the idea of this problem.

---

## 4. Optimal approach

Fill `md[]` from every monster at once, then race your own wavefront
against it, refusing any cell your wave does not reach strictly first.

```
   md[] for the sample  (· = wall, values = earliest monster turn)

        c0 c1 c2 c3 c4 c5 c6 c7
   r0    ·  ·  ·  ·  ·  ·  ·  ·
   r1    ·  0  1  2  1  2  3  ·
   r2    ·  1  ·  1  0  ·  4  ·
   r3    ·  0  ·  2  1  ·  5  6
   r4    ·  1  ·  ·  ·  ·  ·  ·

   your pd[] along the chosen route
        A(1,4)=0 → (1,5)=1 → (1,6)=2 → (2,6)=3 → (3,6)=4 → (3,7)=5

   gate check at each step:  1<2 ✓  2<3 ✓  3<4 ✓  4<5 ✓  5<6 ✓
   stepping down first would need  1 < md[(2,4)] = 0  ✗  blocked
```

`(3,7)` is on the right boundary, so arriving there at turn `5` is the
escape. Note the margin is exactly one turn the whole way down column
`6` — that is typical, and it is why `<` versus `≤` decides the verdict.

**The steps.**

1. Read the grid flat. Record `start`, and seed a queue with every `M`,
   setting `md = 0` for each.
2. Multi-source BFS over floor cells to fill `md[]`; leave unreachable
   cells at `Integer.MAX_VALUE`.
3. BFS from `start` with `pd[start] = 0`. Relax into `v` only when `v`
   is floor, unvisited, and `pd[u] + 1 < md[v]`.
4. Store `from[v] = dir + 1` at push time, exactly as in problem 02.
5. The first pushed cell on the boundary is the exit — stop there and
   reconstruct backwards. If the queue drains with no exit, print `NO`.

**Invariant.** Every cell the player BFS visits carries `pd[v] <
md[v]`, and `pd` is non-decreasing along the queue. So the parent chain
from the exit is a safe route, and it is a shortest safe route.

**`Integer.MAX_VALUE` is safe as "no monster ever"** because `pd[u] + 1`
never exceeds `10⁶` — but only while the addition stays on the left of
the `<`, never rearranged into `md[v] - 1`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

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
        int[] md = new int[sz];
        Arrays.fill(md, Integer.MAX_VALUE);
        int[] q = new int[sz];
        int hd = 0, tl = 0, start = -1;
        for (int r = 0; r < n; r++) {
            String row = io.next();
            int base = r * m;
            for (int c = 0; c < m; c++) {
                char ch = row.charAt(c);
                g[base + c] = (byte) ch;
                if (ch == 'A') start = base + c;
                else if (ch == 'M') {
                    md[base + c] = 0;
                    q[tl++] = base + c;   // every monster is a source
                }
            }
        }

        while (hd < tl) {               // pass 1: monster wavefront
            int u = q[hd++];
            int r = u / m, c = u - r * m;
            for (int i = 0; i < 4; i++) {
                int nr = r + DR[i], nc = c + DC[i];
                if (nr < 0 || nr >= n || nc < 0 || nc >= m) continue;
                int v = nr * m + nc;
                if (g[v] == '#') continue;
                if (md[v] != Integer.MAX_VALUE) continue;
                md[v] = md[u] + 1;
                q[tl++] = v;
            }
        }

        int[] pd = new int[sz];         // pass 2: the player, gated
        Arrays.fill(pd, -1);
        byte[] from = new byte[sz];
        hd = 0; tl = 0;
        pd[start] = 0;
        q[tl++] = start;
        int exit = -1;
        int sr = start / m, sc = start - sr * m;
        if (sr == 0 || sr == n - 1 || sc == 0 || sc == m - 1)
            exit = start;              // already on the edge
        while (hd < tl && exit == -1) {
            int u = q[hd++];
            int r = u / m, c = u - r * m;
            int nd = pd[u] + 1;
            for (int i = 0; i < 4; i++) {
                int nr = r + DR[i], nc = c + DC[i];
                if (nr < 0 || nr >= n || nc < 0 || nc >= m) continue;
                int v = nr * m + nc;
                if (g[v] == '#' || pd[v] != -1) continue;
                if (nd >= md[v]) continue;   // monster is there first
                pd[v] = nd;
                from[v] = (byte) (i + 1);
                q[tl++] = v;
                boolean edge = nr == 0 || nr == n - 1
                        || nc == 0 || nc == m - 1;
                if (edge) { exit = v; break; }
            }
        }

        if (exit == -1) {
            io.println("NO");
            io.flush();
            return;
        }
        int k = pd[exit];
        char[] path = new char[k];
        int cur = exit;
        for (int p = k - 1; p >= 0; p--) {
            int i = from[cur] - 1;
            path[p] = CH[i];
            cur -= DR[i] * m + DC[i];
        }
        io.println("YES");
        io.println(k);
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
| Turn-by-turn simulation | `O(N²)` | `O(N)` | ~10⁴ s — TLE |
| One BFS per monster | `O(N²)` | `O(N)` | ~10⁴ s — TLE |
| Multi-source + gated BFS | `O(N)` | `O(N)` | ~0.4 s — AC |

Memory: two `int[10⁶]` and one `int[10⁶]` queue plus two `byte[10⁶]`,
about 14 MB against 512 MB.

---

## 7. Gotchas

- **The gate is `<`, not `≤`.** Reaching a square on the same turn as a
  monster is death, not a draw. The sample's escape has a margin of
  exactly one turn at every step, so `≤` passes the sample and fails
  immediately on the real tests — the worst kind of bug.
- **Multi-source means seeding the queue before the loop starts,** all
  monsters at distance `0`. Pushing them one at a time and running a
  full BFS between pushes is the `O(N²)` trap and gives the same array.
- **`A` may already be on the boundary,** which means `YES`, `0`, and
  an empty path line. The BFS never pushes the start, so the boundary
  test must also run on `start` before the loop — otherwise this case
  silently prints `NO`.
- **An `M` square needs no special case.** It is floor with distance
  `0` for the monster flood, and `nd >= 0` is always true so the gate
  already refuses it. One array handles both roles.
- **Leave unreachable cells at `Integer.MAX_VALUE` and compare as
  `nd >= md[v]`.** Writing the test as `nd >= md[v] - 1` or
  `md[v] - nd <= 0` overflows on `MAX_VALUE` and turns walled-off safe
  corridors into dead ends.

---

## 8. Interview angle

- **The probe is "how do you handle many pursuers at once".** The
  answer — one multi-source BFS gives the pointwise minimum over all
  sources — is the single reusable idea here, and it generalises to
  nearest-hospital, nearest-exit and nearest-charger problems whole.
- **Follow-up: "what if monsters actually chase you?"** Nothing
  changes — a chaser can never be closer than its BFS distance, so
  `md[]` is still tight and the route survives. Arguing that the
  pessimistic model is already exact is the senior signal.
- **Second follow-up: "maximise the wait before you leave"** (LC
  2258's twist). Feasibility is monotone in the wait, so binary search
  it: `O(N log N)`.
- **Transfers to:** LC 2258 Escape the Spreading Fire, LC 542 01
  Matrix, LC 1162 As Far from Land as Possible, LC 994 Rotting
  Oranges — all multi-source BFS with a different question attached.
