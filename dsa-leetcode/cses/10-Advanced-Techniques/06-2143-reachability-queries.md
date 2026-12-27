# 06. Reachability Queries

> **CSES 2143** · [Task page](https://cses.fi/problemset/task/2143)
> **Difficulty** ★★★★★ · **Pattern** SCC condensation + blocked bitsets
> **LeetCode cousin** Course Schedule IV (LC 1462) — the DAG half only;
> LeetCode never asks the SCC half at this scale
> **Harness** FastIO required

---

## 1. The problem

You are given a **directed** graph with `n` nodes and `m` edges. It may
contain cycles. Answer `q` queries: is node `b` reachable from node `a`
by following edges forwards?

**Input.** First line: `n`, `m`, `q`. Then `m` lines with an edge
`a → b`. Then `q` lines with a query pair `a b`.

**Output.** `q` lines, `YES` or `NO`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5·10⁴` |
| `m`, `q` | `1 ≤ m, q ≤ 10⁵` |
| Graph | directed, cycles allowed |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
4 4 3
1 2
2 3
3 1
4 3
1 3
1 4
4 1

Output
YES
NO
YES
```

Nodes `1, 2, 3` form a cycle, so each reaches the others: query `1 3`
is `YES`. Nothing leaves that cycle, so `1 4` is `NO`. Node 4 has an
edge into the cycle, so `4 1` is `YES`.

---

## 2. What is really being asked

**Two classic ideas stacked, and neither works alone.**

**Idea one: cycles are noise.** If `a` and `b` lie on a common cycle,
each reaches the other, so as far as reachability is concerned they are
the *same node*. Collapse every strongly connected component to a
single vertex and the graph becomes a DAG — the **condensation**. A
query `(a, b)` becomes "is `comp(b)` reachable from `comp(a)`", and
same-component queries are automatically `YES`.

**Idea two: DAG reachability is a bitset DP** — problem 05 of this
folder, verbatim:

```
R(c) = {c} ∪ ⋃ R(d)   over every condensation edge c → d
```

**Read it as:** a component reaches itself plus everything its
successors reach; in reverse topological order each `R(d)` is final
before it is needed.

**And memory is again the real constraint.** With up to `5·10⁴`
components, full bitsets cost `n²/8 = 312 MB`. The fix is the same
block decomposition: answer the queries 4096 *target components* at a
time, 13 passes, 25 MB of live bits. That works here only because
**all queries are known up front** — this is an offline algorithm.

---

## 3. Brute force

Run a BFS or DFS per query and stop when you hit `b`.

**Cost.** Time `O(q · (n + m))`, space `O(n + m)`.

```
q = 10⁵, n + m = 1.5 × 10⁵
10⁵ × 1.5×10⁵ = 1.5 × 10¹⁰ ops
Java does ~10⁸ simple ops/s ⇒ ~150 s ⇒ TLE (limit 1.00 s)
```

**A union-find over the edges is simply wrong**, and it is the most
common wrong answer in interviews: DSU models *undirected*
connectivity, which would answer `1 4` as `YES` in the sample.
Direction matters, so you need SCC, not DSU.

---

## 4. Optimal approach

```
 original graph                 condensation (a DAG)
 ┌───────────────┐              ┌──────────────┐
 │  1 → 2 → 3    │              │  C0 = {4}    │
 │  ↑       │    │   collapse   │      │       │
 │  └───────┘    │  ─────────▶  │      ▼       │
 │      4 ──→ 3  │              │  C1 = {1,2,3}│
 └───────────────┘              └──────────────┘

 query (a,b)  →  (comp[a], comp[b])
              →  is bit comp[b] set in R(comp[a]) ?

 targets 0..nc-1 split into blocks of 4096 bits
 ┌─────────┬─────────┬── … ──┐   13 passes,
 │ 0..4095 │4096..   │       │   64 longs live per component
 └─────────┴─────────┴── … ──┘
```

1. **Kosaraju, iteratively, twice.** Pass 1 is a DFS on the graph
   recording finish order; pass 2 is a DFS on the reverse graph taking
   nodes in decreasing finish order, and each tree found is one SCC.
   Both use an explicit `int[]` stack — `n = 5·10⁴` would blow the JVM
   stack recursively (trap 5 of `00-Java-Toolkit.md`).
2. **Kosaraju numbers components in topological order.** For every
   edge `u → v` with different components, `comp[u] < comp[v]`. That
   is a free topological sort — no second Kahn pass.
3. **Build the condensation in CSR.** Keep only edges whose endpoints
   differ; duplicates are harmless, they just repeat an OR.
4. **Bucket the queries by source component** into a CSR list, so that
   the moment `R(c)` is final you can answer every query starting at
   `c` with one bit test.
5. **Block loop.** For each block of 4096 target components, zero the
   bitsets and walk `c = nc−1 … 0` (reverse topological order): set
   `c`'s own bit if it falls in the block, OR in each successor, then
   answer the bucketed queries whose target is in the block.

**Invariant.** When component `c` is reached in the backward walk,
every successor `d` (which satisfies `d > c`) already holds
`R(d) ∩ [lo, hi]`, so the OR completes `R(c) ∩ [lo, hi]`.

**The budgets.**

```
SCC        : O(n + m)             = 1.5 × 10⁵
condensed  : ≤ m edges            = 10⁵
block pass : edges × 64 words     = 6.4 × 10⁶
× 13 blocks                       = 8.3 × 10⁷ word ops
clearing   : 13 × nc × 64         = 4.2 × 10⁷
queries    : 13 × q               = 1.3 × 10⁶
memory     : nc × 4096 bits / 8   = 25 MB
```

**Read it as:** the SCC pass is linear and free; everything that costs
anything is `n · m / 64` word operations, split across 13 passes purely
to keep peak memory at 25 MB instead of 312 MB.

- `nc` — number of strongly connected components, `≤ n`
- `64 words` — 4096 bits, one block slice per component

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final int WORDS = 64;          // 64 longs = 4096 bits

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), q = io.nextInt();

        int[] ea = new int[m], eb = new int[m];
        int[] st = new int[n + 2], rst = new int[n + 2];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            st[a + 1]++; rst[b + 1]++;
        }
        for (int v = 1; v <= n; v++) {
            st[v + 1] += st[v];
            rst[v + 1] += rst[v];
        }
        int[] to = new int[m], rto = new int[m];
        int[] p1 = Arrays.copyOf(st, n + 2);
        int[] p2 = Arrays.copyOf(rst, n + 2);
        for (int i = 0; i < m; i++) {
            to[p1[ea[i]]++] = eb[i];
            rto[p2[eb[i]]++] = ea[i];
        }

        // ---- Kosaraju pass 1: DFS, record finish order ----
        int[] order = new int[n];
        int[] stk = new int[n + 1];
        int[] it = new int[n + 2];
        boolean[] vis = new boolean[n + 1];
        int oc = 0;
        for (int s = 1; s <= n; s++) {
            if (vis[s]) continue;
            int top = 0;
            stk[top++] = s; vis[s] = true; it[s] = st[s];
            while (top > 0) {
                int u = stk[top - 1];
                if (it[u] < st[u + 1]) {
                    int v = to[it[u]++];
                    if (!vis[v]) {
                        vis[v] = true; it[v] = st[v]; stk[top++] = v;
                    }
                } else {
                    order[oc++] = u; top--;
                }
            }
        }

        // ---- pass 2 on the reverse graph: component ids ----
        int[] comp = new int[n + 1];
        Arrays.fill(comp, -1);
        int nc = 0;
        for (int i = n - 1; i >= 0; i--) {
            int s = order[i];
            if (comp[s] != -1) continue;
            int top = 0;
            stk[top++] = s; comp[s] = nc;
            while (top > 0) {
                int u = stk[--top];
                for (int e = rst[u]; e < rst[u + 1]; e++) {
                    int v = rto[e];
                    if (comp[v] == -1) {
                        comp[v] = nc; stk[top++] = v;
                    }
                }
            }
            nc++;
        }
        // topological ids: edge u->v  =>  comp[u] <= comp[v]

        // ---- condensation DAG in CSR form ----
        int[] cst = new int[nc + 2];
        int cm = 0;
        for (int i = 0; i < m; i++) {
            int a = comp[ea[i]], b = comp[eb[i]];
            if (a != b) { cst[a + 1]++; cm++; }
        }
        for (int c = 0; c < nc; c++) cst[c + 1] += cst[c];
        int[] cto = new int[cm];
        int[] p3 = Arrays.copyOf(cst, nc + 2);
        for (int i = 0; i < m; i++) {
            int a = comp[ea[i]], b = comp[eb[i]];
            if (a != b) cto[p3[a]++] = b;
        }

        // ---- queries bucketed by source component ----
        int[] qa = new int[q], qb = new int[q];
        int[] qst = new int[nc + 2];
        for (int i = 0; i < q; i++) {
            qa[i] = comp[io.nextInt()];
            qb[i] = comp[io.nextInt()];
            qst[qa[i] + 1]++;
        }
        for (int c = 0; c < nc; c++) qst[c + 1] += qst[c];
        int[] qlist = new int[q];
        int[] p4 = Arrays.copyOf(qst, nc + 2);
        for (int i = 0; i < q; i++) qlist[p4[qa[i]]++] = i;

        boolean[] ans = new boolean[q];
        long[] reach = new long[nc * WORDS];
        boolean[] any = new boolean[nc];
        int bits = WORDS << 6;

        for (int lo = 0; lo < nc; lo += bits) {
            Arrays.fill(reach, 0L);
            int hi = Math.min(nc - 1, lo + bits - 1);
            for (int c = nc - 1; c >= 0; c--) {
                int ou = c * WORDS;
                boolean nonEmpty = false;
                if (c >= lo && c <= hi) {
                    int b = c - lo;
                    reach[ou + (b >>> 6)] |= 1L << (b & 63);
                    nonEmpty = true;
                }
                for (int e = cst[c]; e < cst[c + 1]; e++) {
                    int d = cto[e];
                    if (!any[d]) continue;
                    int ov = d * WORDS;
                    for (int w = 0; w < WORDS; w++)
                        reach[ou + w] |= reach[ov + w];
                    nonEmpty = true;
                }
                any[c] = nonEmpty;
                for (int k = qst[c]; k < qst[c + 1]; k++) {
                    int i = qlist[k], t = qb[i];
                    if (t < lo || t > hi) continue;
                    int b = t - lo;
                    long bit = 1L << (b & 63);
                    if ((reach[ou + (b >>> 6)] & bit) != 0)
                        ans[i] = true;
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < q; i++)
            sb.append(ans[i] ? "YES\n" : "NO\n");
        io.print(sb);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return v;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at n = 5·10⁴ |
|---|---|---|---|
| BFS per query | `O(q(n+m))` | `O(n+m)` | `1.5·10¹⁰` — TLE |
| SCC + full bitsets | `O(nm/64)` | `O(n²/8)` | 312 MB — MLE |
| SCC + blocked bitsets | `O(nm/64)` | `O(nB/8)` | `1.3·10⁸` — AC |

Measured on this machine: about 0.16 s on `n = 5·10⁴`, `m = q = 10⁵`
with a chain-plus-shortcuts DAG — the case that maximises both the
number of components (50 000, so 13 blocks) and the bitset density.

---

## 7. Gotchas

- **DSU is the wrong tool and it compiles.** Union-find answers
  *undirected* connectivity and would print `YES` for `1 4` in the
  sample. If an interviewer offers it, the counterexample is that
  four-node graph.
- **Both DFS passes must be iterative.** A path graph of `5·10⁴` nodes
  overflows the default 512 kB stack. If you prefer recursion, launch
  from `new Thread(null, Main::solve, "main", 1 << 26)`.
- **Get the component ordering direction right.** Kosaraju's numbering
  is *forward* topological (`comp[u] < comp[v]` across an edge), so the
  DP loop runs **downwards**, `c = nc−1 … 0`. Tarjan's numbering is the
  reverse, and copying a Tarjan-shaped loop over Kosaraju ids silently
  produces wrong answers on any non-trivial graph.
- **`a == b` must answer `YES`**, and it does for free because `R(c)`
  contains `c`. Same-component pairs are `YES` for the same reason.
- **Print with one `StringBuilder`.** `10⁵` calls to `println` is trap
  2 and costs more than the whole bitset DP.

---

## 8. Interview angle

- **The probe is composition.** Each half is standard; the signal is
  saying "condense the SCCs, then it is DAG reachability" in one breath
  and then noticing that the DAG half does not fit in memory.
- **The follow-up is online queries:** "what if queries arrive one at a
  time?" Blocking dies — it is offline. The honest answers are a
  2-hop cover / transitive-closure index, or accepting `O(n + m)` per
  query. Saying "my solution is offline, and here is why" is worth more
  than pretending otherwise.
- **Transfers to:** LC 1462 Course Schedule IV, LC 2359 Find Closest
  Node to Given Two Nodes, and production problems shaped like
  "can service A reach service B through this call graph".
