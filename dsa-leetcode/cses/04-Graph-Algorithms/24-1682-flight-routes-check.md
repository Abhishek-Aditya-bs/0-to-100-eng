# 24. Flight Routes Check

> **CSES 1682** · [Task page](https://cses.fi/problemset/task/1682)
> **Difficulty** ★★★☆☆ · **Pattern** Strong connectivity by two BFS
> **LeetCode cousin** none — pure CP. The nearest relative is Course
> Schedule (LC 207), which also reduces a global claim to one traversal
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and `m` one-way flights between them. Decide
whether you can travel from *any* city to *any other* city using the
flights. If you cannot, name one ordered pair that proves it.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a one-way
flight from city `a` to city `b`.

**Output.** `YES` if every city reaches every other. Otherwise `NO` on
the first line, and on the second line two cities `a` and `b` such
that there is no route from `a` to `b`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 2
2 3
3 1
1 4
3 4

Output
NO
4 2
```

City `4` has no outgoing flight at all, so it reaches nothing — `4 2`
is one valid witness. The program below prints `4 1`, which is equally
valid: CSES judges this task with a checker, not a text diff.

---

## 2. What is really being asked

**"Every city reaches every other city" is the definition of a
strongly connected directed graph.** Strip the airline story and the
question is: is this digraph one single strongly connected component?

**You do not need an SCC algorithm to answer it.** Tarjan and Kosaraju
both work and both are linear, but they compute far more than asked —
the *partition* into components — when the question is a yes/no about
whether there is exactly one. Two graph searches from a single fixed
vertex settle it.

**The reduction that makes it cheap.** Fix city `1`. If `1` reaches
everything and everything reaches `1`, then for any pair `u, v` the
route `u → 1 → v` exists, so the graph is strongly connected. The
converse is trivial. So a global claim about `n²` ordered pairs
collapses to two claims about one vertex.

**The second claim needs a reversed graph.** "Everything reaches `1`"
is not something a forward search from `1` can see. Flip every edge
and ask the *same* forward question again: in `Gᴿ`, the set reachable
from `1` is exactly the set that reaches `1` in `G`.

---

## 3. Brute force

**The honest first idea: check the definition literally.** Run a BFS
from every city and confirm each one reaches all `n − 1` others. The
first BFS that comes up short hands you the witness pair directly.

**Cost.** Time `O(n · (n + m))`, space `O(n + m)`.

```
per BFS   = n + m = 10⁵ + 2·10⁵ = 3·10⁵ ops
n BFS     = 10⁵ × 3·10⁵ = 3 × 10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** one traversal is trivially affordable; a hundred
thousand of them is five minutes of compute against a one second wall.

- `n + m` — cost of a single BFS over the whole flight network
- `n` — the number of candidate start cities

**A middle idea that works but overshoots: run Kosaraju.** Compute all
SCCs in `O(n + m)`, then answer `YES` iff there is exactly one. Same
asymptotics as the intended solution, roughly three times the code,
and it still needs the reversed graph. Knowing that the *check* is
strictly easier than the *partition* is the point of this problem.

---

## 4. Optimal approach

Two linear sweeps from city `1`: one on the graph, one on its
transpose. Anything missed in sweep 1 is unreachable *from* `1`;
anything missed in sweep 2 cannot reach `1`.

```
  edges     1→2   2→3   3→1   1→4   3→4

  pass 1 — BFS from 1 on G
      1 ─► 2 ─► 3          1 ─► 4
      visited {1,2,3,4}    seen = 4 = n     ok

  pass 2 — BFS from 1 on G reversed
      reversed  2→1  3→2  1→3  4→1  4→3
      1 ─► 3 ─► 2
      visited {1,3,2}      seen = 3 < n     fail
                           city 4 missing

  4 cannot reach 1   ⇒   print  NO  then  "4 1"
```

**Read it as:** the first sweep tests "city 1 is a source for the whole
map", the second tests "city 1 is a sink for the whole map"; together
they force every pair to be connected through city 1.

- `G` — the flight graph as given, edges pointing the way you fly
- `Gᴿ` — the same graph with every arrow reversed
- `seen` — how many cities the sweep marked

**Steps.**

1. Read the `m` pairs once into `ea[]`/`eb[]` and, in the same pass,
   count out-degrees into `stF[]` and in-degrees into `stR[]`.
2. Prefix-sum both count arrays into CSR offsets and scatter the
   edges: `toF[]` for `G`, `toR[]` for `Gᴿ`.
3. BFS from `1` over `toF`. If `seen < n`, take any unvisited `x` and
   print `NO` then `1 x` — you cannot get from `1` to `x`.
4. BFS from `1` over `toR`. If `seen < n`, take any unvisited `x` and
   print `NO` then `x 1` — you cannot get from `x` to `1`.
5. Otherwise print `YES`.

**Invariant.** After a sweep, `vis[v]` is true exactly when `v` lies on
some directed path from `1` in the graph that sweep walked.

**Why the pair ordering flips between the passes.** Pass 1 fails at
`x` because the path `1 ⇝ x` is missing, so the witness is `1 x`. Pass
2 walks reversed edges, so a miss at `x` means the *original* path
`x ⇝ 1` is missing, and the witness is `x 1`. Printing `1 x` after
pass 2 is the single most common wrong answer on this task — that pair
is very often perfectly reachable.

**Why BFS and not DFS here.** Both are `O(n + m)` and either answers
the question. BFS wins on this input size for one blunt reason: at
`n = 10⁵` a recursive DFS on a path-shaped flight network is `10⁵`
nested frames against the JVM's `~512 kB` default stack, which CSES
reports as a runtime error. A BFS is a flat `int[] q` with two cursors
— no recursion, no `1 << 26` thread, no risk. This is toolkit trap 5,
and it is the reason every traversal in this file is a while-loop.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] q;

    // BFS over a CSR graph; marks vis[], returns nodes reached
    static int bfs(int src, int[] st, int[] to, boolean[] vis) {
        int qh = 0, qt = 0, seen = 1;
        vis[src] = true;
        q[qt++] = src;
        while (qh < qt) {
            int u = q[qh++];
            for (int e = st[u]; e < st[u + 1]; e++) {
                int v = to[e];
                if (!vis[v]) {
                    vis[v] = true;
                    q[qt++] = v;
                    seen++;
                }
            }
        }
        return seen;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] stF = new int[n + 2], stR = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a;
            eb[i] = b;
            stF[a + 1]++;          // out-degree of a
            stR[b + 1]++;          // in-degree of b
        }
        for (int v = 0; v <= n; v++) {
            stF[v + 1] += stF[v];
            stR[v + 1] += stR[v];
        }
        int[] toF = new int[m], toR = new int[m];
        int[] pf = Arrays.copyOf(stF, n + 2);
        int[] pr = Arrays.copyOf(stR, n + 2);
        for (int i = 0; i < m; i++) {
            toF[pf[ea[i]]++] = eb[i];
            toR[pr[eb[i]]++] = ea[i];
        }

        q = new int[n + 1];
        boolean[] vis = new boolean[n + 1];
        if (bfs(1, stF, toF, vis) < n) {      // 1 cannot reach x
            int x = 1;
            while (vis[x]) x++;
            io.println("NO");
            io.println("1 " + x);
            io.flush();
            return;
        }
        boolean[] rev = new boolean[n + 1];
        if (bfs(1, stR, toR, rev) < n) {      // x cannot reach 1
            int x = 1;
            while (rev[x]) x++;
            io.println("NO");
            io.println(x + " 1");
            io.flush();
            return;
        }
        io.println("YES");
        io.flush();
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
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

        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| BFS from every city | `O(n(n+m))` | `O(n+m)` | ~300 s — TLE |
| Kosaraju, then `k == 1` | `O(n+m)` | `O(n+m)` | AC, 3× the code |
| Two BFS from city 1 | `O(n+m)` | `O(n+m)` | `6·10⁵` — AC |

Memory: four `int[2·10⁵]` edge arrays plus two `boolean[10⁵]` marks is
about 3.5 MB — an eighth of the limit.

---

## 7. Gotchas

- **Reverse pass prints `x 1`, forward pass prints `1 x`.** Getting
  this backwards is the classic wrong answer: the flipped pair is
  usually reachable, so the judge rejects a witness that proves
  nothing. Say the direction out loud as you write each branch.
- **You must build the transpose explicitly.** There is no way to walk
  a CSR graph backwards; scatter a second `toR[]` in the same pass
  that builds `toF[]`, using in-degrees as the offsets.
- **No recursion anywhere.** A recursive DFS over `10⁵` cities in a
  chain overflows the JVM stack and CSES reports a runtime error, not
  a wrong answer — which is a confusing thing to debug. Toolkit trap 5.
- **`n = 1` is `YES`.** A single city trivially reaches every *other*
  city, of which there are none. The code handles it: both sweeps see
  `seen = 1 = n`. Do not special-case it into `NO`.
- **Self-loops and duplicate flights are harmless.** They add edges
  that a BFS ignores after the first visit. No de-duplication needed —
  that would cost a hash set per edge for zero gain.
- **Any valid witness is accepted.** This task has a checker, so do
  not chase the sample's exact pair. Say so in an interview too:
  "there are many witnesses; I will emit the first one I find."

---

## 8. Interview angle

- **The probe is the reduction, not the code.** They want to hear
  "for any `u, v` the route `u → 1 → v` exists, so checking one fixed
  vertex both ways is sufficient." Two sentences, and the `O(n²)`
  pair-checking framing disappears.
- **Expect "why not just run SCC?"** Correct answer: you can, and it
  is the same complexity — but the check is strictly weaker than the
  partition, and weaker means less code and fewer bugs under time
  pressure. Then add that if they *also* want the components, CSES
  1683 is the next problem and Kosaraju reuses this exact transpose.
- **Expect "what changes for an undirected graph?"** It collapses to a
  single BFS — no transpose, because reachability is symmetric. The
  fact that you need two passes is precisely what directedness costs.
- **Transfers to** Kosaraju's first phase, deadlock and reachability
  analysis in dependency graphs, and any "can every service call every
  other service" question in a microservice topology audit.
