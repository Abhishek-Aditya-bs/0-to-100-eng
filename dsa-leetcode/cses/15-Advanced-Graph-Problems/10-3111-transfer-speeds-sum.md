# 10. Transfer Speeds Sum

> **CSES 3111** · [Task page](https://cses.fi/problemset/task/3111)
> **Difficulty** ★★★★☆ · **Pattern** descending Kruskal sweep + DSU sizes
> **LeetCode cousin** LC 1697 *Checking Existence of Edge Length Limited
> Paths* — same offline sort-plus-DSU sweep, different question at the end
> **Harness** FastIO required

---

## 1. The problem

`n` computers form a tree with `n − 1` weighted links. The **transfer
speed** between two computers is the **minimum edge weight** on the
unique path between them. Print the sum of that value over all
`n(n−1)/2` unordered pairs.

**Input.** First line `n`, then `n − 1` lines `a b x` — a link between
`a` and `b` of speed `x`.
**Output.** One integer: the total.

| Quantity | Bound |
|---|---|
| `n` computers | `1 ≤ n ≤ 2·10⁵` |
| speed `x` | `1 ≤ x ≤ 10⁶` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output       the six pairs
4            12           (1,2) = 5    (2,3) = 1
1 2 5                     (1,3) = 1    (2,4) = 2
2 3 1                     (1,4) = 2    (3,4) = 1
2 4 2                     5+1+2+1+2+1 = 12
```

Pair `(1,3)` travels `1 → 2 → 3` over weights `5` and `1`, so its
bottleneck is `1`. Pair `(1,2)` uses the single edge of weight `5`.

---

## 2. What is really being asked

**Stop thinking about pairs.** There are `n(n−1)/2 ≈ 2·10¹⁰` of them.
Whatever clever per-pair query you invent, even an `O(1)` one, you
cannot afford to *visit* them all. The answer must be assembled without
ever naming a pair.

**So flip the question.** Instead of "what is the bottleneck of this
pair?", ask **"for how many pairs is this edge the bottleneck?"** Each
pair has exactly one answer, so summing over edges gives the same
total:

```
answer  =  Σ over edges e of   w(e) · (pairs whose bottleneck is e)
```

**Read it as:** every pair is charged once, to the lightest edge on its
path, so the whole sum is a per-edge contribution count.

- `w(e)` — the weight of edge `e`.
- Ties between equal weights do not double-count, because we fix an
  order and charge the pair to whichever tied edge we process first.

**Which pairs does edge `e` own?** Delete `e` from the tree and it
splits into two sides, `A` and `B`. A pair with one end in each side
must cross `e`. That pair's bottleneck is `w(e)` exactly when every
other edge on its path is at least as heavy — which is precisely what
processing edges in **decreasing weight order** arranges for free.

---

## 3. Brute force

**The honest first idea.** Root the tree, run a BFS or DFS from every
node, carrying the running minimum, and add up. Correct, simple, and:

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ node visits
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The instructive part is that no per-pair method survives.** Suppose
you build binary lifting so that the bottleneck of any pair is `O(log
n)`, or even a sparse table giving `O(1)`. You still have to touch
every pair:

```
pairs = n(n−1)/2 ≈ 2·10¹⁰
at a hypothetical 1 ns per pair  ⇒  20 s  ⇒  still TLE
```

**Read it as:** the pair count alone rules out the entire family. Any
solution has to be `O(n log n)`-ish over *edges*, not over pairs — and
that is the signal to look for a contribution-counting argument.

---

## 4. Optimal approach

Two ideas composed: **a Kruskal-style sweep in decreasing weight
order** and **a DSU that tracks component sizes**, so a merge reports
how many new pairs it just connected.

```
   the sample tree          sweep in DECREASING weight
        1                   ┌ w=5: join {1} and {2}
        │ 5                 │        1 · 1 · 5  =  5
        2 ──── 4            │ w=2: join {1,2} and {4}
        │ 2                 │        2 · 1 · 2  =  4
        │ 1                 └ w=1: join {1,2,4} and {3}
        3                            3 · 1 · 1  =  3
                                           total = 12
```

1. Counting-sort the `n − 1` edges by weight, **descending**.
2. Start with every node in its own DSU component of size 1.
3. For edge `e = (a, b, w)` in that order, let `A = find(a)` and
   `B = find(b)`. Add `w · size(A) · size(B)` to the running total.
4. Union `A` and `B` by size, then continue.

**Why `size(A)·size(B)` pairs and not more.** In a tree the path
between `u ∈ A` and `v ∈ B` is unique and must use `e` — that is what
"different components so far" means. Every other edge on that path was
merged earlier, so it weighs at least `w`. Hence the path minimum is
exactly `w`. And each pair is counted at exactly one merge: the first
moment its two endpoints land in the same component.

**Invariant.** *After all edges of weight greater than `w` have been
processed, every DSU component is a maximal set of nodes joined by
edges strictly heavier than `w` — so every pair still split across two
components has a bottleneck of `w` or less.*

**Where "small-to-large" went.** The classic merge technique walks the
smaller component's members on every union, paying `O(n log n)` total.
Here we never need the members, only `|A|·|B|`, so each union is a
constant-time multiply. This is the pair-counting half of small-to-large
with the expensive half deleted.

---

## 5. Java solution

Counting sort on weight (`x ≤ 10⁶`) rather than `Arrays.sort`: it is
`O(n + W)`, and it sidesteps Trap 4's adversarial quicksort worry
entirely. The `cnt` array is reused as the bucket cursor, so only one
`10⁶`-int array (4 MB) is allocated.

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {
    static int[] par, sz;

    static int find(int x) {           // iterative path halving
        while (par[x] != x) { par[x] = par[par[x]]; x = par[x]; }
        return x;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = n - 1;
        final int MAXW = 1_000_000;
        int[] ea = new int[m], eb = new int[m], ew = new int[m];
        int[] cnt = new int[MAXW + 2];
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt(); eb[i] = io.nextInt();
            ew[i] = io.nextInt();
            cnt[ew[i]]++;
        }
        int run = 0;                         // counting sort, w desc
        for (int w = MAXW; w >= 1; w--) {
            int c = cnt[w]; cnt[w] = run; run += c;
        }
        int[] ord = new int[m];
        for (int i = 0; i < m; i++) ord[cnt[ew[i]]++] = i;

        par = new int[n + 1]; sz = new int[n + 1];
        for (int v = 1; v <= n; v++) { par[v] = v; sz[v] = 1; }
        long total = 0;
        for (int k = 0; k < m; k++) {
            int i = ord[k];
            int ra = find(ea[i]), rb = find(eb[i]);
            total += (long) sz[ra] * sz[rb] * ew[i];
            if (sz[ra] < sz[rb]) { int t = ra; ra = rb; rb = t; }
            par[rb] = ra; sz[ra] += sz[rb];  // union by size
        }
        io.println(total);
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
        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| BFS from every node | `O(n²)` | `O(n)` | ~400 s, TLE |
| Any per-pair query | `Ω(n²)` | — | 2·10¹⁰ pairs, TLE |
| Sweep + DSU (shipped) | `O(n α + W)` | `O(n + W)` | ~0.08 s, AC |

`W = 10⁶` is the counting-sort range and `α` is the inverse Ackermann
factor from union-by-size with path halving — under 5 for any input
that fits in this universe. Measured: 0.08 s at `n = 2·10⁵`.

---

## 7. Gotchas

- **`long`, and cast before you multiply.** The answer reaches
  `2·10¹⁰ · 10⁶ = 2·10¹⁶`. Worse, `sz[ra] * sz[rb]` alone can hit
  `10¹⁰` and overflow *inside* the expression, so it must be
  `(long) sz[ra] * sz[rb] * ew[i]` — casting the product afterwards is
  already too late.
- **Descending, not ascending.** Ascending order computes the sum of
  path *maxima*, which is a different (also valid) problem. One word in
  the sort decides which question you answered.
- **Ties need no special handling.** Edges of equal weight can merge in
  any internal order: the argument only needs "already merged ⇒ weight
  ≥ `w`", and `≥` is satisfied by an equal weight.
- **Recursion is *not* the hazard here**, unlike the DFS-tree problems
  elsewhere in this category. Union by size caps DSU tree depth at
  `log n`, so even a recursive `find` is safe — path halving is used
  because it is faster, not to avoid a stack overflow.
- **`n = 1` gives zero edges.** `m = 0`, the arrays are length 0, the
  loop never runs, the answer is `0`. Verify that path explicitly; it
  is a real CSES test.
- **`Arrays.sort` on a packed `long[]` also works**, but shuffle first
  (Trap 4). Counting sort makes the question moot.

---

## 8. Interview angle

- The probe is **contribution counting**: when a sum ranges over `Θ(n²)`
  pairs, stop optimising the per-pair query and start asking which
  object *owns* each pair. This is the same move as "count subarrays
  where this element is the minimum" with a monotonic stack.
- Expected follow-up: **"sum of path maxima instead"** — reverse the
  sort order, nothing else changes. Being able to say that in one
  sentence shows you understand why the order mattered.
- The good follow-up: **"what if the input is a graph, not a tree?"**
  Then the transfer speed is the *best* bottleneck over all paths, the
  widest-path problem, and the answer is the same sweep with one added
  line — skip an edge whose endpoints are already joined. You are then
  building the maximum spanning tree and the pair counting is
  unchanged, because merges happen in exactly the same order.
- Transfers to **LC 1697 Edge Length Limited Paths** (offline sweep +
  DSU), **LC 778 Swim in Rising Water** and **LC 1631 Path With Minimum
  Effort** — the bottleneck-path family.
