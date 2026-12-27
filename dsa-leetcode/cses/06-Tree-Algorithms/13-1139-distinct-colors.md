# 13. Distinct Colors

> **CSES 1139** · [Task page](https://cses.fi/problemset/task/1139)
> **Difficulty** ★★★★☆ · **Pattern** Euler tour + offline distinct-BIT
> **LeetCode cousin** Number of Nodes in the Sub-Tree With the Same
> Label (LC 1519)
> **Harness** FastIO required

## 1. The problem

A rooted tree of `n` nodes, root = node 1, every node painted one
colour. For **every** node report how many *distinct* colours appear in
its subtree (the node itself included).

**Input.** `n`; then `c₁ … cₙ`; then `n-1` edge lines `a b`.
**Output.** `n` integers — the answer for nodes `1, 2, …, n`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| node ids `a, b` | `1 ≤ a, b ≤ n` |
| colours `cᵢ` | `1 ≤ cᵢ ≤ 10⁹` |
| Time / memory | 1.00 s / 512 MB |

```
Input:              Output:
5                   3 1 2 1 1
2 3 2 2 1
1 2
1 3
3 4
3 5
```

Node 1's subtree holds colours `{2, 3, 2, 2, 1}` — three distinct.
Node 3's holds `{2, 2, 1}` — two. Every leaf answers `1`.

## 2. What is really being asked

**Strip the tree away and this is "count distinct values in a range".**
A subtree is not a range — until you flatten the tree with a DFS. In
preorder, every subtree occupies one contiguous block, so `n` subtree
questions become `n` range questions on one array.

**Then use the classic offline trick.** Distinct-in-range has a famous
`O((n+q) log n)` offline solution: sweep the right endpoint, and keep a
BIT holding a single `1` at the **last** occurrence so far of each
value. A prefix sum then counts distinct values directly.

**The queries come pre-sorted for free.** The offline sweep needs
queries ordered by right endpoint — and `tout[u] = tin[u] + sz[u] - 1`
already orders them that way. No sorting step exists.

## 3. Brute force

For each node, run a fresh DFS over its subtree and drop every colour
into a `HashSet`. The set size is the answer. Honest, obvious, three
minutes to write.

**Cost.** Time `O(n²)` in the worst case, space `O(n)`.

```
path graph 1-2-…-n: subtree sizes are n, n-1, …, 1
Σ sizes = n(n+1)/2 = 2·10⁵ × 2·10⁵ / 2 = 2 × 10¹⁰ visits
Java with HashSet does ~10⁷ ops/s  ⇒  ~2000 s  ⇒  TLE
```

**The famous alternative is small-to-large merging.** Give every node a
set, merge each child's set into the parent's, and always iterate the
*smaller* set. Each element moves `O(log n)` times, so it is
`O(n log n)` set operations — correct, but in Java those are
`HashSet<Integer>` operations with boxing on every one, which the
toolkit's trap 6 warns is a 10× tax. It passes; the BIT is safer.

## 4. Optimal approach

**Step one: flatten.** An iterative preorder DFS numbers the nodes so
that the subtree of `u` is exactly positions `[tin[u], tout[u]]`.

```
        1 (2)          preorder from an explicit stack
       ╱ ╲             (children pushed, last pushed pops first)
   (3) 2   3 (2)
          ╱ ╲          pos     0    1    2    3    4
      (2) 4   5 (1)          ┌────┬────┬────┬────┬────┐
                      node   │ 1  │ 3  │ 5  │ 4  │ 2  │
                             ├────┼────┼────┼────┼────┤
                      colour │ 2  │ 2  │ 1  │ 2  │ 3  │
                             └────┴────┴────┴────┴────┘

  subtree(1) = [0..4]   subtree(3) = [1..3]   subtree(2) = [4..4]
```

**Read it as:** `tin[u]` is `u`'s own slot and `tout[u]` is
`tin[u] + sz[u] - 1`, the last slot of its subtree.

- `tin[u]` — position of `u` in the flattened array
- `tout[u]` — last position belonging to `u`'s subtree
- `sz[u]` — number of nodes in `u`'s subtree

**Step two: sweep with a BIT.** Move `i` left to right. Keep a `1` in
the BIT at the most recent position of each colour and nothing
anywhere else. When `i` arrives, clear the colour's previous mark and
mark `i`. Any node whose `tout` equals `i` can now be answered by one
range sum.

```
  i  colour  action                      marks after
  -  ------  --------------------------  -----------
  0    2     new     → +1 at 0           1 . . . .
  1    2     was 0   → -1 at 0, +1 at 1  . 1 . . .
  2    1     new     → +1 at 2           . 1 1 . .
  3    2     was 1   → -1 at 1, +1 at 3  . . 1 1 .
             tout = 3 for nodes 3 and 4
               node 3 → sum[1..3] = 2    node 4 → sum[3..3] = 1
  4    3     new     → +1 at 4           . . 1 1 1
             tout = 4 for nodes 1 and 2
               node 1 → sum[0..4] = 3    node 2 → sum[4..4] = 1
```

**Invariant.** After position `i` is processed, the BIT contains
exactly one `1` per colour seen so far, placed at that colour's last
occurrence `≤ i`. Therefore `sum[l..i]` equals the number of distinct
colours in the window `[l, i]` — no over-counting is possible, because
a colour has only one live mark.

**Two nodes can share a `tout`.** A node and the deepest-rightmost
descendant of its subtree both end at the same position, so bucket the
queries in an intrusive linked list (`qh[]` head, `qn[]` next) instead
of an array of one.

**Recursion depth.** The DFS is an explicit `int[] stk`, not a
recursive call. A path-shaped tree with `n = 2·10⁵` would overflow the
JVM's ~512 kB default stack (toolkit trap 5); no `1 << 26` stack thread
is needed because nothing recurses.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int n;
    static int[] bit;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        int[] col = new int[n + 1], srt = new int[n];
        for (int i = 1; i <= n; i++) {
            col[i] = io.nextInt();
            srt[i - 1] = col[i];
        }
        shuffle(srt);                         // toolkit trap 4
        Arrays.sort(srt);
        int k = 0;                            // dedupe in place
        for (int i = 0; i < n; i++)
            if (i == 0 || srt[i] != srt[i - 1]) srt[k++] = srt[i];

        int m = Math.max(n - 1, 1);           // CSR adjacency
        int[] ea = new int[m], eb = new int[m], st = new int[n + 2];
        for (int i = 0; i < n - 1; i++) {
            int a = io.nextInt(), b = io.nextInt();
            ea[i] = a; eb[i] = b; st[a + 1]++; st[b + 1]++;
        }
        for (int i = 1; i <= n; i++) st[i + 1] += st[i];
        int[] adj = new int[2 * m], fp = new int[n + 2];
        System.arraycopy(st, 0, fp, 0, n + 2);
        for (int i = 0; i < n - 1; i++) {
            adj[fp[ea[i]]++] = eb[i];
            adj[fp[eb[i]]++] = ea[i];
        }

        int[] arr = new int[n], tin = new int[n + 1];
        int[] par = new int[n + 1], stk = new int[n + 1];
        int top = 0, timer = 0;
        stk[top++] = 1;
        while (top > 0) {                     // iterative preorder
            int u = stk[--top];
            tin[u] = timer;
            arr[timer++] = u;
            for (int j = st[u]; j < st[u + 1]; j++) {
                int v = adj[j];
                if (v != par[u]) { par[v] = u; stk[top++] = v; }
            }
        }

        int[] sz = new int[n + 1];
        for (int i = 1; i <= n; i++) sz[i] = 1;
        for (int i = n - 1; i >= 1; i--)
            sz[par[arr[i]]] += sz[arr[i]];

        int[] qh = new int[n], qn = new int[n + 1];
        Arrays.fill(qh, -1);
        for (int u = 1; u <= n; u++) {        // bucket by tout
            int r = tin[u] + sz[u] - 1;
            qn[u] = qh[r];
            qh[r] = u;
        }

        int[] last = new int[k];
        Arrays.fill(last, -1);
        bit = new int[n + 1];
        int[] ans = new int[n + 1];
        for (int i = 0; i < n; i++) {
            int c = Arrays.binarySearch(srt, 0, k, col[arr[i]]);
            if (last[c] >= 0) add(last[c], -1);
            add(i, 1);
            last[c] = i;
            for (int u = qh[i]; u != -1; u = qn[u])
                ans[u] = sum(i) - sum(tin[u] - 1);
        }

        for (int i = 1; i <= n; i++) {
            io.print(ans[i]);
            io.print(i < n ? ' ' : '\n');
        }
        io.flush();
    }

    static void add(int i, int v) {           // BIT, 0-indexed pos
        for (i++; i <= n; i += i & -i) bit[i] += v;
    }

    static int sum(int i) {                   // prefix [0..i]
        int s = 0;
        for (i++; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    static void shuffle(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
    }

    // ---------- harness, see 00-Java-Toolkit.md ----------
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

        void print(int x)  { sb.append(x); }
        void print(char c) { sb.append(c); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Fresh DFS per node | `O(n²)` = `2·10¹⁰` | `O(n)` | TLE, minutes |
| Small-to-large `HashSet` | `O(n log n)` boxed | `O(n)` | AC but tight in Java |
| Euler tour + BIT | `O(n log n)` primitive | `O(n)` | AC, ~0.15 s |

`n log n = 2·10⁵ × 18 ≈ 3.6·10⁶` BIT steps on an `int[]` — two orders
of magnitude inside the budget.

## 7. Gotchas

- **Compress the colours.** They reach `10⁹`, so `last[]` cannot be
  indexed by colour directly. Sort-and-dedupe into `k ≤ n` ids; a
  `HashMap<Integer,Integer>` here is trap 6 and costs more than the
  whole BIT.
- **Shuffle before `Arrays.sort(int[])`.** Dual-pivot quicksort has an
  adversarial worst case (toolkit trap 4) and the colour array comes
  straight from untrusted input.
- **`tout` is not unique.** Bucket the per-node queries in a linked
  list; an `int[] answerAt` of one node per position silently drops
  every ancestor that ends at the same slot.
- **`sum(tin[u] - 1)` must survive `tin[u] == 0`.** The BIT loop starts
  with `i++`, so `sum(-1)` enters at index `0`, never iterates, and
  returns `0` — exactly right. Do not "fix" it with a guard.
- **The counts fit in `int`.** At most `n = 2·10⁵` distinct colours, so
  no `long` is needed anywhere here — a rare break from trap 3.
- **Push order does not matter.** Any DFS order keeps subtrees
  contiguous; the diagram's `1, 3, 5, 4, 2` is just what CSR order
  happens to produce.

## 8. Interview angle

- **The probe is "turn a tree question into an array question".** Say
  "Euler tour, subtree becomes a contiguous range" out loud in the
  first thirty seconds and the rest is a known BIT exercise.
- **The follow-up is "now answer online"** — that forces a persistent
  segment tree or a wavelet tree over the flattened array, since the
  sweep depends on processing right endpoints in order.
- **The other follow-up is "what if colours could change".** Then the
  last-occurrence sweep collapses and you move to small-to-large or an
  offline Mo's-algorithm-on-trees formulation.
- **Transfers to** LC 1519 (subtree label counts) and the whole
  "count distinct in subarray" family, of which this is the tree
  edition.
