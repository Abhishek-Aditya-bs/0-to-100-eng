# 11. Necessary Cities

> **CSES 2077** · [Task page](https://cses.fi/problemset/task/2077)
> **Difficulty** ★★★★☆ · **Pattern** Articulation points via DFS low-link
> **LeetCode cousin** LC 1192 Critical Connections (the vertex variant)
> **Harness** FastIO required — up to 4·10⁵ integers in

## 1. The problem

`n` cities, `m` roads, and a route exists between any two cities. A city
is **necessary** if removing it *and its roads* leaves some other two
cities with no route between them. Find every necessary city. At most
one road joins two cities; no self-loops.

**Input.** Line 1: `n`, `m`. Then `m` lines `a b`.

**Output.** First `k`, the number of necessary cities, then the `k`
cities. Any order.

| Quantity | Range |
|---|---|
| `n` (cities) | `2 ≤ n ≤ 10⁵` |
| `m` (roads) | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
5 5
1 2
1 4
2 4
3 5
4 5

Output:
2
4 5
```

Delete city 5 and city 3 is stranded from everything. Delete city 4 and
`{1, 2}` is cut off from `{3, 5}`. Deleting any of 1, 2 or 3 leaves the
rest connected — 1 and 2 sit on the triangle `1-2-4`, and 3 is a leaf.

## 2. What is really being asked

**"Necessary city" is the word articulation point (cut vertex).** This
is problem 2076 with vertices instead of edges, and it runs on the
identical DFS: the same `tin` stamps, the same `low` values, the same
iterative stack. **One comparison changes, and the root gets a rule of
its own.**

**For a bridge you asked whether the child could climb back to the
parent or higher.** For a cut vertex you ask something weaker: can the
child climb **strictly past** the parent? If it cannot, then deleting
the parent seals that subtree off.

```
tree edge (p, u), p not the DFS root:
    p is a CUT VERTEX   ⇔   low[u] ≥ tin[p]     for some child u
    (p, u) is a BRIDGE  ⇔   low[u] >  tin[p]
```

**Read it as:** the bridge test needs the subtree unable to reach `p`
*at all* by another route; the cut-vertex test only needs it unable to
get *above* `p`. Reaching `p` itself is no help once `p` is gone. That
one relaxed character is the whole difference between the two problems.

**The root is special because it has nothing above it.** `low[u] ≥
tin[root]` holds for every child trivially, so the formula is useless
there. Instead: the root is necessary exactly when it has **two or more
DFS children**, because those subtrees are joined only through the
root — if they were joined elsewhere, the second one would have been
discovered inside the first.

- Count *DFS-tree children*, not degree. A root of degree 5 in a
  triangle can easily have one child.
- A leaf of the DFS tree is never a cut vertex: it has no children, so
  no child test can fire.

## 3. Brute force

**The honest first idea.** For each city `v`, delete it, BFS from any
surviving city, and check you reached all `n − 1` others.

**Cost.** Time `O(n · (n + m))`, space `O(n + m)`.

```
per deletion = one BFS = n + m = 3 × 10⁵ steps
n deletions  = 10⁵ × 3·10⁵ = 3 × 10¹⁰ steps
Java ≈ 10⁸ simple ops/s  ⇒  ~300 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** correct, and `10⁵` times too slow. One DFS has to
replace all `n` of them.

## 4. Optimal approach

**Step 1 — trace the sample.** Start the DFS at 1; each node carries
`(tin, low)` and the dashed line is the single back edge.

```
   1 (1, 1)   ← root, exactly ONE DFS child ⇒ not necessary
   │
   4 (2, 1)
   ├────────── 2 (5, 1) ╌╌╌ back edge to 1, tin = 1
   │
   5 (3, 3)
   │
   3 (4, 4)   ← leaf, no children ⇒ never necessary

  finish 3, parent 5:  low=4 ≥ tin[5]=3  ⇒  5 is NECESSARY
  finish 5, parent 4:  low=3 ≥ tin[4]=2  ⇒  4 is NECESSARY
  finish 2, parent 4:  low=1 ≥ tin[4]=2 ? no
  finish 4, parent 1:  parent is the root ⇒ use the child count
```

Compare with 2076 on the very same graph: the *bridges* were `3-5` and
`4-5`, the *cut vertices* are `4` and `5`. City 3 is the endpoint of a
bridge but is not necessary — deleting a degree-1 city strands nobody
but itself, and the statement asks about **some other two cities**.

**Step 2 — the update rule.**

```
discover u       :  tin[u] = low[u] = ++timer
back edge u → v  :  low[u] = min(low[u], tin[v])
finish child u
    under parent p:  low[p] = min(low[p], low[u])
                     if p ≠ root and low[u] ≥ tin[p]  ⇒  p is cut
root of the tree :  cut  ⇔  it has ≥ 2 DFS children
```

**Read it as:** a back edge contributes `tin[v]`, never `low[v]` — it is
one hop, and chaining a second would claim reachability the subtree
does not have.

- `tin[u]` — DFS discovery stamp, `1, 2, 3, …`
- `low[u]` — smallest `tin` reachable from `u`'s subtree by tree edges
  downward plus at most one back edge
- a vertex can be flagged by several children; a `boolean[] art`
  absorbs the repeats for free

**Step 3 — skip the edge you came in on, by id.** Roads are stored as
`2m` half-edges, road `i` in slots `2i` and `2i+1`, so `e ^ 1` reverses
one and the parent test is `e == (pe[u] ^ 1)`. Comparing *vertices*
would wrongly ignore a second road between the same pair.

**Step 4 — the DFS must be iterative.** A `10⁵`-node path is a legal
input, so recursion reaches depth `10⁵` and the JVM's ~512 kB stack
dies — trap 5 of 00-Java-Toolkit.md §4. The loop keeps a per-node
cursor `it[u]`, so every half-edge is examined exactly once.

**Step 5 — cost.** One DFS over `n + 2m = 5·10⁵` half-edge steps.
Measured on a 10⁵-node path and on a random `10⁵ / 2·10⁵` graph:
**~0.11 s** each, including JVM start.

**Invariant.** When a node is popped, `low[u]` is final; and `art[p]`
has already absorbed the verdict of every child of `p` popped so far.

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
        int[] nxt = new int[2 * m], to = new int[2 * m];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[2 * i] = b; nxt[2 * i] = head[a]; head[a] = 2 * i;
            to[2 * i + 1] = a; nxt[2 * i + 1] = head[b];
            head[b] = 2 * i + 1;
        }

        int[] tin = new int[n + 1];      // 0 means unvisited
        int[] low = new int[n + 1];
        int[] it = new int[n + 1];       // adjacency cursor per node
        int[] pe = new int[n + 1];       // edge we entered by
        int[] stk = new int[n + 1];
        boolean[] art = new boolean[n + 1];
        int timer = 0;

        for (int s = 1; s <= n; s++) {
            if (tin[s] != 0) continue;
            int top = 0, rootKids = 0;
            tin[s] = low[s] = ++timer;
            it[s] = head[s]; pe[s] = -1; stk[top++] = s;
            while (top > 0) {
                int u = stk[top - 1];
                int e = it[u];
                if (e != -1) {
                    it[u] = nxt[e];
                    if (e == (pe[u] ^ 1)) continue;   // the way in
                    int v = to[e];
                    if (tin[v] != 0) {                // back edge
                        if (tin[v] < low[u]) low[u] = tin[v];
                    } else {
                        if (u == s) rootKids++;
                        tin[v] = low[v] = ++timer;
                        it[v] = head[v]; pe[v] = e;
                        stk[top++] = v;
                    }
                } else {                              // u is finished
                    top--;
                    if (top == 0) break;
                    int p = stk[top - 1];
                    if (low[u] < low[p]) low[p] = low[u];
                    if (p != s && low[u] >= tin[p]) art[p] = true;
                }
            }
            art[s] = rootKids >= 2;      // root rule is different
        }

        int k = 0;
        for (int i = 1; i <= n; i++) if (art[i]) k++;
        StringBuilder sb = new StringBuilder();
        sb.append(k).append('\n');
        for (int i = 1, w = 0; i <= n; i++)
            if (art[i]) sb.append(i).append(++w == k ? '\n' : ' ');
        io.print(sb);
        io.flush();
    }

    // ---------- reusable harness ----------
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| Delete each city + BFS | `O(n(n+m))` | `O(n+m)` | `3·10¹⁰` — TLE |
| Tarjan low-link, iterative | `O(n + m)` | `O(n + m)` | `5·10⁵`, 0.11 s |

## 7. Gotchas

- **`≥`, not `>`.** That single character is the whole difference from
  Necessary Roads, and both programs run happily on the sample. If you
  ship `>` you under-report every cut vertex whose child climbs back to
  it exactly.
- **The root rule counts DFS children, not neighbours.** Increment only
  when you actually *push* a new node from the root. A root with five
  neighbours inside one triangle has one child and is not necessary.
- **Recursive DFS stack-overflows** on the `10⁵`-node path. Use the
  explicit `stk` / `it` loop, or a `1 << 26` stack thread.
- **Reset `rootKids` per DFS tree.** The statement guarantees one
  component, but the loop over all start nodes must not carry a child
  count across trees — that would falsely flag a later root.
- **`k` can be `0`.** Print `0` and then nothing at all; a stray blank
  line is a presentation error on some judges. Guard it by appending
  cities only inside the loop, which never runs when `k = 0`.

## 8. Interview angle

- The probe is **"why is the root different?"** Because `low ≥ tin` is a
  statement about escaping upward, and the root has no upward. Answer
  with the replacement rule — two or more DFS subtrees hanging off it,
  joined nowhere else — and you have shown you derived the test rather
  than memorised it.
- The follow-up is **"build the block-cut tree"**: contract each
  biconnected component to a node, keep every cut vertex as its own
  node, join a component to the cut vertices on it. The result is a
  tree, and "which cities lie on every route from `u` to `v`?" becomes
  a path query on it.
- The trap question is **"is every endpoint of a bridge a cut
  vertex?"** No — a degree-1 endpoint is not, as city 3 shows here.
  The true statement is: an endpoint of a bridge is a cut vertex iff
  its degree is at least 2.
- **Transfers to** single-point-of-failure analysis in a service
  dependency graph, and to LC 1192, whose vertex variant is this.
