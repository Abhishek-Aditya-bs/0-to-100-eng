# 02. Tree Matching

> **CSES 1130** · [Task page](https://cses.fi/problemset/task/1130)
> **Difficulty** ★★★☆☆ · **Pattern** Two-state subtree DP (matching)
> **LeetCode cousin** House Robber III (337)
> **Harness** FastIO required

---

## 1. The problem

You are given a tree with `n` nodes. A **matching** is a set of edges
such that every node is an endpoint of at most one chosen edge. Find
the size of the largest possible matching.

**Input** — line 1 holds `n`. The next `n-1` lines each hold two
integers `a b`, an edge between nodes `a` and `b`.

**Output** — one integer: the maximum number of edges in a matching.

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
2
```

Pick edges `(1,2)` and `(3,4)`. Nodes 1, 2, 3, 4 are each used once
and node 5 is left out. You cannot do better: node 3 touches three of
the four edges, so at most one of those three can be chosen, plus the
single edge `(1,2)` — two total.

---

## 2. What is really being asked

**Maximum matching in a general graph is hard** — Edmonds' blossom
algorithm, `O(V·E)`, not something you write in an interview. On a
**tree** it collapses to a linear DP, and recognising that collapse is
the whole point of the problem.

**Why trees are easy.** Pick a root; every edge now points from a node
to its parent. The only decision at `v` is: *spend `v` on an edge to
one of my children, or leave `v` free for my parent to grab?* Two
states — and choices in different child subtrees never interact.

**This is House Robber III with a different payoff.** LC 337 asks "take
this node's money, then children are banned"; here it is "take this
node's edge to one child, then that child is banned". Same two-state
fold up the tree, different merge arithmetic.

**Naming the states.**

```
dp0[v] = best matching inside v's subtree, v LEFT FREE
dp1[v] = best matching inside v's subtree, v MATCHED to a child
```

**Read it as:** two numbers per node — one promising the parent that
`v` is still available, one that already spent `v` downward.

---

## 3. Brute force

**The honest first idea.** Every edge is in or out: enumerate all
`2^(n-1)` subsets of edges, check each for a repeated endpoint, keep
the largest valid one.

**Cost.** Time `O(2ⁿ · n)`, space `O(n)`.

```
n = 20   ⇒  2¹⁹ · 20 ≈ 10⁷ ops        (fine)
n = 40   ⇒  2³⁹ · 40 ≈ 2·10¹³ ops     (~2 days)
n = 2·10⁵ ⇒  not a number worth writing down
```

**Read it as:** subset enumeration is only alive up to `n ≈ 25`, so it
is a correctness oracle for testing, never a submission.

**The greedy that is also right.** Repeatedly take a leaf, match it to
its parent, delete both. Optimal by exchange: if an optimal matching
leaves leaf `u` unmatched, its parent is either free (add the edge —
contradiction) or matched elsewhere, and swapping that edge for
`(u, parent)` keeps the size. Give the DP in an interview anyway — it
generalises to weighted matching and the greedy does not.

---

## 4. Optimal approach

Two states per node, merged child by child:

```
              v                      dp0[v] : v stays free
            / | \                    dp1[v] : v uses one child edge
           c1 c2 c3

  best(c) = max(dp0[c], dp1[c])     "c's subtree, v doesn't care"

  dp0[v] = Σ best(c)                 every child independent

  dp1[v] = Σ best(c)                 ... then upgrade exactly one:
           + max over c of
             ( 1 + dp0[c] - best(c) )
              └┬┘  └──┬──┘  └──┬──┘
               │      │        └ refund what c contributed before
               │      └ c must now be FREE to take the edge
               └ the new edge (v,c) itself
```

**Read it as:** compute the "nobody is matched to `v`" total first,
then find the single child where re-deciding — forcing that child
free and paying one edge — costs the least.

- `best(c)` — the child's subtree value when `v` is not involved
- the `max over c` term is `≤ 1` and may be negative, which is why a
  leaf (no children) must get `dp1 = -∞`, never `0`

**Answer** = `max(dp0[root], dp1[root])`.

**Evaluation order, without recursion.** A chain of `2·10⁵` nodes
blows the ~512 kB JVM stack long before the DP finishes (toolkit
§4.3). So: BFS from node 1 recording `par[]` and `order[]`, then sweep
`order` **backwards**. Every child is finalised before its parent is
read, and no JVM frame is ever created. The alternative — Fix A,
`new Thread(null, Main::solve, "main", 1 << 26)` — works too, but the
BFS sweep keeps the memory cost visible as a plain `int[n]`.

**The algorithm.**

1. Build undirected CSR adjacency (`2(n-1)` slots).
2. BFS from 1 filling `par[]` and `order[]`.
3. For `i = n-1` down to `0`, let `v = order[i]`:
   - `sum = 0`, `gain = NEG` (a large negative sentinel)
   - for each neighbour `c ≠ par[v]`:
     `m = max(dp0[c], dp1[c])`; `sum += m`;
     `gain = max(gain, 1 + dp0[c] - m)`
   - `dp0[v] = sum`; `dp1[v] = sum + gain`
4. Print `max(dp0[1], dp1[1])`.

**Invariant.** When `order[i]` is processed, `dp0` and `dp1` are final
for every node strictly deeper in the BFS order, and they describe
matchings entirely contained in those subtrees.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] ea = new int[n - 1 > 0 ? n - 1 : 1];
        int[] eb = new int[n - 1 > 0 ? n - 1 : 1];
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

        // BFS: no recursion, chain of 2e5 would blow the stack
        int[] par = new int[n + 1];
        int[] order = new int[n];
        int tail = 0;
        order[tail++] = 1;
        par[1] = 0;
        for (int h = 0; h < tail; h++) {
            int u = order[h];
            for (int j = head[u]; j < head[u + 1]; j++) {
                int w = adj[j];
                if (w != par[u]) { par[w] = u; order[tail++] = w; }
            }
        }

        final int NEG = -1_000_000_000;
        int[] dp0 = new int[n + 1];
        int[] dp1 = new int[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            int v = order[i];
            int sum = 0, gain = NEG;
            for (int j = head[v]; j < head[v + 1]; j++) {
                int c = adj[j];
                if (c == par[v]) continue;
                int m = Math.max(dp0[c], dp1[c]);
                sum += m;
                int cand = 1 + dp0[c] - m;   // spend v on edge (v,c)
                if (cand > gain) gain = cand;
            }
            dp0[v] = sum;
            dp1[v] = sum + gain;   // leaf ⇒ stays hugely negative
        }

        io.print(Math.max(dp0[1], dp1[1]));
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
| Enumerate edge subsets | `O(2ⁿ·n)` | `O(n)` | dead past `n ≈ 25` |
| Blossom (general graph) | `O(V·E)` | `O(V+E)` | correct, absurd overkill |
| Two-state subtree DP | `O(n)` | `O(n)` | ~15 ms, AC |

Every node is visited twice and every edge is scanned twice — once in
the BFS, once in the DP sweep.

---

## 7. Gotchas

- **A leaf's `dp1` must be `-∞`, not `0`.** If you initialise `gain`
  to `0` instead of a negative sentinel, a leaf claims it is matched
  downward for free and the answer inflates. Keep `NEG` around
  `-10⁹` so `sum + gain` stays comfortably inside `int` range.
- **`dp1[v]` is not `1 + dp0[c] + Σ best(other children)` computed
  from scratch.** Writing it that way is `O(children²)` per node and
  quadratic on a star graph. The `sum + (1 + dp0[c] - best(c))`
  refund form is the same value in one pass.
- **`par[root] = 0` is what makes `c != par[v]` safe.** Node 0 does
  not exist, so the root never skips a real neighbour; `par[1] = 1`
  would silently drop a child. And `n = 1` means zero edges — guard
  the `adj` allocation, answer `0`.
- **Undirected edges go in twice.** Forgetting the second insertion
  gives a BFS that only reaches nodes whose input order happened to be
  parent-first — it will pass the sample and fail test 3.

---

## 8. Interview angle

- **The probe is "why is matching easy here?"** Answer with the
  structural reason: a tree has no odd cycles, so the blossom
  contraction that makes general matching hard never fires, and
  rooting turns each node's choice into a local two-state decision.
- **The follow-up is the weighted version.** Each edge has a weight,
  maximise total weight. Identical DP; replace the `1` with `w(v,c)`.
  Ask for it — the interviewer usually wants to see that the `-∞`
  sentinel and the refund term survive unchanged.
- **The second follow-up is "recover the matching, not just its
  size."** Store which child produced `gain` at each node, then walk
  down from the root deciding state by state. `O(n)` extra.
- **Transfers to** LeetCode 337 (House Robber III), 968 (Binary Tree
  Cameras) and 1483 — all the same "two or three states per node,
  fold upward" pattern that dominates tree-DP interviews.
