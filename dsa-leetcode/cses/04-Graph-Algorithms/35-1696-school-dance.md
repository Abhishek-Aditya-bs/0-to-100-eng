# 35. School Dance

> **CSES 1696** · [Task page](https://cses.fi/problemset/task/1696)
> **Difficulty** ★★★★☆ · **Pattern** Maximum bipartite matching
> **LeetCode cousin** LC 1820 Maximum Number of Accepted Invitations
> — the identical problem, phrased with a grid instead of a pair list
> **Harness** BufferedReader is fine (`k ≤ 1000` lines)

---

## 1. The problem

There are `n` boys and `m` girls, and `k` known pairs who are willing
to dance together. Form as many dancing pairs as possible, where each
pair is one boy and one girl and **nobody appears in two pairs**.
Print the maximum number of pairs and one arrangement achieving it.

**Input.** First line `n`, `m`, `k`. Then `k` lines `a b` — boy `a`
and girl `b` are willing to dance together.

**Output.** First `r`, the maximum number of pairs. Then `r` lines,
each a boy and a girl who dance together.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n,m ≤ 500` |
| `k` | `1 ≤ k ≤ 1000` |
| `a` | `1 ≤ a ≤ n` |
| `b` | `1 ≤ b ≤ m` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
3 2 4
1 1
1 2
2 1
3 1

Output
2
1 2
3 1
```

Three of the four willing pairs involve girl `1`, and she can dance
only once. So at most one of `{B1,B2,B3}` pairs with `G1`, plus `B1`
with `G2` — two pairs. Pairing `B1` with `G2` frees `G1` for `B3`.
Any maximum arrangement is accepted.

---

## 2. What is really being asked

**This is maximum bipartite matching, with the bipartition handed to
you for free.** Boys on one side, girls on the other, willing pairs as
edges, "nobody twice" as the matching condition. Most matching
problems in interviews hide the bipartition; this one does not, which
makes it the right problem on which to learn the machinery.

**Matching is max-flow with all capacities equal to 1.** Add a super
source `S` with one arc of capacity 1 into every boy, and a super sink
`T` with one arc of capacity 1 out of every girl. The capacity-1 arcs
at `S` and `T` are what enforce "at most one partner each"; the
capacity-1 pair arcs are what enforce "use each willingness once".
Then max flow = max matching, and each saturated pair arc is a pair in
the answer.

**The interesting part is why a greedy is not enough.** Match boys in
order, each to his first free girl: `B1`–`G1`, then `B2` is stuck,
then `B3` is stuck. One pair. The true answer is two. The greedy made
a locally fine choice that cost a globally better one.

**Augmenting paths are the repair, and they are the same repair as
residual edges.** When `B2` finds `G1` taken, ask whether `G1`'s
current partner `B1` has somewhere else to go. He does — `G2`. So flip
the whole chain: `B2`–`G1` on, `B1`–`G1` off, `B1`–`G2` on. Net effect,
one extra pair. That alternating chain *is* an augmenting path in the
flow network, and the residual arc `G1 → B1` is what lets the solver
find it without any special-case code.

---

## 3. Brute force

**The honest first idea: recursive assignment.** Go boy by boy. Each
boy either sits out or takes one of the girls willing to dance with
him and still free. Recurse, keep the best count.

**Cost.** Time `O((d+1)ⁿ)` where `d` is a boy's average number of
options, space `O(n)`.

```
k = 1000 willing pairs over n = 500 boys ⇒ average d ≈ 2
assignments ≈ 3⁵⁰⁰ ≈ 10²³⁸
Java does ~10⁸ simple ops/s ⇒ longer than the universe ⇒ TLE (1.00 s)
```

**Read it as:** the search branches once per boy, so the cost is
exponential in the number of boys, not in the answer.

- `d` — willing partners per boy, `k / n` on average
- `(d + 1)` — his options, plus the option of sitting out

**The near-miss worth naming.** Plain greedy — each boy takes the
first free willing girl — is `O(k)` and gets `1` on the four-line
sample where the answer is `2`. It is not a bad heuristic; it is
simply not a maximum. Kuhn's algorithm is *exactly* this greedy plus
the sentence "if she is taken, ask her partner to move", applied
recursively. That one sentence is the whole difference between `O(k)`
and correct.

---

## 4. Optimal approach

Build the flow network, then run Dinic. Number the vertices
`S = 0`, boys `1 … n`, girls `n+1 … n+m`, `T = n+m+1`.

```
        capacity 1 on every single arc

   ┌───┐     ┌────┐  willing   ┌────┐     ┌───┐
   │ S │────▶│ Bi │──────────▶ │ Gj │────▶│ T │
   └───┘     └────┘   pairs    └────┘     └───┘
     one arc                              one arc
     per boy                              per girl
```

**Read it as:** the arcs at `S` cap each boy at one partner, the arcs
at `T` cap each girl at one partner, and the middle arcs are the
willingness list — so any integral flow is a legal arrangement and the
maximum flow is a maximum arrangement.

- `S`, `T` — invented vertices, not people
- "integral flow" — with all capacities `1`, every arc carries `0` or
  `1`, so the flow reads back as a set of pairs with no rounding

Now the augmenting-path story on the sample. Willing pairs are
`B1–G1`, `B1–G2`, `B2–G1`, `B3–G1`:

```
step 1   B1 is free, G1 is free        ⇒ match B1–G1
         matching: { B1–G1 }

step 2   B2 wants G1, but she is taken by B1.
         Does B1 have another option?  Yes: G2, and G2 is free.
         augmenting path:  B2 ─▶ G1 ─▶ B1 ─▶ G2
                            add   drop   add
         matching: { B2–G1, B1–G2 }        size 1 → 2

step 3   B3 wants G1, taken by B2.
         B2's only option is G1, so the chain dies.
         no augmenting path  ⇒  the matching is maximum

answer: 2 pairs
```

**Read it as:** an augmenting path alternates unmatched, matched,
unmatched, … and flipping every edge along it always nets exactly one
extra pair; a matching is maximum precisely when no such path exists.

- "flip" — matched edges on the path become unmatched and vice versa
- `B2 ─▶ G1 ─▶ B1` — the middle hop is the residual arc, travelling
  backwards along an edge that currently carries flow

**Steps.**

1. Read `n`, `m`, `k`. Vertices: `S = 0`, boys `1..n`, girls
   `n+1..n+m`, `T = n+m+1`.
2. `addEdge(S, boy, 1)` for every boy; `addEdge(girl, T, 1)` for every
   girl; `addEdge(a, n + b, 1)` for every willing pair, **remembering
   the arc index** of each pair.
3. Run Dinic from `S` to `T`. The flow is `r`.
4. A pair arc with `cap == 0` is one that carried its single unit —
   print that boy and girl. Exactly `r` arcs will be saturated.

**Invariant.** Every intermediate flow is integral and therefore is
itself a legal (not yet maximum) arrangement; each augmentation
increases its size by exactly one.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] head, nxt, to, cap, level, it;
    static int cnt = 0;

    // returns the index of the forward arc
    static int addEdge(int u, int v, int c) {
        int id = cnt;
        to[cnt] = v; cap[cnt] = c;
        nxt[cnt] = head[u]; head[u] = cnt++;
        to[cnt] = u; cap[cnt] = 0;
        nxt[cnt] = head[v]; head[v] = cnt++;
        return id;
    }

    static boolean bfs(int s, int t, int[] q) {
        Arrays.fill(level, -1);
        int qh = 0, qt = 0;
        level[s] = 0; q[qt++] = s;
        while (qh < qt) {
            int u = q[qh++];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (cap[e] > 0 && level[v] < 0) {
                    level[v] = level[u] + 1;
                    q[qt++] = v;
                }
            }
        }
        return level[t] >= 0;
    }

    static int dfs(int u, int t, int f) {
        if (u == t) return f;
        for (; it[u] != -1; it[u] = nxt[it[u]]) {
            int e = it[u], v = to[e];
            if (cap[e] > 0 && level[v] == level[u] + 1) {
                int d = dfs(v, t, Math.min(f, cap[e]));
                if (d > 0) {
                    cap[e] -= d;
                    cap[e ^ 1] += d;   // the "ask her to move" arc
                    return d;
                }
            }
        }
        level[u] = -1;
        return 0;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), k = io.nextInt();

        int V = n + m + 2;           // S = 0, T = n + m + 1
        int S = 0, T = n + m + 1;
        int arcs = 2 * (n + m + k);
        head = new int[V];
        Arrays.fill(head, -1);
        nxt = new int[arcs];
        to = new int[arcs];
        cap = new int[arcs];
        level = new int[V];
        it = new int[V];

        for (int b = 1; b <= n; b++) addEdge(S, b, 1);
        for (int g = 1; g <= m; g++) addEdge(n + g, T, 1);

        int[] pa = new int[k], pb = new int[k], pid = new int[k];
        for (int i = 0; i < k; i++) {
            int a = io.nextInt(), b = io.nextInt();
            pa[i] = a; pb[i] = b;
            pid[i] = addEdge(a, n + b, 1);
        }

        int[] q = new int[V];
        int flow = 0;                // at most min(n, m) = 500
        while (bfs(S, T, q)) {
            System.arraycopy(head, 0, it, 0, V);
            int f;
            while ((f = dfs(S, T, Integer.MAX_VALUE)) > 0) flow += f;
        }

        StringBuilder out = new StringBuilder();
        for (int i = 0; i < k; i++)
            if (cap[pid[i]] == 0)    // that willing pair carried 1
                out.append(pa[i]).append(' ')
                   .append(pb[i]).append('\n');

        io.println(flow);
        io.print(out);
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m, k |
|---|---|---|---|
| Recursive assignment | `O(3ⁿ)` | `O(n)` | `10²³⁸` — TLE |
| Greedy first-free girl | `O(k)` | `O(n+m)` | fast, **wrong** |
| Kuhn's augmenting paths | `O(V · E)` | `O(V+E)` | `5·10⁵` — AC |
| Dinic, unit capacities | `O(E √V)` | `O(V+E)` | `~3·10⁴` — AC |

Both correct rows pass with enormous margin. Kuhn's is about thirty
lines and is what most people write for a pure matching; Dinic is
reused verbatim from CSES 1694 and 1695 and keeps working when the
next problem adds capacities. Learn Dinic once, spend it four times.

`E √V` here is `2000 × √1002 ≈ 6.3·10⁴` arc visits — microseconds.

---

## 7. Gotchas

- **Girls need their own vertex numbers.** `addEdge(a, n + b, 1)`, not
  `addEdge(a, b, 1)`. Reusing the boy numbering for girls silently
  merges boy `3` with girl `3` and produces a smaller, still
  plausible-looking answer. This is the single most common bug here.
- **The `S` and `T` arcs are the constraint, not decoration.** They
  are what makes "one partner each" true. If you only build the middle
  arcs and run flow between two arbitrary vertices, nothing bounds how
  many pairs a person joins.
- **Record the arc index when you add a pair edge.** Recovering the
  matching by scanning all arcs for `cap == 0` also catches saturated
  `S`- and `T`-arcs, which are not pairs. Keeping `pid[i]` is one
  array and removes the whole class of mistake.
- **Do not deduplicate willing pairs, and do not fear duplicates.** If
  `a b` appears twice, both arcs exist but at most one can carry flow,
  because boy `a`'s arc from `S` has capacity 1. The output is still
  correct and still has exactly `r` lines.
- **`int` everywhere.** The flow is bounded by `min(n, m) = 500`.
  Unlike CSES 1694 there is no overflow risk at all.
- **Recursion depth is bounded by the level count, ~4 here.** `S` →
  boy → girl → `T` is a four-hop network, so the Dinic DFS never
  recurses deeply. Stack depth is a non-issue; 00-Java-Toolkit.md
  §4.3 does not bite on a graph this shallow.

---

## 8. Interview angle

- **The probe is recognising a bipartition that is not stated.** Here
  it is obvious. In the real version — tasks and workers, shifts and
  nurses, ports and ships — the interviewer describes a constraint and
  waits to see whether you say "that is bipartite matching".
- **Expect "prove your matching is maximum."** Berge's theorem: a
  matching is maximum iff no augmenting path exists. Then König's
  theorem if they push further — in a bipartite graph, maximum
  matching equals minimum vertex cover, which is how "what is the
  smallest set of people whose removal kills every possible pair"
  becomes the same computation.
- **Expect "now the pairs have scores; maximise total score."** That
  is min-cost max-flow or the Hungarian algorithm — a genuinely
  different algorithm, not a tweak. Knowing the boundary is the
  valuable part.
- **Transfers to** LC 1820 Maximum Number of Accepted Invitations
  (this problem verbatim), LC 1349 Maximum Students Taking Exam
  (matching, but small enough that bitmask DP wins), and any
  "assign each X to at most one Y" scheduling question.
