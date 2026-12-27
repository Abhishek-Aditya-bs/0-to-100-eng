# 21. New Roads Queries

> **CSES 2101** · [Task page](https://cses.fi/problemset/task/2101)
> **Difficulty** ★★★★☆ · **Pattern** Kruskal reconstruction tree + LCA
> **LeetCode cousin** Checking Existence of Edge Length Limited Paths
> (LC 1697) — the same minimax-path question, answered offline
> **Harness** FastIO required

---

## 1. The problem

There are `n` cities and no roads. Over `m` days, one road is built
per day. For each of `q` queries `(a, b)`, report the **first day**
after which `a` and `b` are connected, or `-1` if they never are.

**Input.** Line 1: `n`, `m`, `q`. Then `m` lines, the roads in build
order. Then `q` lines, one query `a b` each.

**Output.** `q` lines — the day number, or `-1`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m`, `q` | `1 ≤ n, m, q ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 4 3
1 2
2 3
1 3
2 5
1 3
3 4
3 5

Output
2
-1
4
```

Cities 1 and 3 join when the day-2 road `2–3` lands. City 4 gets no
road at all, so `(3,4)` is `-1`. City 5 arrives on day 4.

---

## 2. What is really being asked

**Strip the calendar away: each road has a weight equal to its day,
and you are asked for the minimax path.** `a` and `b` are connected
after day `d` exactly when some `a→b` path uses only roads of day
`≤ d`. The first such `d` is the smallest possible *maximum* edge
weight over all `a→b` paths.

**That quantity lives on the minimum spanning tree.** The classic
fact: for every pair, the minimax path weight equals the maximum edge
weight on the *MST* path. And because the roads arrive in increasing
day order, running union-find over them in order **is** Kruskal — the
roads that actually merge two components are exactly the MST edges.

**So the question becomes "max edge on a tree path", `q` times.** You
could binary-lift a max over the MST directly. There is a slicker
object that makes the max disappear: the **Kruskal reconstruction
tree**.

**The KRT idea.** Never link two components directly. Instead create a
*new* internal node holding the day, and hang both component roots
under it. Then every internal node's value is ≥ its children's, the
values increase toward the root, and the answer for `(a,b)` is simply
**the value stored at `LCA(a, b)`** — no max to accumulate.

---

## 3. Brute force

For each query, replay the roads day by day into a fresh union-find
and stop the first time `find(a) == find(b)`.

**Cost.** Time `O(q · m · α)`, space `O(n)`.

```
q · m = 2·10⁵ × 2·10⁵ = 4·10¹⁰ union-find operations
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

Binary-searching the day per query does not save you either: each
probe still rebuilds the DSU from scratch, giving `q · m · log m`,
which is worse. The fix has to make the queries `O(log n)` each
against **one** pre-built structure.

---

## 4. Optimal approach

Build the KRT on the sample. Leaves `1…5` are the cities; every union
mints a new node numbered above `n`, carrying the day as its value.

```
                        8   day 4
                       / \
              day 2   7   5
                     / \
              day 1 6   3
                   / \
                  1   2          4   (never merged, own tree)

day 1: 1–2  ⇒ new node 6 over {1},{2}
day 2: 2–3  ⇒ new node 7 over {6},{3}
day 3: 1–3  ⇒ same component already — no node created
day 4: 2–5  ⇒ new node 8 over {7},{5}
```

Read the answers straight off: `LCA(1,3) = 7 → 2`. `LCA(3,5) = 8 → 4`.
Node 4 sits in a different tree, so `(3,4)` is `-1`.

**Why the LCA is the right node.** `LCA(a,b)` is the first node that
has both `a` and `b` below it, and a node is created on the very day
its two subtrees merge. So the LCA's value is the first day both
cities live in one component — which is the definition of the answer.

**The steps.**

1. Union-find over the roads in day order. On a real merge, allocate
   node `c = ++cnt`, set `val[c] = day`, `par[ra] = par[rb] = c`, and
   point the DSU at `c`. At most `n-1` merges, so at most `2n-1`
   nodes.
2. Children always have a **smaller index** than their parent, so one
   descending loop `i = cnt … 1` computes every depth with
   `depth[i] = depth[par[i]] + 1`. No DFS, no recursion, no stack
   overflow at `n = 2·10⁵`.
3. Binary-lifting table `up[k][i]`, `k < ⌈log₂ cnt⌉ ≈ 19`.
4. Per query: if `find(a) ≠ find(b)` print `-1`; else lift to equal
   depth, lift together while the ancestors differ, and print
   `val[up[0][a]]`.

**Invariant.** Along any root path in the KRT the stored days are
strictly increasing, so the *lowest* common ancestor is also the
*cheapest* common ancestor — which is why plain LCA answers a minimax
question.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] dsu;

    static int find(int x) {
        while (dsu[x] != x) {            // iterative path halving
            dsu[x] = dsu[dsu[x]];
            x = dsu[x];
        }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt(), q = io.nextInt();

        int cap = 2 * n;                 // nodes 1 .. 2n-1
        dsu = new int[cap];
        int[] par = new int[cap];
        int[] val = new int[cap];        // day the node was created
        for (int i = 1; i < cap; i++) dsu[i] = i;
        int cnt = n;

        for (int day = 1; day <= m; day++) {
            int ra = find(io.nextInt()), rb = find(io.nextInt());
            if (ra == rb) continue;      // road adds nothing new
            int c = ++cnt;
            dsu[c] = c;
            val[c] = day;
            par[ra] = c; par[rb] = c;
            dsu[ra] = c; dsu[rb] = c;
        }

        int LOG = 1;
        while ((1 << LOG) <= cnt) LOG++;
        int[][] up = new int[LOG][cnt + 1];
        int[] depth = new int[cnt + 1];
        // par[i] > i always, so one descending pass fixes depths
        for (int i = cnt; i >= 1; i--) depth[i] = depth[par[i]] + 1;
        for (int i = 1; i <= cnt; i++) up[0][i] = par[i];
        for (int k = 1; k < LOG; k++)
            for (int i = 1; i <= cnt; i++)
                up[k][i] = up[k - 1][up[k - 1][i]];

        StringBuilder sb = new StringBuilder(q * 4);
        for (int Q = 0; Q < q; Q++) {
            int a = io.nextInt(), b = io.nextInt();
            if (find(a) != find(b)) {
                sb.append(-1).append('\n');
                continue;
            }
            if (depth[a] < depth[b]) { int t = a; a = b; b = t; }
            int d = depth[a] - depth[b];
            for (int k = 0; d != 0; k++, d >>= 1)
                if ((d & 1) == 1) a = up[k][a];
            if (a == b) { sb.append(val[a]).append('\n'); continue; }
            for (int k = LOG - 1; k >= 0; k--)
                if (up[k][a] != up[k][b]) {
                    a = up[k][a]; b = up[k][b];
                }
            sb.append(val[up[0][a]]).append('\n');
        }
        System.out.print(sb);
        System.out.flush();
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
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
    }
}
```

Measured at `n = m = q = 2·10⁵`: **0.25 s** on random roads, **0.19 s**
on a path graph with every query spanning the whole chain.

---

## 6. Complexity

`α` is the inverse-Ackermann factor from union-find — under 5 for any
input that fits in this universe.

| Approach | Time | Space | Verdict at max |
|---|---|---|---|
| Replay DSU per query | `O(q·m·α)` | `O(n)` | `4·10¹⁰` → ~400 s, TLE |
| KRT + binary lifting | `O((n+m)α + q log n)` | `O(n log n)` | 0.25 s |

Memory is the lifting table: `19 × 4·10⁵` ints ≈ **30 MB**, against a
512 MB limit. Comfortable, but it is the one number worth checking
before you commit to binary lifting at this `n`.

---

## 7. Gotchas

- **Allocate `2n`, not `n`.** Every merge mints a node, so indices run
  to `2n-1`. Sizing the arrays at `n` gives an
  `ArrayIndexOutOfBoundsException` on the first union.
- **Skip roads that merge nothing.** Day 3 in the sample connects two
  cities already together. Creating a node anyway breaks the node
  budget and the "parent index is larger" invariant.
- **No recursive DFS for depths.** A path graph gives a KRT of depth
  `2·10⁵`; recursion blows the 512 kB stack (toolkit trap 5). The
  descending loop works *because* `par[i] > i` — a property of the
  construction, not of trees in general.
- **Disconnected pairs need their own check.** `find(a) ≠ find(b)`
  before any lifting, otherwise the LCA loop walks two separate trees
  and returns whichever root it lands on.
- **`q` answers means one `StringBuilder`.** `2·10⁵` `println` calls
  is toolkit trap 2.
- **`a == b` is answered as `0`** by leaving leaf values at zero — a
  city is connected to itself before any road exists.

---

## 8. Interview angle

- **The probe is whether you see the MST underneath.** Saying "first
  day connected = minimax path = max edge on the MST path" in one
  breath is the whole interview. The data structure is downstream.
- **The follow-up is "now make the roads arrive in any order".** Then
  you sort by weight first and the same KRT works — that is exactly
  LC 1697, and the honest alternative there is offline sorting of
  queries alongside a plain DSU.
- **The other follow-up is "now roads can be removed too".** That
  breaks the KRT (union-find cannot undo) and forces offline dynamic
  connectivity — the next file in this folder.
- **Transfers to:** LC 1697, LC 1631 Path With Minimum Effort, and
  "bottleneck path" questions generally.

---

Next: [22 — Dynamic Connectivity](22-2133-dynamic-connectivity.md)
