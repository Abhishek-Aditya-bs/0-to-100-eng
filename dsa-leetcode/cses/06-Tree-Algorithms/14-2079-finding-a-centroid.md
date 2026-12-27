# 14. Finding a Centroid

> **CSES 2079** · [Task page](https://cses.fi/problemset/task/2079)
> **Difficulty** ★★★☆☆ · **Pattern** Subtree sizes + centroid scan
> **LeetCode cousin** Minimum Height Trees (LC 310)
> **Harness** BufferedReader is fine (FastIO shipped — it is free)

## 1. The problem

Given a tree of `n` nodes, print a **centroid**: a node that, when made
the root, leaves every subtree with at most `⌊n/2⌋` nodes. Equivalently
— delete it, and no surviving component exceeds `⌊n/2⌋`.

**Input.** `n`; then `n-1` edge lines `a b`.
**Output.** One integer, any centroid.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| node ids `a, b` | `1 ≤ a, b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

```
Input:        Output:
5             3
1 2
2 3
3 4
3 5
```

Deleting node 3 splits the tree into `{1,2}`, `{4}`, `{5}` — largest
part `2`, and `⌊5/2⌋ = 2`. Node 2 fails: deleting it leaves `{1}` and
`{3,4,5}`, a part of size `3`.

## 2. What is really being asked

**This is a balance point, not a search.** "Every subtree `≤ ⌊n/2⌋`"
is a statement about one number per node: the size of the **largest
piece left behind** when that node is deleted. Call it `part(u)`. The
task is "find any `u` with `part(u) ≤ ⌊n/2⌋`".

**Root the tree once and `part(u)` is free.** Pick node 1 as root and
compute subtree sizes. Deleting `u` produces its children's subtrees
plus everything above it, and that upper piece is exactly `n - sz[u]`.
One `max` over a node's neighbours gives `part(u)`.

**A centroid always exists, and there are at most two.** So the scan
never comes back empty and you can stop at the first hit. This node is
also the primitive that centroid decomposition recurses on — the next
two problems in this section live on top of it.

## 3. Brute force

Delete each node in turn and BFS the rest to measure the components.
Stop at the first node whose largest component is `≤ ⌊n/2⌋`. Direct
transcription of the definition, zero cleverness.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n candidates × one O(n) traversal each
n² = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ edge visits
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Rerooting would also work and is also overkill.** A two-pass in-tree
/ out-tree DP computes `part(u)` for all `u` in `O(n)` — but here the
out-tree value is just `n - sz[u]`, a subtraction, so the second pass
collapses to nothing. Say that in an interview and then do not write
it.

## 4. Optimal approach

**Root at node 1, compute `sz[]`, then read off `part(u)`.**

```
        1                rooted at 1:
        │                  sz[1]=5  sz[2]=4  sz[3]=3
        2                  sz[4]=1  sz[5]=1
        │
        3                delete 3  →  up-part  n - sz[3] = 2
       ╱ ╲                             child 4            1
      4   5                            child 5            1
                                      part(3) = 2 ≤ 2   ✓

                         delete 2  →  up-part  n - sz[2] = 1
                                      child 3            3
                                      part(2) = 3 > 2   ✗
```

**Read it as:** the pieces left by deleting `u` are one per neighbour —
each child contributes `sz[child]`, and the parent side contributes
everything else, `n - sz[u]`.

- `sz[u]` — number of nodes in `u`'s subtree once the tree is rooted
- `part(u)` — size of the largest component after deleting `u`
- `⌊x⌋` — floor; `⌊5/2⌋ = 2`, which Java's `n / 2` already gives

**The steps.**

1. Build a CSR adjacency (flat `int[]`, no `ArrayList`).
2. BFS from node 1 to get `par[]` and an order where every parent
   precedes its children.
3. Sweep that order backwards: `sz[par[u]] += sz[u]`.
4. For each `u`, take `part(u) = max(n - sz[u], max sz[child])`.
5. Print the first `u` with `part(u) ≤ n / 2`.

**Invariant.** `part(u) ≤ ⌊n/2⌋` holds for at least one node. Proof in
one line: take the `u` minimising `part(u)`; if its heaviest piece were
a child subtree `c` with `sz[c] > n/2`, then moving to `c` would shrink
that piece and grow the other side to only `n - sz[c] < n/2`, so
`part(c) < part(u)` — contradicting minimality. Hence the heaviest
piece of the minimiser is `≤ n/2`.

**Recursion depth.** There is none. Sizes come from a BFS order swept
backwards, so a path-shaped tree with `n = 2·10⁵` — which would blow
the JVM's ~512 kB default stack under a recursive DFS (toolkit trap 5)
— is just another array pass. No `1 << 26` stack thread required.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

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

        int[] ord = new int[n], par = new int[n + 1];
        ord[0] = 1;
        int cnt = 1;
        for (int i = 0; i < cnt; i++) {       // BFS: parents first
            int u = ord[i];
            for (int j = st[u]; j < st[u + 1]; j++) {
                int v = adj[j];
                if (v != par[u]) { par[v] = u; ord[cnt++] = v; }
            }
        }

        int[] sz = new int[n + 1];
        for (int i = 1; i <= n; i++) sz[i] = 1;
        for (int i = n - 1; i >= 1; i--)
            sz[par[ord[i]]] += sz[ord[i]];

        int half = n / 2, ans = 1;
        for (int u = 1; u <= n; u++) {
            int part = n - sz[u];             // the parent side
            for (int j = st[u]; j < st[u + 1]; j++) {
                int v = adj[j];
                if (v != par[u] && sz[v] > part) part = sz[v];
            }
            if (part <= half) { ans = u; break; }
        }
        io.println(ans);
        io.flush();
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

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Delete + BFS per candidate | `O(n²)` = `4·10¹⁰` | `O(n)` | TLE, ~400 s |
| Root once, sizes, one scan | `O(n)` | `O(n)` | AC, ~0.1 s |

Every array in the solution is `O(n)` `int`s — about 6 MB at
`n = 2·10⁵`, nowhere near the 512 MB cap.

## 7. Gotchas

- **Do not forget the parent side.** `part(u)` is `max(n - sz[u], …)`,
  not just the largest child. Skipping the `n - sz[u]` term reports the
  root as a centroid on a path graph and is the single most common WA
  here.
- **`⌊n/2⌋`, not `n/2` as a real.** Java's integer `n / 2` is already
  the floor, so `n = 5` gives `2` and a part of size `3` correctly
  fails. Never write `n / 2.0`.
- **`n = 1` must print `1`.** With no edges, `part(1) = 1 - 1 = 0` and
  `half = 0`, so the scan answers immediately — but only if you build
  the arrays with `Math.max(n - 1, 1)` instead of a zero-length one.
- **Two centroids are legal.** On an even path of 4 nodes both middles
  qualify; the statement allows either, so `break` on the first and
  ignore the tie.
- **No recursion.** The BFS-order size sweep replaces a DFS entirely —
  worth keeping as the default habit, because the next two problems in
  this section recurse on centroids repeatedly.

## 8. Interview angle

- **The probe is whether you know `part(u) = max(n - sz[u], children)`.**
  Everything else is boilerplate; a candidate who omits the up-part is
  telling the interviewer they have not drawn the picture.
- **The follow-up is "prove a centroid always exists"** — the descent
  argument from section 4, one sentence, no induction needed.
- **The real follow-up is centroid decomposition.** Removing a centroid
  splits the tree into pieces of at most half the size, so recursing
  gives `O(log n)` depth — the engine behind Fixed-Length Paths I and
  II, the next two files.
- **Transfers to** LC 310 (Minimum Height Trees), which asks for the
  *tree centre* — a different node found by peeling leaves; being able
  to state centroid vs centre precisely is a strong signal.
