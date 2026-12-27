# 07. Even Outdegree Edges

> **CSES 2179** · [Task page](https://cses.fi/problemset/task/2179)
> **Difficulty** ★★★★☆ · **Pattern** DFS tree + bottom-up parity fix
> **LeetCode cousin** none — pure CP (nearest: LC 2097 *Valid
> Arrangement of Pairs*, which also orients edges under a degree rule)
> **Harness** FastIO required

---

## 1. The problem

Given an undirected simple graph, choose a direction for **every** edge
so that each node ends up with an **even outdegree** (zero counts as
even). Print any valid orientation, or `IMPOSSIBLE`.

**Input.** First line `n m`, then `m` lines `a b` — one undirected
edge each, at most one edge per pair, no self-loops.
**Output.** `m` lines `a b` meaning that edge is directed `a → b`, or
the single word `IMPOSSIBLE`.

| Quantity | Bound |
|---|---|
| `n` nodes / `m` edges | `1 ≤ n ≤ 10⁵`, `1 ≤ m ≤ 2·10⁵` |
| endpoints | `1 ≤ a, b ≤ n` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input           Output (one valid answer)
4 4             1 2
1 2             3 2
2 3             3 4
3 4             1 4
1 4
```

The nodes sit on a cycle `1-2-3-4-1`; that answer has `outdeg` equal
to `2, 0, 2, 0`, all even. Other orientations score too — any is taken.

---

## 2. What is really being asked

**Strip the direction language away.** Orienting an edge means handing
one token to the endpoint the arrow *leaves*; every edge hands out
exactly one token, and each node must receive an **even number** of
them. That is a parity system over GF(2) — one unknown bit per edge,
one equation per node — and computing it is exactly what we avoid.

**One counting fact decides feasibility.** Tokens are conserved, so
outdegrees inside a component add up to its edge count:

```
Σ over nodes v of component C : outdeg(v)  =  |E(C)|

every outdeg even  ⇒  the sum is even  ⇒  |E(C)| is even
```

**Read it as:** a component is solvable only if it holds an even number
of edges, because the outdegrees sum to exactly that number.

- `|E(C)|` — edges inside connected component `C`.
- A **per-component** test. Two disjoint triangles give `m = 6`, even,
  yet each component has 3 edges ⇒ impossible.

The interesting half: the condition is also **sufficient**, and the
proof of sufficiency *is* the algorithm.

---

## 3. Brute force

**The honest first idea, said out loud.** "Each edge is one bit, each
node is one parity equation — build the `n × m` GF(2) incidence matrix
and run Gaussian elimination; any solution is a valid orientation."
Correct, and worth killing on a napkin.

**Cost.** Time `O(n·m²/64)` with bitset rows, space `O(n·m/8)`.

```
n = 10⁵ , m = 2·10⁵
matrix  = 10⁵ × 2·10⁵ bits = 2·10¹⁰ bits = 2.5 GB   (cap 512 MB)
elim   ≈ 10⁵ · 2·10⁵ · 2·10⁵ / 64 ≈ 6·10¹² word ops
Java ~10⁸ ops/s  ⇒  ~17 hours  ⇒  TLE, and MLE first
```

Enumerating all `2ᵐ` orientations is worse and needs no arithmetic.

**What it buys us**: every column of that matrix has exactly two ones,
because an edge touches two nodes. A GF(2) system with two ones per
column is a graph in disguise, and graphs solve in linear time.

---

## 4. Optimal approach

Two ideas composed: **a DFS spanning tree** to order the decisions and
**a bottom-up parity fix** that spends each tree edge as the free knob
belonging to its child.

```
   DFS tree, root = 1            ╌╌▶ = back edge, oriented 4 → 1
            ┌───┐
            │ 1 │ ← the only node we cannot steer
            └─┬─┘
       ┌──────┴──────┐
     ┌─┴─┐         ┌─┴─┐
     │ 2 │         │ 3 │      pop order: 4, 2, 3, 1
     └─┬─┘         └───┘      (children strictly before parents)
     ┌─┴─┐
     │ 4 │╌ ╌ ╌ ╌ ╌ ╌▶ 1
     └───┘
```

1. Build the DFS tree. An undirected DFS has no cross edges, so every
   edge is a tree edge or a back edge; claim each edge the first time
   it is walked and it is classified exactly once.
2. **Back edges first.** When DFS at `u` meets a visited `v` over an
   unclaimed edge, orient it `u → v` and flip `u`'s parity bit. The
   choice is free; tree edges clean up after it.
3. **Post-order fix.** When `u` is popped, every edge at `u` is
   oriented except the edge to its parent. Read `u`'s parity:
   **odd** → orient `u → parent`, which makes `u` even and leaves the
   parent untouched; **even** → orient `parent → u`, which keeps `u`
   even and flips the parent, who is fixed when *it* is popped.
4. The root has no parent edge. Odd root ⇒ `IMPOSSIBLE`; even root ⇒
   done. Repeat per component, then print all `m` oriented edges.

**Why step 4 never surprises you.** Every non-root node is even by
construction and outdegrees sum to `|E(C)|`, so the root's parity is
`|E(C)| mod 2` — it fails exactly when §2 said it must.

**Invariant.** *When a node is popped, every incident edge except its
parent edge is already directed and the parent edge is still free, so
its parity can be forced even in a single move.*

---

## 5. Java solution

Iterative DFS, explicit stack, one iterator cursor per node. Trap 5 of
`00-Java-Toolkit.md` is live — a `10⁵`-node path is legal input and
blows the 512 kB JVM stack. Graph in CSR arrays, not nested lists.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {
    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] st = new int[n + 2];          // CSR start offsets
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b;
            st[a + 1]++; st[b + 1]++;
        }
        for (int v = 1; v <= n + 1; v++) st[v] += st[v - 1];
        int[] pos = new int[n + 2];
        System.arraycopy(st, 0, pos, 0, n + 2);
        int[] to = new int[2 * m], eid = new int[2 * m];
        for (int i = 0; i < m; i++) {
            int p = pos[ea[i]]++; to[p] = eb[i]; eid[p] = i;
            int q = pos[eb[i]]++; to[q] = ea[i]; eid[q] = i;
        }
        boolean[] vis = new boolean[n + 1];
        boolean[] used = new boolean[m];    // edge already claimed
        boolean[] flip = new boolean[m];    // true => print "b a"
        boolean[] odd = new boolean[n + 1]; // outdegree parity
        int[] par = new int[n + 1], pe = new int[n + 1];
        int[] it = new int[n + 2], stk = new int[n + 1];
        System.arraycopy(st, 0, it, 0, n + 2);
        for (int s = 1; s <= n; s++) {
            if (vis[s]) continue;
            vis[s] = true; pe[s] = -1;
            int top = 0; stk[top++] = s;
            while (top > 0) {
                int u = stk[top - 1];
                if (it[u] < st[u + 1]) {
                    int e = it[u]++;
                    int id = eid[e], v = to[e];
                    if (used[id]) continue;
                    used[id] = true;
                    if (!vis[v]) {          // tree edge: decide later
                        vis[v] = true; par[v] = u; pe[v] = id;
                        stk[top++] = v;
                    } else {                // back edge: u -> v
                        if (ea[id] != u) flip[id] = true;
                        odd[u] = !odd[u];
                    }
                } else {
                    top--;
                    int id = pe[u];
                    if (id < 0) {           // component root
                        if (odd[u]) {
                            io.println("IMPOSSIBLE");
                            io.flush();
                            return;
                        }
                    } else if (odd[u]) {    // fix u: u -> parent
                        if (ea[id] != u) flip[id] = true;
                        odd[u] = false;
                    } else {                // parent -> u
                        int p = par[u];
                        if (ea[id] != p) flip[id] = true;
                        odd[p] = !odd[p];
                    }
                }
            }
        }
        for (int i = 0; i < m; i++) {
            int x = flip[i] ? eb[i] : ea[i];
            int y = flip[i] ? ea[i] : eb[i];
            io.print(x); io.print(" "); io.println(y);
        }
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
        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate orientations | `O(2ᵐ)` | `O(m)` | hopeless |
| GF(2) Gaussian elim. | `O(n·m²/64)` | `O(n·m/8)` | 2.5 GB, MLE |
| DFS tree + parity fix | `O(n + m)` | `O(n + m)` | ~0.12 s, AC |

Measured at `n = 10⁵`, `m = 2·10⁵`: ~0.12 s locally, output-dominated.

---

## 7. Gotchas

- **`IMPOSSIBLE` is per component, not global.** Two disjoint triangles
  give an even `m = 6` and are still impossible; testing only
  `m % 2 == 0` is the most common wrong answer here.
- **Recursion stack-overflows** on a `10⁵`-node path. Use the explicit
  stack, or Fix A — `new Thread(null, Main::solve, "main", 1 << 26)`.
- **Claim each edge once, by undirected id.** Without the `used[id]`
  gate the parent edge is rediscovered from the child as a fake back
  edge and every parity comes out wrong.
- **`flip` compares against `ea[id]`, not the stack** — the printer
  only ever asks "does the arrow leave `ea[id]`?".
- **No `println` per edge with `+`**: one `StringBuilder`, one flush.
  A one-edge component is odd ⇒ `IMPOSSIBLE`; isolated nodes are fine.

---

## 8. Interview angle

- The probe is whether you find the **conservation argument** before
  writing code. "Outdegrees sum to the edge count" is a ten-second
  observation that hands you the impossibility test and, once you see
  it is tight, the confidence that a construction must exist.
- Expected follow-up: **"make every outdegree odd"**, or **"hit
  outdeg(v) ≡ r_v (mod 2) for a given r"**. Same algorithm, only the
  root check moves — to `Σ r_v ≡ |E(C)| (mod 2)`.
- Sharper follow-up: **"make indegree equal outdegree"**. Different
  problem — Eulerian circuits, feasibility flips to "every degree is
  even". Knowing they are *not* the same is the point.
- Transfers to **LC 2097 Valid Arrangement of Pairs** and **LC 1466
  Reorder Routes** — both orient edges under a degree rule in one pass.
