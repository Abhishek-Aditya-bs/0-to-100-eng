# 11. Path Queries

> **CSES 1138** · [Task page](https://cses.fi/problemset/task/1138)
> **Difficulty** ★★★★☆ · **Pattern** Euler tour, range-add BIT
> **LeetCode cousin** Range Sum Query - Mutable (LC 307) — the same
> Fenwick tree with its read and write roles swapped
> **Harness** FastIO required

---

## 1. The problem

A rooted tree of `n` nodes, root `1`, each node carrying a value.
Process `q` queries of two kinds: `1 s x` changes node `s`'s value to
`x`; `2 s` asks for the sum of the values on the path from the root
down to `s`, endpoints included.

**Input.** Line 1: `n` and `q`. Line 2: `n` values `v_1 … v_n`. Then
`n − 1` edge lines `a b`. Then `q` query lines, `1 s x` or `2 s`.
**Output.** One line per type-2 query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `a`, `b`, `s` | `1 ≤ a, b, s ≤ n` |
| `v_i`, `x` | `1 ≤ v_i, x ≤ 10⁹` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 3
4 2 5 2 1
1 2
1 3
3 4
3 5
2 4
1 3 2
2 4

Output
11
8
```

The root path to `4` is `1 → 3 → 4`, so `4 + 5 + 2 = 11`. Node `3` is
then set to `2`, and the same path gives `4 + 2 + 2 = 8`.

---

## 2. What is really being asked

**This is problem 10 with the arrows reversed, and that is the whole
insight.** There, one node was updated and a subtree was read. Here,
one node is updated and a *root path* is read. The naive move is to
write a different algorithm; the right move is to notice that a
Fenwick tree runs equally well backwards.

**Turn the question inside out.** Instead of "which nodes lie on the
root path to `s`", ask **"which nodes have `s` in their subtree"** —
the same set from the other end. `u` is an ancestor of `s` exactly
when `tin[u] ≤ tin[s] ≤ tout[u]`. So `u`'s value should be live across
`[tin[u], tout[u]]`, and the answer for `s` is whatever is live at the
single position `tin[s]`: range-update, point-query, the standard
difference-array flip of a BIT — on the Euler tour problem 10 built.

---

## 3. Brute force

**The honest first idea.** Store `par[]` and `val[]`. `1 s x` is one
array write; `2 s` walks `s → par[s] → … → 1`, adding as it goes.

**Cost.** Time `O(depth)` per query — `O(n)` worst case — space
`O(n)`. The killer: a path-shaped tree, every query on its deepest
node.

```
depth of deepest node = n = 2 × 10⁵
type-2 queries        = q = 2 × 10⁵
total                 = 4 × 10¹⁰ additions
Java ≈ 10⁸/s          ⇒ ~400 s  ⇒ TLE (limit 1.00 s)
```

**Read it as:** the root path can be as long as the tree, so walking
it per query is quadratic and misses by 400×. It is *not* a
`StackOverflowError` risk — that walk is a loop. The recursion hazard
in this problem lives in the Euler tour, not here.

- On a balanced tree this is `O(q log n)` and passes. CSES does not
  promise balance, and neither will an interviewer.

---

## 4. Optimal approach

Flatten with the same DFS entry stamps as problem 10 (sample tree,
visiting `3` before `2`):

```
 position :  1    2    3    4    5   (6)
 node     : (1)  (3)  (5)  (4)  (2)
             ├───────────────────┤      node 1: [1,5]
                  ├─────────┤           node 3: [2,4]
                       │                node 5: [3,3]
                            │           node 4: [4,4]
                                 │      node 2: [5,5]
                            ↑
                    a probe at tin[4] = 4 cuts the bars
                    of 1, 3 and 4 — node 4 and exactly
                    its ancestors
```

**Read it as:** each node's value is painted over its own subtree
interval, so a vertical probe at one position cuts exactly the
intervals of that position's ancestors — the root path read off by
geometry instead of by walking.

- `[tin[u], tout[u]]` — the block of positions owned by `u`'s subtree
- `(6)` — the guard position `n + 1`: the root's interval ends at `n`,
  so its closing marker lands one past the array

```
set  u to x :  d = x − val[u]
               add(tin[u],  +d)
               add(tout[u] + 1, −d)
               val[u] = x
query at s  :  prefix(tin[s])
```

**Read it as:** paint an interval by bumping a difference array at its
start and un-bumping just past its end; the BIT then answers "what is
painted here" as an ordinary prefix sum.

- `d` — the *delta*, because a BIT adds to a slot but never overwrites
  one; `val[]` is the mirror that makes the delta computable

The two problems are one structure used two ways:

| Problem | BIT stores | Update | Query |
|---|---|---|---|
| 10 — subtree | raw values | point add | range sum |
| 11 — path | differences | range add | point sum |

**Steps.** CSR adjacency out of `int[]`s; **iterative DFS with an
edge-pointer stack** for `tin`/`tout`; seed a difference array of
length `n + 1` with `+v_u` at `tin[u]` and `−v_u` at `tout[u] + 1`,
build the BIT over it in `O(n)`; answer each query in `O(log n)`.

**Why an explicit stack again.** The flattening must be depth-first —
BFS interleaves siblings and destroys interval containment — and a
recursive DFS on a `2·10⁵`-node path nests `2·10⁵` frames against a
default ~512 kB JVM stack that dies near `10⁴`. Two `int[]`s, `stk[]`
for nodes and `it[]` for each node's current edge, hold exactly what
the JVM frame held. The one-line alternative is
`new Thread(null, Main::solve, "s", 1 << 26).start()` (toolkit §4.3,
fix A); this file uses the explicit stack, fix B.

**Invariant.** After any updates, the BIT's prefix sum at position `p`
is the sum of `val[u]` over every `u` whose interval covers `p` —
which for `p = tin[s]` is exactly the root path to `s`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int sz;               // BIT length = n + 1 (guard slot)
    static long[] bit;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] val = new int[n + 1];
        for (int i = 1; i <= n; i++) val[i] = io.nextInt();
        int ec = Math.max(2 * (n - 1), 1);
        int[] head = new int[n + 1];
        int[] nxt = new int[ec], to = new int[ec];
        Arrays.fill(head, -1);
        for (int i = 0, e = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[e] = b; nxt[e] = head[a]; head[a] = e++;
            to[e] = a; nxt[e] = head[b]; head[b] = e++;
        }
        int[] tin = new int[n + 1], tout = new int[n + 1];
        int[] par = new int[n + 1];
        int[] it = new int[n + 1];   // edge cursor per node
        int[] stk = new int[n + 1];  // explicit DFS stack
        int timer = 0, top = 0;
        stk[top++] = 1;
        par[1] = 0;
        tin[1] = ++timer;
        it[1] = head[1];
        while (top > 0) {            // iterative DFS, no recursion
            int u = stk[top - 1];
            int e = it[u];
            if (e == -1) { tout[u] = timer; top--; continue; }
            it[u] = nxt[e];
            int v = to[e];
            if (v == par[u]) continue;
            par[v] = u;
            tin[v] = ++timer;
            it[v] = head[v];
            stk[top++] = v;
        }
        sz = n + 1;                  // tout[1] + 1 can be n + 1
        bit = new long[sz + 1];
        for (int u = 1; u <= n; u++) {
            bit[tin[u]] += val[u];
            bit[tout[u] + 1] -= val[u];
        }
        for (int i = 1; i <= sz; i++) {   // O(n) in-place build
            int j = i + (i & -i);
            if (j <= sz) bit[j] += bit[i];
        }
        for (int i = 0; i < q; i++) {
            if (io.nextInt() == 1) {
                int s = io.nextInt(), x = io.nextInt();
                long d = (long) x - val[s];
                add(tin[s], d);
                add(tout[s] + 1, -d);
                val[s] = x;
            } else {
                int s = io.nextInt();
                io.println(sum(tin[s]));
            }
        }
        io.flush();                  // MANDATORY
    }

    static void add(int i, long v) {
        for (; i <= sz; i += i & -i) bit[i] += v;
    }

    static long sum(int i) {
        long s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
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

        void println(long x) { sb.append(x).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Walk to the root | `O(n·q)` | `O(n)` | `4·10¹⁰` — TLE |
| Euler tour + diff BIT | `O((n+q) log n)` | `O(n)` | `~7·10⁶` — AC |

Two BIT calls per update, one per query — the mirror of problem 10,
with the constant moved from the read side to the write side.

---

## 7. Gotchas

- **Size the BIT `n + 1`, not `n`.** The root's interval is `[1, n]`,
  so its closing marker sits at `n + 1`. A BIT of length `n` silently
  drops that write (`add` guards on `i <= sz`) and every answer still
  looks right, because a Fenwick write at `n + 1` can only affect
  prefixes past `n`. Allocate the guard anyway; it costs 8 bytes.
- **`long` on every sum and on the delta.** `2·10⁵` values of `10⁹`
  reach `2·10¹⁴` (toolkit trap 3). `(long) x - val[s]` needs the cast
  or the subtraction happens in `int` and is widened afterwards.
- **Update writes twice, query reads once** — the mirror of problem
  10. Dropping `add(tout[s] + 1, -d)` leaks the delta into every node
  numbered after `s`'s subtree, which the 5-node sample will not catch
  because there the leak lands past the query position.
- **Recursion is the hazard, but it is in the DFS, not the query.**
  Walking root-ward is a loop and is stack-safe; flattening is not.
  Use the `stk[]`/`it[]` DFS above, or a `1 << 26` stack thread.
- **Advance `it[u]` before the parent check**, or the cursor parks on
  the parent edge and the `while` loop spins forever.
- **This is not heavy-light decomposition, and must not be.** HLD
  answers *arbitrary* path sums; here one endpoint is always the root,
  and that is what collapses the problem to one prefix query.

---

## 8. Interview angle

- **The probe is whether you see the duality.** "Subtree query is
  point-update plus range-read; path query is range-update plus
  point-read — same Euler array, same BIT, transposed."
- **The follow-up is the arbitrary path sum `a → b`:**
  `f(a) + f(b) − 2·f(L) + val[L]`, where `f` is this root-path query
  and `L = lca(a, b)`. It is the inclusion-exclusion of problem 08,
  with `val[L]` added back because subtracting twice removes `L`
  outright. That composition of files 08 and 11 is the real question.
- **The next follow-up is subtree *and* path updates together**, where
  a BIT stops being enough and heavy-light decomposition (problem 12)
  or a link-cut tree is the honest answer. Name them; do not attempt
  them on a whiteboard.
- **Transfers to:** LC 307, LC 370 (Range Addition — the same
  difference-array flip on a line), and LC 2322, which needs the
  `tin`/`tout` ancestor test this file is built on.
