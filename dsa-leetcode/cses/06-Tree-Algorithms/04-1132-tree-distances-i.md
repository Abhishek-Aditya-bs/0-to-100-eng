# 04. Tree Distances I

> **CSES 1132** · [Task page](https://cses.fi/problemset/task/1132)
> **Difficulty** ★★★★☆ · **Pattern** Rerooting DP (in-tree + out-tree)
> **LeetCode cousin** Sum of Distances in Tree (834)
> **Harness** FastIO required

---

## 1. The problem

You are given a tree with `n` nodes. For **every** node, report the
distance to the node farthest from it, counting edges.

**Input** — line 1 holds `n`. The next `n-1` lines each hold two
integers `a b`, an edge between `a` and `b`.

**Output** — `n` integers: for each node `1, 2, …, n`, its maximum
distance to any other node.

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
2 3 2 3 3
```

Node 1 reaches 4 and 5 in two edges. Node 2 hangs one extra edge below
node 1, so it reaches 4 and 5 in three. Node 3 sits in the middle: its
farthest node is 2, two edges away.

---

## 2. What is really being asked

**This is file 03 asked `n` times.** Tree Diameter wanted one global
maximum; this wants the "eccentricity" of every node. Running the
diameter DP from each root is `O(n²)` and dies, so the technique has
to be **rerooting**.

**The one idea behind rerooting.** A subtree DP answers "best thing
reachable from `v` **downward**". The missing half is "best thing
reachable **upward**, through my parent" — and rerooting computes that
in a second, top-down pass reusing the first pass's numbers.

**Split every path by its first step.** From `v` the farthest node is
reached either by stepping into a child or by stepping to the parent.
Two candidates, take the max:

```
answer[v] = max( down[v], up[v] )
```

**Read it as:** the best downward reach and the best upward reach are
the only two things a node can do, and they are computed by two sweeps
in opposite directions.

- `down[v]` — longest path from `v` staying inside `v`'s subtree
- `up[v]` — longest path from `v` whose first edge goes to `par[v]`

**The whole difficulty is one exclusion.** When `v` asks its parent
"what is your best branch?", the parent must answer *without counting
the branch that goes through `v`* — otherwise the path doubles back on
itself. That is why the down pass stores the **top two** branches and
remembers which child produced the top one.

---

## 3. Brute force

**The honest first idea.** For each node, BFS the whole tree and take
the largest distance.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n · (n + m) ≈ 2·10⁵ · 4·10⁵ = 8·10¹⁰ ops
Java does ~10⁸ simple ops/s  ⇒  ~800 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** `n` independent traversals is `2·10⁵` times the
budget; the second pass must *share* work with the first, not repeat
it.

**The shortcut that is actually correct.** Find a diameter `(x, y)`
by double BFS, then `answer[v] = max(dist(v,x), dist(v,y))`. Three BFS
runs, `O(n)`, and it passes. Worth knowing — but rerooting is the
transferable skill, it survives weights and other aggregates, and it
is what the interviewer is fishing for. This file ships rerooting.

---

## 4. Optimal approach

Two sweeps over the same BFS order, in opposite directions:

```
 PASS 1 — down (reverse BFS order, children first)

        1                     b1[v] = longest downward branch
       / \                    b2[v] = second longest, other child
      2   3                   bc[v] = which child produced b1[v]
          |\
          4 5                 b1[3]=1  b2[3]=1  bc[3]=4
                              b1[1]=2  b2[1]=1  bc[1]=3

 PASS 2 — up (forward BFS order, parents first)

        1      up[1] = 0                (root: nothing above)
        │
        ▼      up[c] = 1 + max( up[p], sibling-best(p, c) )
        c                          └─┬─┘   └──────┬──────┘
                              go further up   detour into a
                                              DIFFERENT child

  sibling-best(p, c) =  b2[p]   if bc[p] == c      ← exclude self
                        b1[p]   otherwise

  answer[v] = max( b1[v], up[v] )
```

**Read it as:** pass 1 folds information from the leaves to the root;
pass 2 pushes the complement back down, and the `bc` check is what
stops a node from bouncing off its own subtree.

- `b1`, `b2` — top two downward branch lengths at a node, `0` if the
  branch does not exist
- `bc[p]` — the child that produced `b1[p]`; if the asking child *is*
  that child, the parent must fall back to `b2[p]`

**Why `b2` is enough and `b3` is never needed.** Exactly one child is
excluded per query, so the best surviving branch is either the top one
(if it was not excluded) or the runner-up (if it was). Top-two covers
every case.

**Order of evaluation, without recursion.** BFS from node 1 fills
`par[]` and `order[]`; pass 1 walks it backwards, pass 2 forwards.
Zero JVM frames — the `2·10⁵`-node path is a certain CSES test and
would blow the ~512 kB default stack in a recursive `dfs` (toolkit
§4.3). Fix A, `new Thread(null, Main::solve, "main", 1 << 26)`, also
works, but rerooting needs both directions anyway, so the order array
is the natural structure and the stack question disappears.

**The algorithm.**

1. Build undirected CSR adjacency; BFS from 1 into `par[]`, `order[]`.
2. Backwards over `order`: push `b1[v] + 1` from `v` into its parent,
   maintaining `b1`, `b2`, `bc`.
3. Forwards over `order`: for each child `c` of `v`,
   `up[c] = 1 + max(up[v], bc[v] == c ? b2[v] : b1[v])`.
4. Print `max(b1[v], up[v])` for `v = 1 … n`.

**Invariant.** After pass 1, `b1[v]` is the exact longest downward
path from `v`. After pass 2 reaches `v`, `up[v]` is the exact longest
path from `v` whose first edge leaves `v`'s subtree.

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

        int[] b1 = new int[n + 1];   // best downward branch
        int[] b2 = new int[n + 1];   // runner-up, different child
        int[] bc = new int[n + 1];   // child that produced b1
        for (int i = n - 1; i >= 1; i--) {      // PASS 1: upward
            int v = order[i], p = par[v], d = b1[v] + 1;
            if (d > b1[p]) { b2[p] = b1[p]; b1[p] = d; bc[p] = v; }
            else if (d > b2[p]) b2[p] = d;
        }

        int[] up = new int[n + 1];
        for (int i = 0; i < n; i++) {           // PASS 2: downward
            int v = order[i];
            for (int j = head[v]; j < head[v + 1]; j++) {
                int c = adj[j];
                if (c == par[v]) continue;
                int sib = (bc[v] == c) ? b2[v] : b1[v];  // exclude c
                up[c] = 1 + Math.max(up[v], sib);
            }
        }

        StringBuilder sb = new StringBuilder(n * 7);
        for (int v = 1; v <= n; v++) {
            sb.append(Math.max(b1[v], up[v]));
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
| Diameter endpoints, 3 BFS | `O(n)` | `O(n)` | ~20 ms, AC |
| Rerooting DP, 2 passes | `O(n)` | `O(n)` | ~20 ms, AC |

Rerooting reads every edge four times total — twice in the BFS, once
in each DP pass — and allocates six `int[n+1]` arrays, about 5 MB at
the maximum `n`. Well inside 512 MB.

---

## 7. Gotchas

- **Forgetting to exclude the asking child is the bug.** Without the
  `bc[v] == c` test, `up[c]` counts a path that goes up to `v` and
  straight back down into `c` — the answer for a leaf then comes out
  too large. Test the 3-node path `1-2-3`; correct output is
  `2 1 2`, and the buggy version inflates the middle node to `3`.
- **`b2` must be seeded from a different child, not a different
  path.** The push-up form guarantees it, because each child pushes
  exactly once. Recomputing by scanning children twice invites using
  the same child for both slots.
- **Pass 1 must stop at `i = 1`.** Index `0` is the root, which has
  no parent; pushing into `b1[par[1]] = b1[0]` is a silent write to a
  slot that means nothing.
- **`n = 1` prints `0`** — both passes are empty.
- **One flush, not `n` printlns** (toolkit trap 2), and recursion dies
  on the chain test: two ordered sweeps, or the `1 << 26` thread.

---

## 8. Interview angle

- **The probe is "how do you avoid recomputing for each root?"** The
  phrase to say out loud is *rerooting*, and the sentence that shows
  you mean it is: "the down pass gives me the in-subtree answer, the
  up pass gives me the complement, and the only subtlety is excluding
  the child I am answering to."
- **The follow-up is Tree Distances II** (file 05 in this folder):
  same two passes, but the aggregate is a **sum** of distances rather
  than a max. Sums are invertible, so the exclusion becomes a
  subtraction instead of a top-two — strictly easier once you see it.
- **The second follow-up is "what if the aggregate is not
  invertible?"** Max is not — which is why this needs top-two. The
  general answer is prefix/suffix arrays over the child list:
  `O(children)` per node, `O(n)` overall, any associative merge.
- **Transfers to** LeetCode 834 (Sum of Distances in Tree), 310
  (Minimum Height Trees — the same eccentricity idea, answered from
  the diameter's centre) and 2467.
