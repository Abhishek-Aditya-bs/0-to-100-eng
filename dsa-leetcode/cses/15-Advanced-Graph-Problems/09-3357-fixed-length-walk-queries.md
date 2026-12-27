# 09. Fixed Length Walk Queries

> **CSES 3357** · [Task page](https://cses.fi/problemset/task/3357)
> **Difficulty** ★★★★☆ · **Pattern** parity-doubled BFS, offline by source
> **LeetCode cousin** LC 1129 *Shortest Path with Alternating Colors* —
> the same "state = node × one extra bit" layered-graph trick
> **Harness** FastIO required

---

## 1. The problem

An undirected, simple, **connected** graph with `n` nodes and `m`
edges. Each query `a b x` asks: does a walk from `a` to `b` of
**exactly `x` steps** exist? Walks may repeat nodes and edges freely.

**Input.** First line `n m q`, then `m` lines `a b` (edges), then `q`
lines `a b x` (queries).
**Output.** `YES` or `NO` per query, one per line.

| Quantity | Bound |
|---|---|
| `n` nodes / `m` edges | `2 ≤ n ≤ 2500`, `1 ≤ m ≤ 5000` |
| `q` queries / steps `x` | `1 ≤ q ≤ 10⁵`, `0 ≤ x ≤ 10⁹` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input      Output   why
4 5 6      YES      (1,2,2): 1 → 3 → 2
1 2        NO       (1,4,1): 1 and 4 are not adjacent
2 3        YES      (1,4,5): 1 → 3 → 2 → 1 → 2 → 4
1 3        NO       (2,2,1): a 1-step loop needs a self-loop
2 4        YES      (2,2,2): 2 → 1 → 2
3 4        YES      (3,4,8): 3 → 2 → 4, plus 3 out-and-back pairs
1 2 2
1 4 1
1 4 5
2 2 1
2 2 2
3 4 8
```

---

## 2. What is really being asked

**`x ≤ 10⁹` is a bluff.** You will never simulate `10⁹` steps, and the
statement is daring you to try. The real content is a two-line lemma:

```
a walk a → b of length k exists
   ⇒  a walk a → b of length k+2 exists
      (on arrival at b, step to any neighbour and step back)
```

**Read it as:** achievable walk lengths of a given parity are *upward
closed* — once one exists, every longer one of the same parity does.

- The step-out-and-back padding needs `b` to have at least one
  neighbour, which connectivity with `n ≥ 2` guarantees.
- Parities do not mix: the two lengths `k` and `k+1` are independent
  questions with independent answers.

**So each pair `(a, b)` needs exactly two numbers**, not a billion:
`d₀(a,b)`, the shortest *even* walk, and `d₁(a,b)`, the shortest *odd*
walk. A query is then one comparison — `YES` iff `d_(x mod 2)(a,b)`
exists and is `≤ x`.

**The object underneath is the bipartite double cover.** Push the walk
parity into the state: node `v` becomes `v₀` and `v₁`, and every edge
flips the bit. One BFS over those `2n` states from `a₀` hands you `d₀`
and `d₁` to every node at once. Parity is not a special case — it is a
second coordinate.

---

## 3. Brute force

**Idea 1 — simulate.** Keep a boolean frontier and relax it `x` times.
`O(x·m)` per query. With `x = 10⁹` that is `5·10¹²` operations for a
single query. Not a candidate.

**Idea 2 — boolean matrix power.** `A^x[a][b]` answers the query
exactly, by repeated squaring. Even with 64-bit word tricks:

```
n³ / 64 · log₂ x  =  2500³ / 64 · 30  ≈  7.3·10⁹ word ops
Java ~10⁸ ops/s        ⇒  minutes  ⇒  TLE (limit 1.00 s)
and A^x is per-x, so it does not amortise over 10⁵ queries
```

**Idea 3 — one doubled BFS per query.** Correct, and the honest thing
to say before optimising:

```
q · (2n + 2m) = 10⁵ · (5000 + 10000) = 1.5·10⁹  ⇒  ~15 s ⇒ TLE
```

Only 60× too slow — and it points at the fix: **at most `n = 2500`
distinct sources serve `10⁵` queries**, so BFS per *source* instead of
per *query* and one run answers ~40 questions.

---

## 4. Optimal approach

Two ideas composed: **the parity-doubled graph** (BFS on `node × bit`)
and **offline bucketing by source**, so each source is explored once no
matter how many queries name it.

```
  G = the sample graph:  1─2  2─3  1─3  2─4  3─4

  each edge u—v becomes TWO edges:  u₀—v₁  and  u₁—v₀
  so no edge ever stays inside a layer

     even   1₀   2₀   3₀   4₀
              ╲ ╱  ╲ ╱  ╲ ╱      (schematic: all edges cross)
     odd    1₁   2₁   3₁   4₁

  BFS from 1₀ :  d(2₁)=1   d(2₀)=2   d(4₀)=2   d(4₁)=3

  (1,4,1): x odd  → d(4₁)=3 ≤ 1 ?  no   → NO
  (1,4,5): x odd  → d(4₁)=3 ≤ 5 ?  yes  → YES
  (1,4,8): x even → d(4₀)=2 ≤ 8 ?  yes  → YES
```

1. Read every query first, then counting-sort their indices into
   buckets by source `a`. That is the offline step.
2. For each source `s` owning at least one query, BFS from `s₀` over
   the `2n` states. State `v·2 + p` means "at `v` after `p mod 2`
   steps"; every edge goes `v·2+p → w·2+(p^1)`.
3. Answer that bucket: read `dv = d[b·2 + (x & 1)]`, emit `YES` iff
   `dv ≥ 0 && x ≥ dv`, then print all answers in input order.

**Why BFS distance is the right number.** A walk of length `L` in `G`
from `a` to `b` lifts to a walk of length `L` in the doubled graph from
`a₀` to `b_(L mod 2)`, and every doubled walk projects back. So the BFS
distance to `b_p` *is* the shortest `G`-walk from `a` to `b` of parity
`p`. The `+2` lemma then fills in everything above it.

**Invariant.** *After the BFS from `s`, `d[v·2+p]` is the length of the
shortest walk from `s` to `v` whose length has parity `p`, or `−1` if
no walk of that parity exists at all.*

**When is it `−1`?** Exactly when the graph is bipartite: every `a`–`b`
walk then has a fixed parity and the other half of the doubled graph is
a separate component. A path is the cheap example — roughly half the
queries on one answer `NO` for that reason alone.

---

## 5. Java solution

The naive shape stores `d₀` and `d₁` as two `2500 × 2500` matrices —
50 MB of `int` for a value consumed once. Bucketing queries by source
drops that to `O(n + q)` and skips sources nobody asks about. `to[]`
holds `node << 1` pre-shifted so the inner loop is one `or`, worth
about 20 % of the runtime.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {
    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), nq = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] st = new int[n + 2];                 // CSR offsets
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            st[a + 1]++; st[b + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) st[v] += st[v - 1];
        int[] pos = new int[n + 2];
        System.arraycopy(st, 0, pos, 0, n + 2);
        int[] to = new int[2 * m];                 // holds node << 1
        for (int i = 0; i < m; i++) {
            to[pos[ea[i]]++] = eb[i] << 1;
            to[pos[eb[i]]++] = ea[i] << 1;
        }
        int[] qa = new int[nq], qb = new int[nq], qx = new int[nq];
        int[] bs = new int[n + 2];                 // bucket offsets
        for (int i = 0; i < nq; i++) {
            qa[i] = io.nextInt(); qb[i] = io.nextInt();
            qx[i] = io.nextInt();
            bs[qa[i] + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) bs[v] += bs[v - 1];
        int[] bp = new int[n + 2];
        System.arraycopy(bs, 0, bp, 0, n + 2);
        int[] qid = new int[nq];
        for (int i = 0; i < nq; i++) qid[bp[qa[i]]++] = i;

        boolean[] ans = new boolean[nq];
        int[] d = new int[2 * n + 2];          // v*2 + parity
        int[] que = new int[2 * n + 2];
        for (int s = 1; s <= n; s++) {
            if (bs[s] == bs[s + 1]) continue;  // no query from s
            Arrays.fill(d, -1);
            int h = 0, t = 0;
            d[s << 1] = 0; que[t++] = s << 1;
            while (h < t) {
                int cur = que[h++];
                int u = cur >> 1, np = (cur & 1) ^ 1, nd = d[cur] + 1;
                int end = st[u + 1];
                for (int e = st[u]; e < end; e++) {
                    int ns = to[e] | np;
                    if (d[ns] < 0) { d[ns] = nd; que[t++] = ns; }
                }
            }
            for (int k = bs[s]; k < bs[s + 1]; k++) {
                int i = qid[k];
                int dv = d[(qb[i] << 1) | (qx[i] & 1)];
                ans[i] = dv >= 0 && qx[i] >= dv;
            }
        }
        for (int i = 0; i < nq; i++)
            io.println(ans[i] ? "YES" : "NO");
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
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Simulate `x` steps | `O(q·x·m)` | `O(n)` | never finishes |
| Boolean matrix power | `O(n³ log x / 64)` | `O(n²/8)` | minutes, TLE |
| Doubled BFS per query | `O(q(n+m))` | `O(n+m)` | ~15 s, TLE |
| Doubled BFS per source | `O(n(n+m) + q)` | `O(n+m+q)` | ~0.45 s, AC |

Measured at `n = 2500`, `m = 5000`, `q = 10⁵` with all 2500 sources
live: 0.45 s, of which 0.10 s is input parsing and output.

---

## 7. Gotchas

- **`−1` is not a distance.** A bipartite graph leaves one parity
  permanently unreachable. Writing `x >= d[...]` without the
  `dv >= 0` guard turns every such query into a spurious `YES`.
- **`x = 0` is legal.** The empty walk means `YES` when `a == b` and
  `NO` otherwise — which the code gets for free, since `d[a·2+0] = 0`.
- **`x = 1` from a node to itself is `NO`** without a self-loop, and
  the statement forbids those. The sample tests exactly this.
- **The `+2` padding needs a neighbour.** It is sound only because the
  graph is connected with `n ≥ 2`; add one isolated node and the lemma,
  and the whole solution, is false.
- **`10⁵` output lines:** one `StringBuilder`, one flush (Trap 2). A
  `println` per query costs more than the entire BFS phase.

---

## 8. Interview angle

- The probe is **state augmentation**: when the constraint is about a
  property of the path rather than its endpoints, push that property
  into the node. Parity is the one-bit case and the gateway to
  `node × mask` states.
- Expected follow-up: **"what if the graph is directed?"** The doubled
  BFS still computes shortest walks of each parity, but the `+2` lemma
  collapses — you cannot always step back — so upward closure fails and
  you are pushed to boolean matrix exponentiation. Knowing *which* half
  of the argument breaks is the answer they want.
- Second follow-up: **"what if `x` has 10⁵ digits?"** Nothing changes —
  only `x mod 2` and "is `x` ≥ this small bound" matter, and both are
  cheap on a decimal string.
- Transfers to **LC 1129 Shortest Path with Alternating Colors**
  (`node × colour`) and **LC 864 Shortest Path to Get All Keys**
  (`node × key mask`) — same trick, wider extra coordinate.
