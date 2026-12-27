# 10. Subtree Queries

> **CSES 1137** · [Task page](https://cses.fi/problemset/task/1137)
> **Difficulty** ★★★☆☆ · **Pattern** Euler tour flatten plus Fenwick
> **LeetCode cousin** Range Sum Query - Mutable (LC 307) — the exact
> data structure, once the tree has been flattened to an array
> **Harness** FastIO required

---

## 1. The problem

A rooted tree of `n` nodes, root `1`, each node carrying a value.
Process `q` queries of two kinds: `1 s x` changes node `s`'s value to
`x`; `2 s` asks for the sum of all values in the subtree of `s`
(including `s` itself).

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
2 3
1 5 3
2 3

Output
8
10
```

Subtree of `3` is `{3, 4, 5}` with values `5 + 2 + 1 = 8`. Then node
`5` is set to `3`, so the same subtree sums to `5 + 2 + 3 = 10`.

---

## 2. What is really being asked

**A subtree is a contiguous range, if you number the nodes right.**
That single sentence is the whole problem. Number the nodes by the
order a depth-first search *enters* them, and every subtree occupies an
unbroken block of consecutive numbers — because DFS cannot leave a
subtree and come back to it.

**So the tree evaporates.** After the numbering, you are holding an
array of `n` numbers with point updates and range-sum queries. That is
a Fenwick tree (BIT), and it is the same object you would reach for on
LC 307. The tree was scaffolding for building the array, nothing more.

**The technique has a name: Euler tour flattening**, and the two
numbers per node are `tin[u]` (entry time) and `tout[u]` (the largest
entry time inside `u`'s subtree). The subtree of `u` is exactly the
position range `[tin[u], tout[u]]`, whose length is the subtree size.

---

## 3. Brute force

**The honest first idea.** Keep an adjacency list and a `val[]`. A
type-1 query writes one array slot in `O(1)`. A type-2 query walks the
whole subtree of `s` and adds up what it finds.

**Cost.** Time `O(n)` per type-2 query, space `O(n)`. The killer is
`q` queries all asking about the root of a path-shaped tree:

```
subtree of the root = n = 2 × 10⁵ nodes
type-2 queries      = q = 2 × 10⁵
total               = 4 × 10¹⁰ additions
Java ≈ 10⁸/s        ⇒ ~400 s  ⇒ TLE (limit 1.00 s)
```

**Read it as:** each query re-walks the same nodes, so the cost is
`n·q`. Worse, the natural way to write that walk is a recursive DFS,
which on a `2·10⁵`-node path also blows the JVM stack long before it
times out — two separate failures from one idea.

- Making the walk iterative fixes the crash but not the `4·10¹⁰`.

---

## 4. Optimal approach

Run one DFS from the root and stamp entry times. Using the sample
tree, visiting `3` before `2`:

```
    tree                 tin  tout      Euler array by position
     (1)                  1    5        ┌───┬───┬───┬───┬───┐
     ╱ ╲                                │ 1 │ 3 │ 5 │ 4 │ 2 │ node
   (2) (3)          2 →   5    5        └───┴───┴───┴───┴───┘
       ╱ ╲          3 →   2    4          1   2   3   4   5   position
     (4) (5)        4 →   4    4              └───────┘
                    5 →   3    3              subtree(3) = [2,4]
```

**Read it as:** DFS enters `1`, dives all the way through `3`'s branch
before it ever backs out to `2`, so every descendant of `3` lands on a
position between `tin[3]` and `tout[3]` and nothing else does.

- `tin[u]` — the position stamped when DFS first reaches `u`
- `tout[u]` — the last position stamped before DFS leaves `u`, i.e.
  `tin[u] + size(u) − 1`

```
subtreeSum(u) = prefix(tout[u]) − prefix(tin[u] − 1)
setValue(s,x) : bit.add(tin[s], x − val[s]);  val[s] = x
```

**Read it as:** a subtree sum is one range sum over the flattened
array, and an assignment becomes a Fenwick point-add of the *delta*,
because a BIT can add to a slot but cannot overwrite it.

- `prefix(i)` — the BIT's sum of positions `1…i`, `O(log n)`
- `val[s]` — a plain mirror array of the current values, needed only
  to compute `x − val[s]`

**Steps.**

1. Build a CSR-style adjacency out of `int[]`s (`head`, `nxt`, `to`).
2. **Iterative DFS with an edge-pointer stack** to fill `tin`/`tout`.
3. Scatter the initial values into a `long[]` at their `tin` positions
   and build the BIT in `O(n)` in place.
4. Answer each query in `O(log n)`.

**Why an iterative DFS, and why DFS at all.** BFS order will not work
— siblings interleave and a subtree stops being contiguous, so the
flattening *must* be depth-first. And the recursion must be manual: a
path-shaped tree of `2·10⁵` nodes is `2·10⁵` frames deep, while the
default ~512 kB JVM stack overflows at roughly `10⁴`. The stack here
is two `int[]`s — `stk[]` for the nodes and `it[]` for "which edge of
this node am I on" — which is exactly what the JVM frame was storing.
The alternative rescue, `new Thread(null, Main::solve, "s", 1 << 26)`,
works too; this file uses the explicit stack (toolkit §4.3, fix B).

**Invariant.** When a node is popped, every position in
`[tin[u], tout[u]]` has been stamped and belongs to `u`'s subtree.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int n;
    static long[] bit;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int q = io.nextInt();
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
        bit = new long[n + 1];
        for (int u = 1; u <= n; u++) bit[tin[u]] = val[u];
        for (int i = 1; i <= n; i++) {    // O(n) in-place build
            int j = i + (i & -i);
            if (j <= n) bit[j] += bit[i];
        }
        for (int i = 0; i < q; i++) {
            if (io.nextInt() == 1) {
                int s = io.nextInt(), x = io.nextInt();
                add(tin[s], (long) x - val[s]);   // delta, not x
                val[s] = x;
            } else {
                int s = io.nextInt();
                io.println(sum(tout[s]) - sum(tin[s] - 1));
            }
        }
        io.flush();                  // MANDATORY
    }

    static void add(int i, long v) {
        for (; i <= n; i += i & -i) bit[i] += v;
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
| Walk subtree per query | `O(n·q)` | `O(n)` | `4·10¹⁰` — TLE |
| Euler tour + BIT | `O((n+q) log n)` | `O(n)` | `~7·10⁶` — AC |

Space is genuinely `O(n)`: no `log n` factor, unlike the binary-lifting
files 07–09. A `long[]` BIT of `2·10⁵` slots is 1.6 MB.

---

## 7. Gotchas

- **`long` everywhere on the sums.** `2·10⁵` values of `10⁹` reach
  `2·10¹⁴`, about `10⁵` times past `int` (toolkit trap 3). The BIT
  array, the return of `sum`, and the delta cast in
  `(long) x - val[s]` all have to be `long`; leaving the cast off
  computes an `int` difference first and is a real bug when values sit
  near `10⁹`.
- **A BIT adds, it does not assign.** `1 s x` is *set*, so you must
  push `x − val[s]` and then update your mirror `val[s] = x`. Pushing
  `x` is the single most common wrong answer here.
- **DFS, not BFS.** BFS numbering interleaves siblings, so a subtree
  stops being one range. Only the depth-first entry order has the
  contiguity property the whole solution rests on.
- **Iterative DFS or a big-stack thread — pick one and say so.** A
  recursive DFS dies with `StackOverflowError` on a path-shaped tree
  of `2·10⁵` nodes. This file uses an explicit `stk[]` plus an `it[]`
  edge cursor, which is the JVM frame written out by hand.
- **Advance `it[u]` before the parent check.** Writing
  `it[u] = nxt[e]` after `if (v == par[u]) continue;` leaves the
  cursor parked on the parent edge and spins forever.
- **`tout[u] = timer`, not `timer + 1` or `tin[u] + size`.** Stamping
  it at pop time, with the timer *not* incremented, makes
  `[tin[u], tout[u]]` inclusive on both ends — which is what the two
  prefix calls assume. A leaf gets `tin == tout`.

---

## 8. Interview angle

- **The probe is "can you make a tree look like an array?"** Saying
  "Euler tour, `tin`/`tout`, then this is LC 307" in the first minute
  is the entire signal. The BIT is the easy half.
- **The natural follow-up is subtree max or min instead of sum.** A
  BIT cannot do it under point *assignment* (it has no inverse for
  max), so you switch to a segment tree over the same flattened array
  — a good chance to show you know why the cheaper structure fails.
- **The next follow-up is "add x to every node in the subtree".** That
  flips the roles: range update, point query. It is the same Euler
  array with the BIT read backwards — which is exactly problem 11.
- **Transfers to:** LC 307 (Range Sum Query - Mutable), LC 2322
  (Minimum Score After Removals on a Tree, which needs `tin`/`tout`
  ancestor tests), and any "is `u` an ancestor of `v`" question —
  `tin[u] ≤ tin[v] ≤ tout[u]`, in `O(1)`.
