# 07. Company Queries II

> **CSES 1688** · [Task page](https://cses.fi/problemset/task/1688)
> **Difficulty** ★★★★☆ · **Pattern** Binary lifting for LCA
> **LeetCode cousin** Kth Ancestor of a Tree Node (LC 1483) — the same
> jump table, asked for an ancestor instead of a meeting point
> **Harness** FastIO required

---

## 1. The problem

A company has `n` employees numbered `1…n`. Employee `1` is the
general director; every other employee `i` has one direct boss `e_i`,
and the statement guarantees `e_i ≤ i − 1`, so the bosses form a tree
rooted at `1`. For each of `q` queries `(a, b)`, print the **lowest**
employee who is a boss of both. A node is a boss of itself.

**Input.** `n` and `q`; then `n − 1` integers `e_2 … e_n`; then `q`
lines of `a b`. **Output.** One line per query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| `e_i` | `1 ≤ e_i ≤ i − 1` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
5 3
1 1 3 3
4 5
2 5
1 4

Output
3
1
1
```

Bosses: `2→1`, `3→1`, `4→3`, `5→3`. Both `4` and `5` report to `3`.
`2` and `5` only meet at the director. And `1` is an ancestor of `4`,
so it is its own answer — the case a naive implementation gets wrong.

---

## 2. What is really being asked

**This is lowest common ancestor with the story stripped off.** "Boss
of both" is "ancestor of both"; "lowest such" is the LCA. Named, it is
a pure data-structure question: build once in near-linear time, then
answer `2·10⁵` queries in logarithmic time each.

**The enabling gift is `e_i ≤ i − 1`.** Every parent has a smaller
index than its child, so the input order is already a topological
order and `dep[i] = dep[e_i] + 1` fills in one forward `for` loop.
**There is no DFS in this solution at all** — which is why the
recursion-depth hazard that dominates the rest of this section (a path
of `2·10⁵` nodes overflowing the ~512 kB JVM stack) never fires here.
Problem 08 hands you undirected edges and takes the gift away.

**The technique is binary lifting.** Precompute, for every node `v`
and every power of two `2ᵏ`, the ancestor `2ᵏ` levels above `v`. Any
climb of `d` levels is then `d`'s binary expansion — at most 18 jumps.
The LCA falls out of two such climbs.

---

## 3. Brute force

**The honest first idea, said out loud.** Bring both nodes to the same
depth by walking `parent` one step at a time, then walk them up in
lockstep until the pointers collide. Obviously correct — state it
before improving it.

**Cost.** Time `O(n)` per query, space `O(n)`. The killer is a
path-shaped company, everyone reporting to the person hired before:

```
deepest node   = n − 1 = 199 999 levels down
per query      ≈ 2 × 10⁵ pointer steps
total          = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰
Java ≈ 10⁸/s   ⇒ ~400 s  ⇒ TLE (limit 1.00 s)
```

**Read it as:** one query on a chain costs as much as reading the whole
input, and there are as many queries as nodes, so the naive climb is
quadratic and loses by a factor of 400.

- `4 × 10¹⁰` is `n · q` at maximum; `00-Java-Toolkit.md` §5 caps
  `n = 2·10⁵` at `O(n log n)`

---

## 4. Optimal approach

Sample tree, with its jump table. The root is defined to be its own
parent, so over-jumping saturates and needs no bounds check:

```
  depth 0        ┌──(1)──┐
                 │       │
  depth 1       (2)     (3)──┐
                         │   │
  depth 2                (4) (5)
```

```
   v :   1   2   3   4   5
 up[0]:  1   1   1   3   3     (direct boss)
 up[1]:  1   1   1   1   1     (2 levels up, saturated at root)
```

**Read it as:** row `k` is row `k − 1` applied twice — jumping `2ᵏ`
levels is jumping `2ᵏ⁻¹` levels and then `2ᵏ⁻¹` again.

- `up[k][v] = up[k−1][ up[k−1][v] ]` — the whole construction
- `LOG = 18` because `2¹⁸ = 262 144 > 2·10⁵`, covering every depth gap

The query is two phases:

```
   a ●                 phase 1  lift the deeper node by
     │                          d = dep[a] − dep[b], spending
     ▼                          one jump per set bit of d
   a'●       ● b
      ╲     ╱          phase 2  from k = 17 down to 0, jump both
       ▼   ▼                    whenever up[k][a] != up[k][b]
         L                      answer = up[0][a]
```

**Read it as:** phase 1 equalises depth; phase 2 walks both pointers as
high as they can go *without* meeting, parking them on two distinct
children of the LCA, so one more single step lands on it.

**Steps.** (1) Set `up[0][i] = e_i`, `dep[i] = dep[e_i] + 1` in one
forward pass, and `up[0][1] = 1`. (2) For `k = 1…17` fill
`up[k][v] = up[k-1][up[k-1][v]]`. (3) Per query, swap so `a` is deeper
and lift it by the binary expansion of `dep[a] − dep[b]`; if `a == b`,
one is an ancestor — return it. (4) Otherwise descend `k` from `17` to
`0`, moving both pointers whenever their `2ᵏ` ancestors *differ*, and
return `up[0][a]`.

**Invariant of phase 2.** After every step `a ≠ b` and `LCA(a, b)` is
unchanged. Rejecting a jump when `up[k][a] == up[k][b]` keeps both
pointers strictly below the LCA; accepting every safe jump drives the
remaining gap down to exactly one level.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    // 2^18 = 262144 > 2*10^5, covers every depth gap
    static final int LOG = 18;
    static int[][] up;   // up[k][v]: ancestor 2^k levels above v
    static int[] dep;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        up = new int[LOG][n + 1];
        dep = new int[n + 1];
        up[0][1] = 1;            // root is its own parent
        for (int i = 2; i <= n; i++) {
            int p = io.nextInt();
            up[0][i] = p;
            dep[i] = dep[p] + 1; // p < i, so dep[p] is final
        }
        for (int k = 1; k < LOG; k++) {
            int[] lo = up[k - 1], hi = up[k];
            for (int v = 1; v <= n; v++) hi[v] = lo[lo[v]];
        }
        for (int i = 0; i < q; i++) {
            int a = io.nextInt(), b = io.nextInt();
            io.println(lca(a, b));
        }
        io.flush();              // MANDATORY
    }

    static int lca(int a, int b) {
        if (dep[a] < dep[b]) { int t = a; a = b; b = t; }
        int d = dep[a] - dep[b];
        for (int k = 0; d != 0; k++, d >>= 1) {
            if ((d & 1) == 1) a = up[k][a];
        }
        if (a == b) return a;    // one was an ancestor of the other
        for (int k = LOG - 1; k >= 0; k--) {
            if (up[k][a] == up[k][b]) continue;
            a = up[k][a];
            b = up[k][b];
        }
        return up[0][a];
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Naive parent climb | `O(n·q)` | `O(n)` | `4·10¹⁰` ops — TLE |
| Binary lifting | `O((n + q) log n)` | `O(n log n)` | `~7·10⁶` — AC |

Memory: `18 × 200 001` ints ≈ `14 MB` against a 512 MB limit — the
*shape* of that allocation matters more than its size (gotcha 2).

---

## 7. Gotchas

- **Make the root its own parent, not `0`.** `up[0][1] = 1` lets an
  overshooting jump saturate instead of walking into a zero slot, and
  every bounds check in `lca` disappears.
- **`up[LOG][n+1]`, not `up[n+1][LOG]`.** The build's inner loop scans
  `v`, so keeping `v` last gives one contiguous `int[]` per level and a
  cache-friendly sweep. The transposed layout allocates `2·10⁵` tiny
  arrays and is measurably slower.
- **No DFS here, on purpose.** Do not write a recursive `dfs(1)` out of
  habit: a chain-shaped company is `2·10⁵` frames deep and the default
  ~512 kB JVM stack dies at roughly `10⁴`. Problem 08 removes this
  shortcut, and there you *must* use an explicit stack or a `1 << 26`
  stack thread.
- **`a == b` must be checked after phase 1.** If `b` is an ancestor of
  `a`, the lift lands `a` exactly on `b`; phase 2 then finds no
  differing jump and returns `up[0][a]` — one level too high. The
  sample's third query `(1, 4)` is precisely this case.
- **`println` in a loop is the classic Java TLE** — `2·10⁵` flushed
  writes versus one `StringBuilder` (toolkit trap 2).

---

## 8. Interview angle

- **The probe is "why powers of two?"** Any climb of `d` levels is
  `d`'s binary expansion, so `log n` rows answer every climb. Say
  "sparse table over the parent function" and you have named it.
- **The standard follow-up is the k-th ancestor query** (CSES 1687, LC
  1483) — the same table, and it is phase 1 on its own.
- **The harder follow-up is Euler tour + sparse table**: `O(1)` per
  LCA after `O(n log n)` preprocessing, by turning LCA into a
  range-minimum over the tour. Name it as the constant-factor win.
- **Transfers to:** LC 1483 (Kth Ancestor), LC 236 (LCA of a Binary
  Tree — the `O(n)` one-query version), and any "jump `k` steps in a
  functional graph" problem: the same table over a successor function
  that is not a tree.
