# 05. Building Teams

> **CSES 1668** · [Task page](https://cses.fi/problemset/task/1668)
> **Difficulty** ★★★☆☆ · **Pattern** Bipartite check by 2-colouring
> **LeetCode cousin** Is Graph Bipartite? (LC 785) — the same BFS
> colouring, LC just returns a boolean instead of the assignment
> **Harness** FastIO required

---

## 1. The problem

There are `n` pupils and `m` friendships. Split every pupil into team
`1` or team `2` so that no two friends share a team, or report that it
cannot be done.

**Input.** Two integers `n` and `m`, then `m` lines each holding `a`
and `b`: pupils `a` and `b` are friends.

**Output.** `n` values, the team of pupil `1 … n`. Any valid assignment
is accepted. If none exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |

**Example.**

```
Input
5 3
1 2
1 3
4 5

Output
1 2 2 1 2
```

Pupil `1` goes to team `1`, so its friends `2` and `3` must both go to
team `2` — and `2` and `3` are not friends with each other, so that is
fine. Pupils `4` and `5` form a separate, independently coloured pair.

---

## 2. What is really being asked

**"Is this graph bipartite, and give me a 2-colouring."** Pupils are
vertices, friendships are edges, and the requirement "no two friends in
a team" is exactly "no edge joins two vertices of the same colour".
Strip the classroom story and it is the textbook definition.

**A graph is bipartite if and only if it has no odd cycle.** That is
the fact worth carrying: a cycle of even length alternates colours and
closes consistently, while a cycle of odd length forces its last edge
to join two same-coloured vertices. A triangle is the smallest failure.

**So the algorithm writes itself: propagate, and check.** Colour one
vertex, force every neighbour to the opposite colour, and keep going.
The only way to fail is to meet an already-coloured neighbour that
already holds *your* colour — which is precisely the moment you have
closed an odd cycle.

**The graph need not be connected.** Each component is coloured
independently, and a component's choice of starting colour is free —
which is why many valid answers exist and CSES accepts any of them.

---

## 3. Brute force

**The honest first idea:** try every assignment. For each of the `2ⁿ`
ways to hand out teams, scan the `m` friendships and check that no edge
is monochromatic. Print the first assignment that survives.

**Cost.** Time `O(2ⁿ · m)`, space `O(n + m)`.

```
n = 10⁵
2ⁿ = 2^100000  (a number with ~30 000 digits)
even n = 40 gives 2⁴⁰ ≈ 1.1 × 10¹²
Java ≈ 10⁸ ops/s  ⇒  ~3 hours at n = 40 alone  ⇒  TLE
```

**Read it as:** the search space doubles per pupil, so it is already
hopeless at forty pupils and the limit here is a hundred thousand.

- `2ⁿ` — every pupil independently in team 1 or team 2
- the `· m` factor is the verification of one candidate assignment

**The improvement is that there is nothing to search.** Once you fix
one vertex's colour, every other vertex in its component is *forced* —
there is no choice left to explore. The `2ⁿ` collapses to `2^c` where
`c` is the component count, and since all `2^c` either all work or all
fail, one pass settles it. That is the jump from search to propagation.

---

## 4. Optimal approach

Walk the components. In each one, colour the start `1` and BFS
outward, flipping the colour at every hop.

```
   bipartite (even cycle)          NOT bipartite (odd cycle)

        1 ──── 2                        1 ──── 2
        │      │                        │    ╱
        │      │                        │  ╱
        4 ──── 3                        3 ╱

   colours 1,2,1,2 around the       1→2→1, then the edge 3–1
   4-cycle; the closing edge        closes the triangle with
   4–1 joins 2 and 1  ✓             1 next to 1  ✗  IMPOSSIBLE
```

**The steps.**

1. Build flat `head`/`nxt`/`to` adjacency, two entries per friendship.
2. Scan `s = 1 … n`. If `colour[s] != 0`, skip — already handled.
3. Otherwise set `colour[s] = 1` and BFS from `s` with an `int[]`
   queue.
4. Pop `u`. For each neighbour `v`: if `colour[v] == 0`, set
   `colour[v] = 3 − colour[u]` and push it. If `colour[v] ==
   colour[u]`, print `IMPOSSIBLE` and stop immediately.
5. After every component is coloured, print `colour[1 … n]`.

**The flip is arithmetic:** `3 − 1 = 2` and `3 − 2 = 1`. No branch, no
lookup table, and it keeps the stored value equal to the value you
print, so there is no off-by-one at output time.

**Invariant.** At all times, `colour[v] != 0` means `v`'s colour equals
the parity of its hop distance from its component's start vertex. An
edge between two coloured vertices of equal colour therefore joins two
vertices of equal distance parity — a cycle of odd length — and the
answer is `IMPOSSIBLE` with no further search needed.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m];
        int[] to = new int[2 * m];
        int ec = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        byte[] col = new byte[n + 1];   // 0 = uncoloured
        int[] q = new int[n];
        for (int s = 1; s <= n; s++) {
            if (col[s] != 0) continue;
            int hd = 0, tl = 0;
            col[s] = 1;
            q[tl++] = s;
            while (hd < tl) {
                int u = q[hd++];
                byte other = (byte) (3 - col[u]);
                for (int e = head[u]; e != -1; e = nxt[e]) {
                    int v = to[e];
                    if (col[v] == 0) {
                        col[v] = other;
                        q[tl++] = v;
                    } else if (col[v] == col[u]) {
                        io.println("IMPOSSIBLE");
                        io.flush();
                        return;         // odd cycle closed
                    }
                }
            }
        }

        for (int i = 1; i <= n; i++) {
            if (i > 1) io.print(" ");
            io.print(col[i]);
        }
        io.println();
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void println()         { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All `2ⁿ` assignments | `O(2ⁿ·m)` | `O(n+m)` | astronomical — TLE |
| DSU with parity | `O((n+m)α)` | `O(n+m)` | ~0.15 s — AC |
| BFS 2-colouring | `O(n+m)` | `O(n+m)` | ~0.13 s — AC |

Each vertex is dequeued once and each friendship inspected from both
endpoints: `n + 2m = 5·10⁵` steps.

---

## 7. Gotchas

- **Use BFS, not recursive DFS.** A path graph on `10⁵` pupils nests
  `10⁵` frames against a default stack holding roughly `10⁴` — a
  StackOverflowError, not a wrong answer, so it is easy to misread as
  a judge glitch. BFS has no stack depth at all; if you want the
  recursive formulation, wrap it in a `1 << 26` thread (toolkit §4.3).
- **Scan every start vertex.** Colouring only from pupil `1` leaves
  every other component at `0`, and `0` is not a valid team. The
  sample's `{4,5}` component exists precisely to catch this.
- **`col[v] == col[u]` is the failure test, not `col[v] != 0`.** Most
  neighbours are already coloured with the *opposite* colour — that is
  normal and correct. Only equal colours are a contradiction.
- **Self-loops make it `IMPOSSIBLE`,** and the code above gets that
  right for free: `v == u` has `col[v] == col[u]`. Anyone who special-
  cases `v == u` with a `continue` returns a wrong answer on that test.
- **One `StringBuilder`, one flush.** `10⁵` numbers via `println` per
  pupil is toolkit trap 2 and TLEs on output alone. Print the teams as
  a single space-separated line.

---

## 8. Interview angle

- **The probe is "what exactly makes it impossible".** "Odd cycle" is
  the answer; "it just doesn't work out" is not. Follow it with the
  one-line proof — an odd cycle forces the two endpoints of its last
  edge to the same colour — and you have shown you know why, not just
  what.
- **The follow-up is 3-colouring**, and the correct answer is that it
  is NP-complete: there is no polynomial algorithm, and the reason
  2-colouring is easy is that the first choice forces everything else.
  Candidates who confidently "generalise the BFS" fail here.
- **A common alternative they will ask you to compare:** union-find
  with parity, where each vertex stores its colour relative to its
  root. Same cost, and it handles friendships arriving online, which
  BFS cannot — the same DSU-beats-traversal line as problem 03.
- **Transfers to:** LC 785 Is Graph Bipartite?, LC 886 Possible
  Bipartition (this problem verbatim), LC 1349 with a graph framing.
