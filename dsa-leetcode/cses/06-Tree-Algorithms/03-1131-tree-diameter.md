# 03. Tree Diameter

> **CSES 1131** · [Task page](https://cses.fi/problemset/task/1131)
> **Difficulty** ★★★☆☆ · **Pattern** Subtree DP, two deepest branches
> **LeetCode cousin** Diameter of Binary Tree (543)
> **Harness** FastIO required

---

## 1. The problem

You are given a tree with `n` nodes. Its **diameter** is the largest
distance between any two nodes, where distance means the number of
edges on the unique path between them. Print that number.

**Input** — line 1 holds `n`. The next `n-1` lines each hold two
integers `a b`, an edge between nodes `a` and `b`.

**Output** — one integer: the diameter.

| Quantity | Range |
|---|---|
| `n` (nodes) | `1 ≤ n ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input
5
1 2
1 3
3 4
3 5

Output
3
```

The path `2 → 1 → 3 → 5` uses three edges and nothing longer exists:
node 4 gives the equally long `2 → 1 → 3 → 4`, and any path staying
inside one branch is shorter.

---

## 2. What is really being asked

**Every path in a tree has a unique highest point.** Root the tree
anywhere and take any path `u … w`; walking up from both ends they
meet at exactly one node, their LCA. So all paths partition cleanly by
"which node is the top of this path".

**That turns a global maximum over `O(n²)` pairs into a local
maximum over `n` nodes.** For a fixed top node `v`, the longest path
topped at `v` is: the deepest reach into one child subtree, plus the
deepest reach into a *different* child subtree. Nothing else can be
longer, because a third branch would not form a path.

**So the answer is one number per node, maxed.**

```
diameter = max over v of ( deepest(c₁) + deepest(c₂) )
```

**Read it as:** at each node, add the two longest downward branches
and remember the best total over all nodes.

- `deepest(c)` — one more than the longest downward path from child
  `c`; it is `0` when the branch does not exist
- `c₁`, `c₂` — two **distinct** children of `v`

---

## 3. Brute force

**The honest first idea.** Run a BFS from every node, take the largest
distance seen, and report the maximum over all starts.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n · (n + m) ≈ 2·10⁵ · 4·10⁵ = 8·10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~800 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `n` full traversals is a factor of `2·10⁵` over budget,
so the answer must come out of a *constant* number of sweeps.

- `m` — number of edges, exactly `n - 1` in a tree

Still worth writing locally — it is the oracle you stress-test the
real solution against on random trees with `n ≤ 8`.

---

## 4. Optimal approach

One upward sweep. At every node keep the **two** best downward
branch lengths, never just the best one:

```
                  v                 best1[v] = 3   (via c2)
            ┌─────┼─────┐           best2[v] = 2   (via c1)
           c1     c2    c3
           │      │     │           path topped at v
           ·      ·     ·              = best1 + best2
           │      │                    = 3 + 2 = 5
           ·      ·
                  │
                  ·

   pushing v's own value up to par[v]:   d = best1[v] + 1

   if d > best1[par] : best2[par] = best1[par]; best1[par] = d
   else if d > best2[par] :               best2[par] = d
```

**Read it as:** each node reports one number upward — its own deepest
reach plus the edge to its parent — and each parent keeps a running
top-two of everything its children reported.

- `best1[v]`, `best2[v]` — longest and second-longest downward path
  from `v`, both `0` if `v` has no children
- keeping only `best1` is the classic bug: the diameter then never
  bends at a node, and a star graph returns `1` instead of `2`

**Why top-two and not a sort?** A star centre has `2·10⁵` children.
Sorting each child list is `O(n log n)` overall and needlessly slow;
the two-variable running max is `O(1)` per edge.

**Order of evaluation, without recursion.** Same device as files 01
and 02: BFS from node 1 into `par[]` and `order[]`, then sweep `order`
backwards. A path-shaped tree with `n = 2·10⁵` is a guaranteed CSES
test and overflows the ~512 kB JVM stack in a recursive `dfs` (toolkit
§4.3). Fix A — `new Thread(null, Main::solve, "main", 1 << 26)` — also
rescues it; the sweep is preferred because its `int[n]` cost is
explicit.

**The algorithm.**

1. Build undirected CSR adjacency.
2. BFS from node 1 filling `par[]`, `order[]`.
3. For `i = n-1` down to `0`, let `v = order[i]`:
   - `ans = max(ans, best1[v] + best2[v])`
   - `d = best1[v] + 1`; fold `d` into `best1[par[v]]` / `best2[par[v]]`
4. Print `ans`.

**Invariant.** When `order[i]` is processed, every child of
`order[i]` has already pushed its value up, so `best1[v]` and
`best2[v]` are the true top two downward branch lengths at `v`.

**The famous alternative — double BFS.** BFS from node 1, take the
farthest node `x`; BFS from `x`, take the farthest node `y`;
`dist(x,y)` is the diameter. The lemma: the farthest node from *any*
start is always an endpoint of some diameter. It is two passes instead
of one and just as fast, but it is unweighted-or-nonnegative-only and
it does not extend to "longest path with a constraint", so the DP is
the version worth memorising.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = Math.max(1, n - 1);
        int[] ea = new int[m], eb = new int[m];
        int[] deg = new int[n + 2];
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            deg[a]++; deg[b]++;
        }

        // undirected CSR: adj[head[v] .. head[v+1]-1]
        int[] head = new int[n + 2];
        for (int v = 1; v <= n; v++) {
            head[v + 1] = head[v] + deg[v];
        }
        int[] pos = new int[n + 2];
        System.arraycopy(head, 0, pos, 0, n + 2);
        int[] adj = new int[Math.max(1, 2 * (n - 1))];
        for (int i = 0; i < n - 1; i++) {
            adj[pos[ea[i]]++] = eb[i];
            adj[pos[eb[i]]++] = ea[i];
        }

        // BFS order: parents before children, zero JVM frames
        int[] par = new int[n + 1];
        int[] order = new int[n];
        int tail = 0;
        order[tail++] = 1;
        for (int h = 0; h < tail; h++) {
            int u = order[h];
            for (int j = head[u]; j < head[u + 1]; j++) {
                int w = adj[j];
                if (w != par[u]) { par[w] = u; order[tail++] = w; }
            }
        }

        int[] b1 = new int[n + 1];   // longest downward branch
        int[] b2 = new int[n + 1];   // second longest, distinct child
        int ans = 0;
        for (int i = n - 1; i >= 0; i--) {
            int v = order[i];
            int through = b1[v] + b2[v];   // path bending at v
            if (through > ans) ans = through;
            if (v == 1) continue;          // root has no parent
            int p = par[v], d = b1[v] + 1;
            if (d > b1[p]) { b2[p] = b1[p]; b1[p] = d; }
            else if (d > b2[p]) b2[p] = d;
        }

        io.print(ans);
        io.print('\n');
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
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

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| BFS from every node | `O(n²)` | `O(n)` | ~800 s, TLE |
| Double BFS | `O(n)` | `O(n)` | ~15 ms, AC |
| Top-two subtree DP | `O(n)` | `O(n)` | ~15 ms, AC |

Both linear methods touch every edge a constant number of times. The
DP wins on generality: add edge weights and it is unchanged.

---

## 7. Gotchas

- **Keeping only the best branch is the classic wrong answer.** You
  need `best1 + best2`. Test a star with 4 leaves: the correct answer
  is `2`; a single-branch version prints `1`.
- **`b2` must come from a *different* child.** The push-up form above
  guarantees this automatically, because each child contributes
  exactly once. Recomputing `b1` and `b2` by scanning the children
  list twice is where people accidentally use the same child twice.
- **`n = 1` gives `0`** — guard the `2*(n-1) = 0` allocation.
- **Recursion dies on the chain test:** `2·10⁵` in a line is ~20× the
  default JVM frame budget. Reverse-BFS sweep, or the `1 << 26` thread.
- **`int` is safe here** — the diameter is at most `n - 1`. It becomes
  a `long` the moment edges carry weights up to `10⁹`.
- **Skip the parent push at the root.** Writing into `b1[par[1]]` is
  harmless but meaningless; the explicit `if (v == 1)` says so.

---

## 8. Interview angle

- **The probe is "prove the double-BFS trick."** The proof is a short
  exchange argument: if `x` is farthest from `s` but is not a diameter
  endpoint, you can splice the `s…x` path into a claimed diameter and
  get something longer — contradiction. Say it in one sentence, then
  offer the DP as the version you would actually ship.
- **The follow-up is weights.** "Edges now have weights up to `10⁹`."
  The DP is character-for-character the same with `d = b1[v] + w`
  and `long` accumulators. Double BFS still works for non-negative
  weights only if you replace BFS with Dijkstra or a weighted DFS.
- **The second follow-up is "print the path, not the length."** Store
  which child produced `b1`, then walk down both branches from the
  argmax node. `O(n)` extra, and it is the same bookkeeping as
  reconstructing an LIS.
- **Transfers to** LeetCode 543 (Diameter of Binary Tree), 124 (Binary
  Tree Maximum Path Sum) and 1522 (N-ary diameter) — all three are
  "combine the two best children at every node".
