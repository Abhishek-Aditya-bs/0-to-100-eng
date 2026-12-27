# 28. New Flight Routes

> **CSES 1685** · [Task page](https://cses.fi/problemset/task/1685)
> **Difficulty** ★★★★★ · **Pattern** SCC condensation + source-sink
> pairing
> **LeetCode cousin** LC 1557 *Minimum Vertices to Reach All Nodes* —
> the same "in-degree zero" observation, one construction short
> **Harness** FastIO required

---

## 1. The problem

`n` cities and `m` one-way flights. Add the fewest new one-way flights
so that **every city is reachable from every other city**, and print
the flights you add.

**Input.** First line `n m`; then `m` lines `a b`, a flight `a → b`.
**Output.** `k`, then `k` lines `a b`. Any valid answer is accepted.

| Quantity | Bound |
|---|---|
| `n` cities | `1 ≤ n ≤ 10⁵` |
| `m` flights | `1 ≤ m ≤ 2·10⁵` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
4 5          1
1 2          4 2
2 3
3 1
1 4
3 4
```

`{1,2,3}` is already a cycle; city `4` can be reached but leads
nowhere. One flight out of `4` fixes everything. This solution prints
`4 3` — same count, equally valid.

---

## 2. What is really being asked

**Collapse first, then count.** Contract every strongly connected
component to one node. The result — the **condensation** — is always a
DAG, and the original graph is strongly connected exactly when that
DAG has a single node. So the question is about a DAG, not about the
messy input.

**In a DAG, only two kinds of node are in trouble.** A **source**
(in-degree `0`) is unreachable from anywhere else; a **sink**
(out-degree `0`) reaches nothing else. Every new flight has one tail
and one head, so it can rescue at most one source and at most one
sink:

```
 answer  ≥  max( #sources , #sinks )
```

**Read it as:** each of the `s` sources needs at least one new
incoming edge and each of the `t` sinks at least one new outgoing
edge; a single edge supplies one of each, so you need at least the
larger of the two counts.

**Eswaran and Tarjan proved that bound is always reached.** Knowing
`max(s, t)` is five minutes of work; *printing the edges* is the whole
problem, and it is why this task has one of the lowest solve counts in
the whole problem set.

---

## 3. Brute force

**The honest first idea.** Pick a sink, pick a source it does not
already reach, add the flight `sink → source`, recompute the SCCs, and
repeat until one component is left.

**Cost.** Each round is a full `O(n + m)` SCC pass and removes at least
one component, so the worst case is:

```
n · (n + m) = 10⁵ × 3·10⁵ = 3·10¹⁰ operations
Java does ~10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**And the count can come out wrong.** Joining an arbitrary sink to an
arbitrary source merges components greedily but does not keep
`max(s,t)` optimal: pair a sink with a source that already reaches it
and the edge buys nothing, leaving a component that needs a second
flight later. Getting the *minimum* requires choosing **which** sink
belongs to **which** source — that is the real content below.

---

## 4. Optimal approach

```
  condensation, a DAG          pairing walk

   S1 ─┐         ┌─ T1     each source runs a DFS over the nodes
       ├─→ A ──→ ┤         nobody has visited yet and claims the
   S2 ─┘         └─ T2     FIRST sink it pops
   S3 ────→ B ─────┘       S3 finds only visited ground ⇒ leftover

  pairs (S1,T1), (S2,T2)  ⇒  close a loop : T1→S2 , T2→S1
  leftover source S3      ⇒  hook it in   : T1→S3
```

**Read it as:** matched source-sink pairs are strung into one big
cycle, and whatever is left over is hooked onto that cycle, one edge
each — two leftovers of opposite kind share a single edge.

1. **Tarjan SCC**, iteratively. If there is one component, print `0`.
2. Build the condensation, its in- and out-degrees, its sources and
   its sinks.
3. **Pair greedily.** For each source `s`, DFS over *unvisited*
   condensation nodes and stop at the first sink you pop: that sink is
   unvisited, hence unclaimed, so pair it with `s`. `visited` is never
   reset, so all the walks together cost `O(V + E)`.
4. Let the pairs be `(s₁,t₁) … (s_k,t_k)`, with `a` unpaired sources
   and `b` unpaired sinks. Emit:

```
 tᵢ → s_(i mod k)+1        i = 1..k      one cycle through all pairs
 q_j → r_j                 j = 1..min(a,b)   leftover sink → source
 t₁  → r_j                 remaining leftover sources
 q_j → s₁                  remaining leftover sinks
```

**Read it as:** `k + min(a,b) + (a − min) + (b − min) = k +
max(a,b)`, and since there are `k+a` sources and `k+b` sinks, that is
exactly `max(#sources, #sinks)` — the lower bound, reached.

- `q_j` — the `j`-th leftover (unpaired) sink
- `r_j` — the `j`-th leftover (unpaired) source

**Invariant.** Every node the walks ever mark **reaches some paired
sink**, and every unpaired sink is **reachable from some paired
source**. The first holds because the node marked immediately after
`u` is always an out-neighbour of `u`, so the marking chain walks
forward until it pops a sink — which is then paired. The second holds
by induction on the source order: a walk that finds nothing was
blocked by ground an earlier source already covered.

**Why that makes the output correct.** After the cycle edges, all
`sᵢ, tᵢ` sit in one SCC `C`. A leftover source `r` reaches a paired
sink (invariant one), and it gains an incoming edge from `C` or from a
leftover sink that `C` reaches (invariant two) — so `r` joins `C`.
Symmetrically for leftover sinks. Then every remaining node is
reachable from some source and reaches some sink, both of which are in
`C`, so every node is in `C`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[m], to = new int[m], fr = new int[m];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            fr[i] = a; to[i] = b;
            nxt[i] = head[a]; head[a] = i;
        }

        // ---------- iterative Tarjan SCC ----------
        int[] num = new int[n + 1], low = new int[n + 1];
        int[] comp = new int[n + 1], stk = new int[n + 1];
        boolean[] on = new boolean[n + 1];
        int[] sv = new int[n + 1], se = new int[n + 1];
        int idx = 0, C = 0, top = 0;
        for (int s = 1; s <= n; s++) {
            if (num[s] != 0) continue;
            int sp = 0;
            num[s] = low[s] = ++idx;
            stk[top++] = s; on[s] = true;
            sv[sp] = s; se[sp] = head[s]; sp++;
            while (sp > 0) {
                int u = sv[sp - 1], e = se[sp - 1];
                if (e != -1) {
                    se[sp - 1] = nxt[e];
                    int v = to[e];
                    if (num[v] == 0) {
                        num[v] = low[v] = ++idx;
                        stk[top++] = v; on[v] = true;
                        sv[sp] = v; se[sp] = head[v]; sp++;
                    } else if (on[v] && num[v] < low[u]) {
                        low[u] = num[v];
                    }
                } else {
                    sp--;
                    if (low[u] == num[u]) {      // u roots an SCC
                        C++;
                        int w;
                        do {
                            w = stk[--top];
                            on[w] = false; comp[w] = C;
                        } while (w != u);
                    }
                    if (sp > 0) {
                        int p = sv[sp - 1];
                        if (low[u] < low[p]) low[p] = low[u];
                    }
                }
            }
        }
        if (C == 1) { io.println(0); io.flush(); return; }

        // ---------- condensation ----------
        int[] rep = new int[C + 1];
        for (int v = 1; v <= n; v++) rep[comp[v]] = v;
        int[] ind = new int[C + 1], outd = new int[C + 1];
        int cm = 0;
        for (int i = 0; i < m; i++) {
            int a = comp[fr[i]], b = comp[to[i]];
            if (a != b) { outd[a]++; ind[b]++; cm++; }
        }
        int[] cst = new int[C + 2];
        for (int c = 1; c <= C; c++) cst[c + 1] = cst[c] + outd[c];
        int[] cad = new int[cm];
        int[] cur = new int[C + 2];
        System.arraycopy(cst, 0, cur, 0, C + 2);
        for (int i = 0; i < m; i++) {
            int a = comp[fr[i]], b = comp[to[i]];
            if (a != b) cad[cur[a]++] = b;
        }

        // ---------- pair each source with a fresh sink ----------
        boolean[] vis = new boolean[C + 1], done = new boolean[C + 1];
        int[] ps = new int[C + 1], pt = new int[C + 1];
        int[] lsrc = new int[C + 1], lsnk = new int[C + 1];
        int[] dstk = new int[cm + 1];
        int k = 0, la = 0, lb = 0;
        for (int c = 1; c <= C; c++) {
            if (ind[c] != 0) continue;
            int sp = 0, found = -1;
            dstk[sp++] = c;
            while (sp > 0) {
                int u = dstk[--sp];
                if (vis[u]) continue;
                vis[u] = true;
                if (outd[u] == 0) { found = u; break; }
                for (int e = cst[u]; e < cst[u + 1]; e++)
                    if (!vis[cad[e]]) dstk[sp++] = cad[e];
            }
            if (found >= 0) {
                ps[k] = c; pt[k] = found; k++; done[found] = true;
            } else lsrc[la++] = c;
        }
        for (int c = 1; c <= C; c++)
            if (outd[c] == 0 && !done[c]) lsnk[lb++] = c;

        io.println(k + Math.max(la, lb));
        for (int i = 0; i < k; i++)
            io.println(rep[pt[i]], rep[ps[(i + 1) % k]]);
        int mn = Math.min(la, lb);
        for (int j = 0; j < mn; j++)
            io.println(rep[lsnk[j]], rep[lsrc[j]]);
        for (int j = mn; j < la; j++)
            io.println(rep[pt[0]], rep[lsrc[j]]);
        for (int j = mn; j < lb; j++)
            io.println(rep[lsnk[j]], rep[ps[0]]);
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

        void println(Object o) { sb.append(o).append('\n'); }

        void println(int a, int b) {
            sb.append(a).append(' ').append(b).append('\n');
        }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Add an edge, re-run SCC | `O(n(n+m))` | `O(n+m)` | `3·10¹⁰` — TLE |
| Tarjan + pairing walks | `O(n+m)` | `O(n+m)` | `3·10⁵` — 0.10 s |

---

## 7. Gotchas

- **One SCC prints `0` and nothing else.** No trailing blank edge
  line, and note the formula would have said `max(1,1) = 1` — the
  single-component case is a genuine special case, not a corner of the
  formula.
- **A node can be its own source *and* sink.** An isolated condensation
  node has in-degree and out-degree `0`; the walk pops it immediately
  and pairs it with itself, which is correct — the pair contributes
  `sᵢ = tᵢ` and the cycle edge still leaves it.
- **The self-loop trap.** `t₁ → s₁` when `k = 1` is a self-loop only if
  `s₁ = t₁`, which forces a one-node condensation — already returned
  at step 1. Convince yourself of that before trusting the `% k`.
- **`visited` is global, never per-source.** Reset it between sources
  and the walks become `O(V·E)`, and worse, two sources can claim the
  same sink.
- **Print original city numbers.** Keep one representative vertex per
  component; printing component ids is an instant wrong answer.
- **`n = 10⁵` kills a recursive Tarjan.** This code carries `sv` / `se`
  frame arrays; the alternative is the `1 << 26` stack thread from
  00-Java-Toolkit §4.3. Self-loops and parallel edges in the input are
  harmless — they never leave their own component.

---

## 8. Interview angle

- The probe is the **two-sided lower bound**. "Condense to a DAG, count
  sources and sinks, the answer is `max(s,t)`" is the headline, and
  most candidates stop there. The follow-up is always *"show me the
  edges"*, and that is where the source-sink pairing earns its keep.
- **Expected follow-up: "prove `max(s,t)` is achievable."** Sketch the
  pairing: string matched pairs into a cycle, then spend one edge per
  leftover, sharing an edge between a leftover sink and a leftover
  source. That is Eswaran–Tarjan in three sentences.
- **Second follow-up: "make it 2-edge-connected instead"** — the
  undirected twin, which is problem 25 in this folder and answers
  `⌈leaves / 2⌉` on the bridge tree. The shape of the argument is
  identical: find the forced-deficiency nodes, pair them up, prove the
  pairing covers everything.
- Transfers to **LC 1557** (sources of a DAG), **LC 210 Course
  Schedule II** (condensation order) and any "minimum edges to make X
  connected" question — the move is always *contract, then count the
  deficient nodes*.
