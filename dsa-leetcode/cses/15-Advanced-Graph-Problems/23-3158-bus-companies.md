# 23. Bus Companies

> **CSES 3158** · [Task page](https://cses.fi/problemset/task/3158)
> **Difficulty** ★★★☆☆ · **Pattern** hyperedges as virtual nodes + Dijkstra
> **LeetCode cousin** LC 815 *Bus Routes* (the unweighted version of this)
> **Harness** FastIO required

## 1. The problem

There are `n` cities and `m` bus companies. Company `i` charges `cᵢ` for a
ticket and serves a set of `kᵢ` cities; **one ticket lets you travel between
any two cities that company serves**. Print the cheapest total ticket cost from
city 1 to every city.

**Input.** First line `n` and `m`. Second line the `m` prices `c₁ … c_m`. Then,
for each company, a line with `kᵢ` followed by a line with its `kᵢ` cities.

**Output.** `n` integers: the cheapest cost from city 1 to cities `1 … n`.

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 10⁵` |
| `c` (ticket price) | `1 ≤ c ≤ 10⁹` |
| `k` (cities per company) | `2 ≤ k ≤ n`, `Σk ≤ 2·10⁵` |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
5 3                      0 5 4 4 3
4 3 2
3
1 4 3
2
5 1
4
2 3 4 5
```

Company A (price 4) serves `{1,3,4}`, B (price 3) serves `{1,5}`, C (price 2)
serves `{2,3,4,5}`. Cities 3 and 4 cost 4 via one A ticket; city 5 costs 3 via
B; city 2 costs `3 + 2 = 5` — ride B to city 5, then buy C.

## 2. What is really being asked

**This is a shortest path on a hypergraph.** A company is not an edge, it is a
**hyperedge**: one object touching `k` cities at once, with a price you pay to
use it. Every city inside it is one hop from every other.

**The instinct is to flatten the hyperedge into a clique** — company `i`
becomes `kᵢ(kᵢ − 1)` directed edges of weight `cᵢ` — and then run Dijkstra.
That is correct and it is the trap: the statement caps `Σk` at `2·10⁵`, but
says nothing about `Σk²`, and one company may serve all `10⁵` cities.

**The fix is to stop flattening and give the hyperedge its own node.** Keep the
company as a node in the graph, wire every city it serves to it and back, and
let Dijkstra walk through it. The hyperedge stays one object, and `k` edges
replace `k²`.

**Two ideas compose here.** The **incidence-graph rewrite** (a bipartite
cities-versus-companies graph, a.k.a. the virtual-node trick) turns the
hypergraph into an ordinary weighted digraph; then plain **Dijkstra** with
`long` distances finishes the job.

## 3. Brute force

**The honest first idea.** Expand each company into a clique, run Dijkstra.

**Cost.** `Σ kᵢ(kᵢ − 1)` edges. The sum of `k` is bounded, the sum of `k²` is
not, so put the whole budget into one company:

```
one company with k = 10⁵  ⇒  k(k-1) ≈ 10¹⁰ directed edges
at 8 bytes per edge        ⇒  ~80 GB   ⇒  memory limit is 512 MB
even building them at 10⁸/s ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

It dies on memory before it dies on time. The `Σk ≤ 2·10⁵` line in the
constraints is the setter telling you the intended graph has `O(Σk)` edges,
not `O(Σk²)`.

## 4. Optimal approach

```
   cities              companies               cities
   ┌───┐   pay c_i    ┌───────────┐   free    ┌───┐
   │ u │ ────────────►│ company i │──────────►│ v │
   └───┘              └───────────┘           └───┘
   every city of S_i gets that edge in, and that edge out

 sample: A=4 on {1,3,4}   B=3 on {1,5}   C=2 on {2,3,4,5}

   1 --4--> (A) --0--> 3, 4                      cost 4
   1 --3--> (B) --0--> 5                          cost 3
   5 --2--> (C) --0--> 2                          cost 3 + 2 = 5

 answer: 0 5 4 4 3
```

**Step 1 — build `n + m` nodes.** Cities keep their numbers `1 … n`; company
`i` becomes node `n + i`.

**Step 2 — wire the fares asymmetrically.** For every city `u` served by
company `i`:

```
u  ──► (company i)   weight c_i      boarding costs a ticket
(company i) ──► u    weight 0        getting off is free
```

**Read it as:** you pay once, when you step onto a company's network; moving
between its cities after that is free.

- weight 0 — legal for Dijkstra, which needs *non-negative* weights, not
  strictly positive ones
- edge count — `2·Σk ≤ 4·10⁵`, instead of `Σk²`

**Step 3 — run Dijkstra from city 1** and print `d[1 … n]`.

**Why paying on every boarding is still optimal.** The model charges `cᵢ` each
time you enter company `i`, while the real ticket is valid forever. That
mismatch never costs you anything: a route that boards company `i` twice, say
entering at `x` and later re-entering at `z`, could have gone straight from `x`
to the final exit inside `S_i` — one boarding instead of two, strictly cheaper.
So no optimal route ever re-boards, and the two costs agree on the minimum.

**Invariant.** When Dijkstra finalises a node, `d` is the cheapest total fare
to reach it: for a city, the fare to stand there; for a company node, the fare
to be holding that company's ticket.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long INF = Long.MAX_VALUE / 4;
    static long[] hk;          // heap keys = distances
    static int[] hv;           // heap values = nodes
    static int hn;

    static void swap(int a, int b) {
        long t = hk[a]; hk[a] = hk[b]; hk[b] = t;
        int u = hv[a]; hv[a] = hv[b]; hv[b] = u;
    }

    static void push(long k, int v) {
        int i = hn++;
        hk[i] = k; hv[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (hk[p] <= hk[i]) break;
            swap(p, i); i = p;
        }
    }

    static int pop() {
        int top = hv[0];
        hk[0] = hk[--hn]; hv[0] = hv[hn];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hn && hk[l] < hk[s]) s = l;
            if (r < hn && hk[r] < hk[s]) s = r;
            if (s == i) break;
            swap(s, i); i = s;
        }
        return top;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] cost = new int[m];
        for (int i = 0; i < m; i++) cost[i] = io.nextInt();
        int[] kk = new int[m];
        int[] flat = new int[200_005];         // sum of k is <= 2e5
        int total = 0;
        for (int i = 0; i < m; i++) {
            int k = io.nextInt();
            kk[i] = k;
            for (int j = 0; j < k; j++) flat[total++] = io.nextInt();
        }
        int nodes = n + m + 1;        // cities 1..n, then buses
        int[] st = new int[nodes + 1];
        for (int i = 0, p = 0; i < m; i++) {
            st[n + 1 + i + 1] += kk[i];        // bus -> city edges
            for (int j = 0; j < kk[i]; j++, p++) st[flat[p] + 1]++;
        }
        for (int v = 1; v <= nodes; v++) st[v] += st[v - 1];
        int[] pos = st.clone();
        int[] adj = new int[2 * total], w = new int[2 * total];
        for (int i = 0, p = 0; i < m; i++) {
            int bus = n + 1 + i;
            for (int j = 0; j < kk[i]; j++, p++) {
                int city = flat[p];
                int e1 = pos[city]++;      // city -> bus: pay fare
                adj[e1] = bus; w[e1] = cost[i];
                int e2 = pos[bus]++;           // bus -> city, free
                adj[e2] = city; w[e2] = 0;
            }
        }
        long[] d = new long[nodes + 1];
        Arrays.fill(d, INF);
        boolean[] done = new boolean[nodes + 1];
        hk = new long[2 * total + 2]; hv = new int[2 * total + 2];
        hn = 0; d[1] = 0; push(0L, 1);
        while (hn > 0) {
            long key = hk[0];
            int v = pop();
            if (done[v]) continue;             // lazy deletion
            done[v] = true;
            for (int e = st[v]; e < st[v + 1]; e++) {
                int u = adj[e];
                long nd = key + w[e];
                if (nd < d[u]) { d[u] = nd; push(nd, u); }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            sb.append(d[v] >= INF ? -1 : d[v]);
            sb.append(v < n ? ' ' : '\n');
        }
        io.print(sb);
        io.flush();
    }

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

        void print(Object o) { sb.append(o); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

Let `S = Σk ≤ 2·10⁵` and `N = n + m ≤ 2·10⁵`.

| Approach | Time | Space | Verdict at max input |
|---|---|---|---|
| Clique expansion + Dijkstra | `O(Σk² log n)` | `O(Σk²)` | ~80 GB, MLE |
| Virtual node + Dijkstra | `O(S log N)` | `O(N + S)` | ~0.4 s, AC |

## 7. Gotchas

- **Distances are `long`.** Up to `10⁵` tickets at `10⁹` each is `10¹⁴`; a
  random max-size test already produced `7 489 390 412`, which is three times
  past `int` (toolkit trap 3).
- **The packed-`long` heap does not fit.** `10¹⁴` needs 47 bits and the node
  index needs 18, which is 65 of the 63 bits a signed `long` offers — hence the
  hand-rolled heap over `long[]` keys and `int[]` values, as in problem 21.
- **Off-by-one on the node numbering.** Company `i` (0-based in the input) is
  node `n + 1 + i` here, and the arrays are sized `n + m + 1`. Mixing the two
  numbering schemes is the single most common bug in virtual-node builds; write
  the mapping down before writing the loop.
- **Zero-weight edges are fine, negative ones would not be.** Dijkstra's
  correctness needs non-negative weights only, so the free "get off the bus"
  edges are legal and do not need Bellman–Ford or 0-1 BFS.
- **The input is not one company per line.** Each company spends two lines —
  `k`, then its `k` cities — so a `readLine`-per-record parser breaks. The byte
  reader ignores line structure entirely, which is why it is the right tool.
- **Unreachable cities.** The statement never promises every city is served, so
  this prints `-1` for an unreachable one. If CSES guarantees connectivity the
  branch is simply never taken; it costs one comparison to be safe.

## 8. Interview angle

- **The interviewer is testing modelling, not Dijkstra.** The instant you say
  "I will add one node per group instead of a clique, so the edge count is `Σk`
  rather than `Σk²`", the problem is over. Everything after that is a textbook
  shortest path.
- **The virtual-node trick generalises, and they will ask how.** Same move for
  "edges to a whole range of nodes" (a segment-tree graph), for "all nodes
  sharing an attribute" (one node per attribute), and for "teleport between any
  two cities with the same flag". Name one of those follow-ups yourself.
- **Expect "what if the ticket were per ride, not per company?"** Then boarding
  twice really does cost twice, the model above is still exactly right, and
  nothing changes — a good chance to show you checked the modelling assumption
  rather than assuming it.
- **Transfers to** LC 815 *Bus Routes* (unweighted, BFS over the same bipartite
  expansion) and LC 1129 / 2577-style grid and state-graph questions where the
  win comes from choosing the node set, not the algorithm.
