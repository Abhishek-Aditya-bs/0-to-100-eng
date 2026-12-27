# 05. Reachable Nodes

> **CSES 2138** · [Task page](https://cses.fi/problemset/task/2138)
> **Difficulty** ★★★★☆ · **Pattern** Bitset DP over reverse topo order
> **LeetCode cousin** Course Schedule IV (LC 1462) — same DAG
> reachability closure, 100× smaller so a boolean matrix survives
> **Harness** FastIO required

---

## 1. The problem

You are given a directed **acyclic** graph with `n` nodes and `m`
edges. For every node, report how many nodes are reachable from it,
counting the node itself.

**Input.** First line: `n` and `m`. Then `m` lines, each with two
distinct integers `a` and `b` — an edge from `a` to `b`.

**Output.** `n` integers: the reachable count for nodes `1 … n`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 5·10⁴` |
| `m` | `1 ≤ m ≤ 10⁵` |
| Graph | directed, acyclic |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 6
1 2
1 3
1 4
2 3
3 5
4 5

Output
5 3 2 2 1
```

From node 1 you reach all five. From node 2 you reach `{2,3,5}`. Node 3
reaches `{3,5}`, node 4 reaches `{4,5}`, and node 5 is a sink so it
reaches only itself.

---

## 2. What is really being asked

**This is the transitive closure of a DAG, and it is a DP.** In a DAG
every node's reachable set is built from its successors:

```
R(u) = {u} ∪ ⋃ R(v)   over every edge u → v
```

**Read it as:** whatever you can reach from `u` is `u` itself plus
everything reachable from any node `u` points at.

- `R(u)` — the set of nodes reachable from `u`, `u` included
- `∪` — set union; no double counting, which is why the answer is
  `|R(u)|` and not a sum of children's answers

**Process nodes in reverse topological order** and each `R(v)` is
already final when you need it. One pass, no revisiting — acyclicity
is the whole reason this works.

**The sets are the hard part, not the recurrence.** `R(u)` is a subset
of `n = 5·10⁴` nodes, so store it as an `n`-bit bitset and the union
becomes `⌈n/64⌉ = 782` OR instructions. That is the 64× word-parallel
move again.

**And then memory bites.** `n` bitsets of `n` bits each is
`5·10⁴ × 5·10⁴ / 8 = 312 MB` — against a 512 MB limit, with the JVM's
own overhead on top. **The interesting engineering in this problem is
not the algorithm, it is fitting it in RAM.** The fix is to answer the
question 4096 target-nodes at a time.

---

## 3. Brute force

Run a DFS or BFS from every node and count what it visits.

**Cost.** Time `O(n · (n + m))`, space `O(n + m)`.

```
n = 5·10⁴, m = 10⁵
one traversal costs n + m = 1.5 × 10⁵ steps
× n starts               = 7.5 × 10⁹ ops
Java does ~10⁸ simple ops/s ⇒ ~75 s ⇒ TLE (limit 1.00 s)
```

**The obvious repair does not work either.** "Memoise the reachable
set per node" *is* the right idea, but a `HashSet<Integer>` per node
holds up to `n` boxed Integers and the unions are pointer chasing:
`2.5 × 10⁹` set insertions and about 40 bytes each. That is trap 6 of
`00-Java-Toolkit.md` at industrial scale.

The recurrence is right. Only the representation of a set is wrong.

---

## 4. Optimal approach

Keep the DP, represent each set as bits, and **slice the universe into
blocks so only 4096 target bits per node are live at once**.

```
 targets 1..n split into blocks of 4096

 ┌──────────┬──────────┬──────────┬─── … ───┐
 │ 1..4096  │4097..8192│8193..12288│         │   13 blocks
 └──────────┴──────────┴──────────┴─── … ───┘
        │
        ▼  one full reverse-topological pass per block
   reach[u] = 64 longs = 4096 bits  (only targets in this block)
   ans[u]  += popcount(reach[u])

 per node:  reach[u] |= reach[v]   for each edge u → v
            plus its own bit, if u lies inside the block
```

1. **Build CSR adjacency.** Two `int[]` arrays — offsets and targets.
   No `ArrayList<Integer>`, no `List<List<Integer>>`.
2. **Topologically sort once** with Kahn's algorithm and an `int[]`
   queue. Store the order in `topo[]`; the loop below walks it
   backwards, which is reverse topological order.
3. **For each block** `[lo, hi]` of 4096 target nodes: zero the
   bitsets, then for `u` in reverse topological order set `u`'s own bit
   if `lo ≤ u ≤ hi`, OR in every successor's bitset, popcount, and add
   to `ans[u]`.
4. **Skip empty successors.** Track `nonEmpty[v]`; a successor whose
   block-restricted set is empty contributes nothing, and skipping it
   saves 64 OR instructions. On sparse blocks this is most of the work.

**Invariant.** When `u` is reached in the backward walk, every `v` with
an edge `u → v` has already been processed in this pass, so `reach[v]`
holds exactly `R(v) ∩ [lo, hi]`.

**The two budgets, and why blocking is free.**

```
word ops = (blocks) × (edges × words-per-block)
         = (n/B) × m × (B/64)
         = n · m / 64                   ← independent of B
         = 5·10⁴ × 10⁵ / 64 ≈ 7.8 × 10⁷

memory   = n × B / 8 bytes
         B = n    ⇒ 312 MB   (one pass, will not fit)
         B = 4096 ⇒  25 MB   (13 passes, same total work)
```

**Read it as:** splitting the target universe into blocks does not
change the total number of word operations at all — it only trades
peak memory for extra passes. `B` is a pure memory dial.

- `B` — block width in bits, chosen as `64 × 64 = 4096` so each node's
  slice is exactly 64 `long`s
- `n/B` — number of passes, `⌈50000/4096⌉ = 13`

Add the per-pass clearing and popcounting, `n · B/64` words each, for
another `n²/64 ≈ 3.9 × 10⁷`. The total lands near `1.6 × 10⁸`.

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
        int n = io.nextInt(), m = io.nextInt();

        int[] ea = new int[m], eb = new int[m];
        int[] start = new int[n + 2];
        int[] indeg = new int[n + 1];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            start[a + 1]++; indeg[b]++;
        }
        for (int v = 1; v <= n; v++) start[v + 1] += start[v];
        int[] pos = Arrays.copyOf(start, n + 2);
        int[] to = new int[m];
        for (int i = 0; i < m; i++) to[pos[ea[i]]++] = eb[i];

        // Kahn: topological order, iterative (trap 5)
        int[] topo = new int[n];
        int head = 0, tail = 0;
        for (int v = 1; v <= n; v++)
            if (indeg[v] == 0) topo[tail++] = v;
        while (head < tail) {
            int u = topo[head++];
            for (int e = start[u]; e < start[u + 1]; e++)
                if (--indeg[to[e]] == 0) topo[tail++] = to[e];
        }

        int bits = WORDS << 6;             // 4096 targets per block
        long[] reach = new long[(n + 1) * WORDS];
        boolean[] any = new boolean[n + 1];
        int[] ans = new int[n + 1];

        for (int lo = 1; lo <= n; lo += bits) {
            Arrays.fill(reach, 0L);
            int hi = Math.min(n, lo + bits - 1);
            for (int i = n - 1; i >= 0; i--) {
                int u = topo[i], ou = u * WORDS;
                if (u >= lo && u <= hi) {
                    int b = u - lo;
                    reach[ou + (b >>> 6)] |= 1L << (b & 63);
                }
                for (int e = start[u]; e < start[u + 1]; e++) {
                    int v = to[e];
                    if (!any[v]) continue;      // empty in this block
                    int ov = v * WORDS;
                    for (int w = 0; w < WORDS; w++)
                        reach[ou + w] |= reach[ov + w];
                }
                int p = 0;
                for (int w = 0; w < WORDS; w++)
                    p += Long.bitCount(reach[ou + w]);
                ans[u] += p;
                any[u] = p > 0;
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int v = 1; v <= n; v++) {
            sb.append(ans[v]);
            sb.append(v == n ? '\n' : ' ');
        }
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
| BFS from every node | `O(n(n+m))` | `O(n+m)` | `7.5·10⁹` — TLE |
| Full bitsets, one pass | `O(nm/64)` | `O(n²/8)` | 312 MB — MLE |
| Blocked bitsets | `O(nm/64 + n²/64)` | `O(nB/8)` | `1.6·10⁸` — AC |

Measured on this machine: about 0.25 s on a worst-case `n = 5·10⁴`,
`m = 10⁵` chain-plus-shortcuts DAG, with a 26 MB bitset array.

---

## 7. Gotchas

- **Reverse topological order, not reverse node order.** Walking
  `u = n … 1` happens to work only if the input is already sorted.
  Kahn's queue is `O(n + m)` and removes the assumption.
- **`1L << (b & 63)` with `b` relative to the block.** Using the
  absolute node index shifts by more than 63 and — because Java masks
  shift counts modulo 64 — sets a plausible-looking wrong bit rather
  than throwing.
- **`Arrays.fill` the whole bitset once per block, not per node.** It
  is `3.2 × 10⁶` longs per pass, 13 passes, `4·10⁷` writes total:
  cheap. Clearing inside the node loop would be `n` times that.
- **Do not recurse for the topological sort.** `n = 5·10⁴` on a path
  graph overflows the default 512 kB stack (trap 5). Kahn is already
  iterative; a DFS-based topo sort needs an explicit stack.
- **The answer includes the node itself**, so a sink prints 1, not 0.
  That is the `{u}` term in the recurrence and the easiest line to
  forget.
- **Output as one `StringBuilder`.** `5·10⁴` calls to `println` is
  trap 2 and costs more than the bitset DP.

---

## 8. Interview angle

- **The first probe is "why does a DAG make this a DP at all?"** The
  answer is that a topological order gives each subproblem a moment
  when it is finished — the same argument that makes DAG shortest paths
  linear and makes cyclic graphs need SCC condensation first.
- **The second probe is the memory calculation**, and it is the part
  most candidates skip. Say out loud: "`n²` bits is 312 MB, so I
  process the target set in blocks of 4096 and pay 13 passes instead."
  Volunteering the arithmetic before being asked is the senior move.
- **The follow-up is "what if the graph has cycles?"** Condense
  strongly connected components with Tarjan or Kosaraju, run the same
  bitset DP on the condensation DAG, and weight each component by its
  size. That is CSES 1683/1686 territory.
- **Transfers to:** LC 1462 Course Schedule IV, LC 2115 Find All
  Possible Recipes, and any "closure over a DAG" question — build
  dependency graphs, taint analysis, feature-flag reachability.
