# 34. Police Chase

> **CSES 1695** · [Task page](https://cses.fi/problemset/task/1695)
> **Difficulty** ★★★★☆ · **Pattern** Minimum edge cut via max-flow
> **LeetCode cousin** none — pure CP. Min-cut is the flow theorem
> LeetCode never gets to
> **Harness** BufferedReader is fine (`m ≤ 1000` lines)

---

## 1. The problem

A city has `n` crossings and `m` **two-way** streets. A robber will
drive from crossing `1` (the bank) to crossing `n` (the harbour).
Close the **minimum number of streets** so that no route from `1` to
`n` survives, and say which streets you closed.

**Input.** First line `n` and `m`. Then `m` lines `a b` — a two-way
street between crossings `a` and `b`.

**Output.** First `k`, the minimum number of streets to close. Then
`k` lines, each naming one closed street by its two crossings.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `2 ≤ n ≤ 500` |
| `m` | `1 ≤ m ≤ 1000` |
| `a`, `b` | `1 ≤ a,b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
4 5
1 2
1 3
2 3
3 4
1 4

Output
2
3 4
1 4
```

Crossing `4` touches exactly two streets, `3-4` and `1-4`, so closing
both is clearly enough — and one street is never enough, because two
edge-disjoint routes (`1→4` and `1→3→4`) exist. Any valid minimum cut
is accepted.

---

## 2. What is really being asked

**This is the minimum s-t edge cut, and by the max-flow min-cut
theorem that number is the max flow with every street at capacity 1.**
The whole problem is one theorem plus the ability to *read the cut
back out* of the residual graph, which is the part people forget.

**Why unit capacity.** You pay 1 to close a street regardless of how
much traffic it carries, so a cut's cost is just how many streets
cross it. Give every street capacity 1 and the minimum cut capacity
becomes the minimum number of streets.

**Why max-flow equals min-cut, in one sentence.** Every unit of flow
from `1` to `n` must cross every cut, so `flow ≤ cut` always; and when
the flow is maximum, the set of vertices still reachable from `1` in
the residual graph forms a cut whose every crossing edge is saturated,
giving `cut ≤ flow`. Equality, and the construction of the cut, fall
out of the same argument.

**So the algorithm is: run Dinic, then BFS once more.** Let `S` be the
vertices reachable from `1` along edges with residual capacity left.
Source is in `S`, sink is not (otherwise the flow was not maximum).
Every original street with one endpoint in `S` and the other outside
is in the cut. That is it.

**The undirected twist.** CSES 1694 used forward capacity `c` and
reverse `0`. A two-way street is modelled as forward `1` and reverse
`1` — the residual partner *is* the other direction of travel, and the
arithmetic still works out: pushing one unit forward leaves
`(0, 2)`, so that street is saturated in the forward sense and the
undo credit is still intact.

---

## 3. Brute force

**The honest first idea: try every subset of streets to close.** For
`k = 0, 1, 2, …`, test every `k`-subset by deleting it and running a
BFS from `1`. The first `k` whose subset disconnects `n` is the
answer, and the subset is the output.

**Cost.** Time `O(C(m, k) · (n + m))`, space `O(n + m)`.

```
m = 1000, and k can be as large as 1000
C(1000, 3) ≈ 1.66·10⁸ subsets, each needing a 1500-step BFS
                             ⇒ 2.5·10¹¹ ops ⇒ ~40 min at k = 3
C(1000, 10) ≈ 2.6·10²³      ⇒ not a number you can iterate
```

**Read it as:** the cost is combinatorial in the *answer*, so even a
small cut is unreachable and a large one is unthinkable.

- `C(m, k)` — "m choose k", the number of ways to pick `k` streets out
  of `m`
- `n + m = 1500` — the cost of one connectivity check

**The near-miss worth naming.** Menger's theorem says the minimum edge
cut equals the maximum number of **edge-disjoint** paths from `1` to
`n`. That suggests a greedy: find a path by BFS, delete its edges,
repeat. It is `O(k · m)` and fast — and it is wrong, for exactly the
reason greedy flow is wrong. A first path can use an edge that two
later paths both needed. Residual edges are the repair, and once you
add them the greedy *is* Ford-Fulkerson.

---

## 4. Optimal approach

```
   the sample city                streets are two-way

            ┌───┐
       ┌────│ 1 │────┐
       │    └─┬─┘    │
       │      │      │
     ┌─▼─┐  ┌─▼─┐    │
     │ 2 │──│ 3 │    │
     └───┘  └─┬─┘    │
              │      │
            ┌─▼─┐    │
            │ 4 │◀───┘
            └───┘

   max flow 1 → 4 with every street at capacity 1:
       route 1→4       pushes 1
       route 1→3→4     pushes 1
       total flow = 2      (and 4 has only 2 streets, so 2 is max)

   residual BFS from crossing 1 after the flow:
       1→2  still free       ⇒  2 ∈ S
       2→3  still free       ⇒  3 ∈ S
       3→4  saturated        ⇒  4 stays out
       1→4  saturated

       S = {1, 2, 3}                 T = {4}
       ────────────────────────────────────────
       streets with one end in each:  3-4,  1-4
```

**Read it as:** the cut is not something you search for — it is
whatever is left standing between the part of the city the flow can
still reach and the part it cannot.

- `S` — crossings reachable from `1` in the residual graph
- "saturated" — residual capacity `0`, i.e. that street already
  carries its single unit in that direction

**Steps.**

1. Build a Dinic graph. For each street `a b`, append the arc pair
   `(a→b, cap 1)` and `(b→a, cap 1)` — **both** capacity 1, because
   the street is two-way.
2. Run Dinic from `1` to `n`. The returned flow is `k`.
3. BFS from `1` over arcs with `cap > 0`, marking `reach[]`. This is
   exactly the last (failed) BFS of Dinic, so you can reuse `level[]`
   instead of redoing it.
4. Walk the original street list. Street `i` is in the cut iff
   `reach[a_i] != reach[b_i]`. Print it in the input's own orientation.
5. The number of such streets is `k` — if it is not, the flow was not
   maximum and something is wrong upstream.

**Invariant.** After the final phase, no residual path from `1` to `n`
exists; therefore every arc leaving `S` is saturated, and the arcs
leaving `S` are exactly the streets to close.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] head, nxt, to, cap, level, it;
    static int cnt = 0, n;

    // a two-way street: BOTH directions get capacity 1
    static void addStreet(int u, int v) {
        to[cnt] = v; cap[cnt] = 1;
        nxt[cnt] = head[u]; head[u] = cnt++;
        to[cnt] = u; cap[cnt] = 1;
        nxt[cnt] = head[v]; head[v] = cnt++;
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
                    cap[e ^ 1] += d;
                    return d;
                }
            }
        }
        level[u] = -1;               // dead end for this phase
        return 0;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int m = io.nextInt();
        head = new int[n + 1];
        Arrays.fill(head, -1);
        nxt = new int[2 * m];
        to = new int[2 * m];
        cap = new int[2 * m];
        level = new int[n + 1];
        it = new int[n + 1];
        int[] ea = new int[m], eb = new int[m];

        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            addStreet(a, b);
        }

        int[] q = new int[n + 1];
        int flow = 0;                // at most m = 1000: int is fine
        while (bfs(1, n, q)) {
            System.arraycopy(head, 0, it, 0, n + 1);
            int f;
            while ((f = dfs(1, n, Integer.MAX_VALUE)) > 0) flow += f;
        }

        // the final bfs failed, so level[v] >= 0 marks exactly S
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < m; i++) {
            boolean aInS = level[ea[i]] >= 0;
            boolean bInS = level[eb[i]] >= 0;
            if (aInS != bInS)        // street crosses the cut
                out.append(ea[i]).append(' ')
                   .append(eb[i]).append('\n');
        }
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

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Every subset of streets | `O(C(m,k)·(n+m))` | `O(n+m)` | dead at `k = 3` |
| Greedy edge-disjoint paths | `O(k · m)` | `O(n+m)` | fast, **wrong** |
| Dinic + residual BFS | `O(E √E)` unit caps | `O(n+m)` | `~3·10⁴` — AC |

With every capacity equal to 1 Dinic's bound tightens from `O(V² E)`
to `O(E √E)` — `1000 × 32 ≈ 3.2·10⁴` arc visits. Microseconds. The
whole program is dominated by reading the input.

---

## 7. Gotchas

- **Both directions get capacity 1, not `(1, 0)`.** This is the single
  line that separates this problem from CSES 1694. A directed pair
  models a one-way street and silently answers a different question;
  the sample still passes, because the sample happens not to need a
  reverse traversal.
- **Read the cut from the residual graph, not from the saturated
  edges.** "Print every saturated street" is wrong: a street can be
  saturated and sit entirely inside `S`, carrying flow that later
  routes around. Only the `S`-to-`T` boundary is the cut, and the
  count of boundary streets is exactly the flow value.
- **Reuse `level[]` from the last failed BFS.** When Dinic stops, the
  most recent BFS already computed reachability in the final residual
  graph, and `level[v] >= 0` is precisely `v ∈ S`. Running a fresh
  BFS is harmless but redundant — just never run it *before* the last
  augmentation.
- **`int` is correct here, and that is worth noticing.** The flow is
  bounded by `m = 1000`, so unlike CSES 1694 there is no `long`
  requirement. Reaching for `long` out of habit is not wrong, but
  knowing *why* it is unnecessary is the point of the exercise.
- **Print the streets in the input's orientation.** `a b` as given.
  The checker accepts any valid minimum cut, so the orientation and
  the order do not matter — but printing a street that does not exist,
  or printing `k` and then a different number of lines, does.
- **Recursion depth is bounded by `n ≤ 500`.** Safe on the default
  stack, same reasoning as CSES 1694. Do not generalise this recursive
  Dinic to a `10⁵`-vertex flow network without converting the DFS to
  an explicit stack per 00-Java-Toolkit.md §4.3.

---

## 8. Interview angle

- **The probe is "how do you recover the cut, not just its size?"**
  Almost everyone can quote max-flow min-cut. The separating question
  is the residual-reachability construction, and it takes one BFS.
- **Expect "prove the cut you printed is minimum."** Two halves: every
  path crosses the cut so `flow ≤ cut`; and every boundary arc is
  saturated with every reverse boundary arc empty, so the cut's
  capacity equals the flow. Say both halves.
- **Expect "what about a minimum *vertex* cut?"** Split each vertex
  `v` into `v_in → v_out` with capacity 1 and give every original edge
  infinite capacity. Same solver, different model — this is the
  standard follow-up and it is how CSES 1711's siblings are built.
- **Transfers to** no LeetCode problem directly, but the modelling
  reflex — "cost to sever equals capacity, so this is a cut" — is what
  turns image segmentation, project selection, and closure problems
  into flow problems in interviews that go past the standard set.
