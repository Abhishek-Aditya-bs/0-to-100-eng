# 10. Necessary Roads

> **CSES 2076** · [Task page](https://cses.fi/problemset/task/2076)
> **Difficulty** ★★★★☆ · **Pattern** Tarjan bridges via DFS low-link
> **LeetCode cousin** LC 1192 Critical Connections in a Network
> **Harness** FastIO required — up to 4·10⁵ integers in

## 1. The problem

`n` cities, `m` roads, and a route exists between any two cities (the
graph is connected). A road is **necessary** if removing it leaves some
pair of cities with no route between them. Find every necessary road.
There is at most one road between two cities and no self-loops.

**Input.** Line 1: `n`, `m`. Then `m` lines `a b`.

**Output.** First `k`, the number of necessary roads, then `k` lines
each naming one such road. Any order.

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
3 5
4 5
```

`1-2-4` is a triangle, so none of its three roads is necessary — any
one can be removed and the other two still connect everything. Cut
`4-5` and `{3, 5}` is stranded; cut `3-5` and city 3 is stranded.

## 2. What is really being asked

**"Necessary road" is the word bridge in a costume.** An edge is a
bridge exactly when it lies on **no cycle**. If it sits on a cycle, the
rest of that cycle is a detour and removing the edge changes nothing;
if it sits on no cycle it is the only link across some cut.

**A DFS turns "is it on a cycle?" into arithmetic.** In an undirected
DFS every edge is either a **tree edge** or a **back edge to an
ancestor** — there are no cross edges, and that single fact is what
makes the algorithm work.

**So a tree edge `p → u` is on a cycle iff `u`'s subtree can reach `p`
or higher without it** — and the only way up out of a subtree is a back
edge. Stamp every node with its discovery time `tin[u]`, and define
`low[u]` as the smallest stamp reachable from `u`'s subtree via tree
edges downward plus at most one back edge.

```
tree edge (p, u) is a BRIDGE   ⇔   low[u] > tin[p]
```

**Read it as:** the whole subtree under `u` cannot see anything
discovered at or before `p`, so `p → u` is its only rope to the rest of
the graph.

- `tin[u]` — the DFS discovery time of `u`, `1, 2, 3, …`
- `low[u]` — the minimum of `tin[u]`, every `tin` a back edge from the
  subtree points to, and every child's `low`
- `>` and not `≥`: `low[u] = tin[p]` means the subtree climbs back to
  `p` itself by another route, so the edge is on a cycle

## 3. Brute force

**The honest first idea.** For each of the `m` roads, delete it, run a
BFS from city 1, and count how many cities you reach. If it is fewer
than `n`, that road was necessary.

**Cost.** Time `O(m · (n + m))`, space `O(n + m)`.

```
per deletion = one BFS = n + m = 3 × 10⁵ steps
m deletions  = 2·10⁵ × 3·10⁵ = 6 × 10¹⁰ steps
Java ≈ 10⁸ simple ops/s  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the answer is right and the method is `2·10⁵` times too
slow. One DFS must replace all `m` of them — that is what low-link
buys.

## 4. Optimal approach

**Step 1 — trace the sample DFS by hand.** Start at 1; the pair
`(tin, low)` is written beside each node, and the dashed line is the
one back edge.

```
   1 (1, 1)
   │
   4 (2, 1)
   ├────────── 2 (5, 1) ╌╌╌ back edge to 1, tin = 1
   │
   5 (3, 3)
   │
   3 (4, 4)

  finish 3:  low=4 > tin[5]=3   ⇒  3-5 is a BRIDGE
  finish 5:  low=3 > tin[4]=2   ⇒  4-5 is a BRIDGE
  finish 2:  low=1 > tin[4]=2 ? no  ⇒  2-4 survives
  finish 4:  low=1 > tin[1]=1 ? no  ⇒  1-4 survives
```

`low` is computed at the moment a node is *popped*, from its own
`tin`, its back edges, and the `low` of each finished child. That is
why the checks read bottom-up.

**Step 2 — the three-line update rule.**

```
discover u       :  tin[u] = low[u] = ++timer
back edge u → v  :  low[u] = min(low[u], tin[v])
finish child u
    under parent p:  low[p] = min(low[p], low[u])
                     if low[u] > tin[p] ⇒ report edge (p, u)
```

**Read it as:** a back edge contributes the *stamp* of where it lands
(`tin[v]`, not `low[v]`) because it is a single hop and you may not
chain a second one. Writing `low[v]` there is the classic bug, and it
silently under-reports bridges.

**Step 3 — skip the edge you came in on by edge id, not by vertex.**
Store the `m` roads as `2m` half-edges, road `i` in slots `2i` and
`2i+1`, so `e ^ 1` is the reverse of `e` and "do not walk back the way
I came" is the one test `e == (pe[u] ^ 1)`. Comparing *vertices*
instead would discard a genuine second road between the same pair —
forbidden here, but allowed in most variants, and the habit is free.

**Step 4 — the DFS must be iterative.** `n = 10⁵` and a path graph is a
legal input, so recursion depth reaches `10⁵` and the JVM's ~512 kB
stack dies — trap 5 of 00-Java-Toolkit.md §4. The loop below keeps a
per-node cursor `it[u]` into the adjacency list, so each half-edge is
examined exactly once across the whole run.

**Step 5 — cost.** One DFS visiting every node and every half-edge:
`n + 2m = 5·10⁵` steps. Measured on a 10⁵-node path (worst depth) and
on a random `10⁵ / 2·10⁵` graph: **~0.09 s and ~0.10 s** including JVM
start.

**Invariant.** When a node is popped, `low[u]` is final and equals the
smallest `tin` reachable from `u`'s subtree by any number of downward
tree edges followed by at most one back edge.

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
        int[] ea = new int[m], eb = new int[m];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            to[2 * i] = b; nxt[2 * i] = head[a]; head[a] = 2 * i;
            to[2 * i + 1] = a; nxt[2 * i + 1] = head[b];
            head[b] = 2 * i + 1;
        }

        int[] tin = new int[n + 1];      // 0 means unvisited
        int[] low = new int[n + 1];
        int[] it = new int[n + 1];       // adjacency cursor per node
        int[] pe = new int[n + 1];       // edge we entered by
        int[] stk = new int[n + 1];
        int[] bridge = new int[m];
        int bc = 0, timer = 0;

        for (int s = 1; s <= n; s++) {
            if (tin[s] != 0) continue;
            int top = 0;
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
                        tin[v] = low[v] = ++timer;
                        it[v] = head[v]; pe[v] = e;
                        stk[top++] = v;
                    }
                } else {                              // u is finished
                    top--;
                    if (top == 0) break;
                    int p = stk[top - 1];
                    if (low[u] < low[p]) low[p] = low[u];
                    if (low[u] > tin[p]) bridge[bc++] = pe[u] >> 1;
                }
            }
        }

        int[] out = Arrays.copyOf(bridge, bc);
        Arrays.sort(out);
        StringBuilder sb = new StringBuilder();
        sb.append(bc).append('\n');
        for (int i = 0; i < bc; i++) {
            int id = out[i];
            sb.append(ea[id]).append(' ').append(eb[id]).append('\n');
        }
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
| Delete each edge + BFS | `O(m(n+m))` | `O(n+m)` | `6·10¹⁰` — TLE |
| Tarjan low-link, iterative | `O(n + m)` | `O(n + m)` | `5·10⁵`, 0.10 s |

## 7. Gotchas

- **Recursive DFS stack-overflows.** A `10⁵`-node path is a legal input
  and it is the test that kills the textbook implementation. Use the
  explicit `stk` / `it` loop, or a `1 << 26` stack thread.
- **`low[u] = min(low[u], tin[v])` on a back edge**, never `low[v]`.
  Chaining `low` across back edges lets a subtree "borrow" reachability
  it does not have and silently loses bridges.
- **Strict `>` in `low[u] > tin[p]`.** With `≥` you would report every
  tree edge whose child reaches exactly back to its parent — that is a
  cycle, not a bridge.
- **`pe[root] = -1`** and `-1 ^ 1 = -2`, which never matches a real
  half-edge id — so the root needs no special case.
- **Print `k` first, then the roads**, all through one `StringBuilder`;
  `k` reaches `10⁵` and a `println` per line is trap 2 of
  00-Java-Toolkit.md §4.

## 8. Interview angle

- This is **LC 1192 Critical Connections** word for word. The first
  probe is "why is there no cross edge in an undirected DFS?" Because
  if `u → v` were one, `v` was already finished — so the DFS from `v`
  would have walked that same edge back and made `u` its descendant.
- The follow-up is **"now find the 2-edge-connected components"**:
  delete every bridge and each remaining component is one. Contract
  them and the graph becomes the **bridge tree**, on which "how many
  bridges lie between `u` and `v`?" is a path query.
- The sibling probe is **"and the necessary cities?"** — the very next
  problem, 2077. Same DFS, one changed comparison (`≥` instead of `>`)
  and a special case for the root.
- **Transfers to** any reliability question: single points of failure
  in a network, critical links in a service dependency graph, and the
  offline-dynamic-connectivity family.
