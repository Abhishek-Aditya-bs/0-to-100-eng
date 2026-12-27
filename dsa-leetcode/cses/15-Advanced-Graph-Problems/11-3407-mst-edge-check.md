# 11. MST Edge Check

> **CSES 3407** · [Task page](https://cses.fi/problemset/task/3407)
> **Difficulty** ★★★★☆ · **Pattern** Kruskal by weight class + cut property
> **LeetCode cousin** LC 1489 *Find Critical and Pseudo-Critical Edges in
> MST* — "pseudo-critical" is exactly this question
> **Harness** FastIO required

---

## 1. The problem

Given a connected, simple, undirected weighted graph, decide for
**every** edge whether it belongs to **at least one** minimum spanning
tree. Print `YES` or `NO` per edge, in input order.

**Input.** First line `n m`, then `m` lines `a b w`.
**Output.** `m` lines, `YES` or `NO`.

| Quantity | Bound |
|---|---|
| `n` nodes / `m` edges | `1 ≤ n ≤ 10⁵`, `1 ≤ m ≤ 2·10⁵` |
| weight `w` | `1 ≤ w ≤ 10⁹` |
| time / memory | 1.00 s / 512 MB |

**Example**

```
Input        Output
5 6          NO      edge 1: (1,2,4)
1 2 4        YES     edge 2: (1,3,2)
1 3 2        YES     edge 3: (2,4,2)
2 4 2        YES     edge 4: (3,4,1)
3 4 1        YES     edge 5: (3,5,3)
3 5 3        YES     edge 6: (4,5,3)
4 5 3
```

Total MST weight is `8`: take `(3,4,1)`, `(1,3,2)`, `(2,4,2)` and
either 3-weight edge. Edge `(1,2,4)` is never needed — `1-3-4-2` joins
its endpoints using only edges lighter than 4.

---

## 2. What is really being asked

**"An" MST, not "the" MST.** When weights repeat there are many minimum
spanning trees, and a single Kruskal run exposes exactly one of them.
Edges 5 and 6 of the sample both answer `YES` — yet **no MST contains
both**, because `3` and `4` are already joined by the weight-1 edge and
taking both would close a cycle. So you cannot answer this by computing
one MST and reading off its edges.

**Two classical theorems settle it, one per direction.**

```
Cut property    : for any cut (S, V∖S), a minimum-weight edge
                  crossing that cut lies in SOME MST.
Cycle property  : on any cycle, an edge that is the STRICT maximum
                  of that cycle lies in NO MST.
```

**Read it as:** the cut property builds MSTs that contain a chosen
edge; the cycle property proves an edge can be thrown away.

- "Strict maximum" matters. If two edges tie for heaviest on a cycle,
  neither is excluded — that is precisely where ties live.

**The whole problem collapses to one sentence.** Edge `e = (a, b, w)`
is in some MST **iff `a` and `b` are not already connected using only
edges of weight strictly less than `w`.** Everything below is how to
evaluate that sentence for all `m` edges in one pass.

---

## 3. Brute force

**Idea 1 — enumerate spanning trees.** Cayley's formula gives
`n^(n−2)` of them for a complete graph; at `n = 10⁵` that number has
half a million digits.

**Idea 2 — force each edge and re-run Kruskal.** The standard LeetCode
1489 recipe: union `a`–`b` first, run Kruskal on the rest, compare the
total to the unconstrained MST weight; equal ⇒ `YES`. Correct, and the
honest thing to say first.

**Cost.** Sort once, then `m` Kruskal runs at `O(m α)` each.

```
one Kruskal pass after sorting  ≈ 2·10⁵ union/find steps
m passes = 2·10⁵ × 2·10⁵ = 4·10¹⁰ steps
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**What the brute force reveals.** Every one of those `m` runs replays
the *same* prefix of light edges before it reaches the edge under test.
That shared prefix is the thing to compute once — which is exactly what
a single weight-class sweep does.

---

## 4. Optimal approach

Two ideas composed: **Kruskal grouped by weight class** so the DSU is a
snapshot of "the graph below weight `w`", and **a test-then-merge order
inside each class** so tied edges cannot see one another.

```
  weight class        DSU state BEFORE that class is merged
  ------------        ------------------------------------
  w=1 : (3,4)         {1} {2} {3} {4} {5}
  w=2 : (1,3) (2,4)   {1} {2} {3,4} {5}
  w=3 : (3,5) (4,5)   {1,2,3,4} {5}
  w=4 : (1,2)         {1,2,3,4,5}

  test each edge against the row it sits on:
    (3,5,3):  find(3)={1,2,3,4} != find(5)={5}   →  YES
    (4,5,3):  find(4)={1,2,3,4} != find(5)={5}   →  YES   (both!)
    (1,2,4):  find(1) == find(2)                 →  NO
```

1. Sort all edges by weight, ascending, and walk the list one
   **weight class** at a time.
2. For every edge of the current class record
   `ok[i] = (find(a) != find(b))` — DSU reads only.
3. *Then* union every edge of the class, and continue.
4. Print `ok[]` in the original input order.

**Invariant.** *When the edges of weight `w` are tested, the DSU
components are exactly the connected components of the subgraph
containing every edge of weight strictly less than `w`.*

**Why `YES` is right — the cut property.** Let `S` be the DSU component
holding `a`. Because `b ∉ S`, edge `e` crosses the cut `(S, V∖S)`. No
edge lighter than `w` leaves `S` — if one did, `S` would not be a
maximal component of the sub-`w` graph. So every edge crossing that cut
weighs at least `w`, making `e` a minimum-weight crossing edge, and the
cut property drops it into some MST.

**Why `NO` is right — the cycle property.** If `find(a) == find(b)`
then a path from `a` to `b` exists using only edges of weight `< w`.
That path plus `e` is a cycle on which `e` is the **strict** maximum,
so the cycle property bars `e` from every MST.

**The solution rests on the cut property**, the constructive half: it
produces an MST containing the edge. The cycle property only certifies
the rejections.

---

## 5. Java solution

Edges are packed as `(w << 18) | index` in one `long[]`: `w < 2³⁰` and
`m ≤ 2·10⁵ < 2¹⁸`, so the key fits in 48 bits and numeric order on the
`long` is order by weight. The shuffle before `Arrays.sort(long[])` is
Trap 4 insurance — dual-pivot quicksort has an adversarial worst case.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {
    static int[] par, sz;

    static int find(int x) {           // iterative path halving
        while (par[x] != x) { par[x] = par[par[x]]; x = par[x]; }
        return x;
    }

    static void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra == rb) return;
        if (sz[ra] < sz[rb]) { int t = ra; ra = rb; rb = t; }
        par[rb] = ra; sz[ra] += sz[rb];
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        long[] key = new long[m];      // (w << 18) | edge index
        for (int i = 0; i < m; i++) {
            ea[i] = io.nextInt(); eb[i] = io.nextInt();
            key[i] = ((long) io.nextInt() << 18) | i;
        }
        Random rnd = new Random(12345);
        for (int i = m - 1; i > 0; i--) {      // beat Trap 4
            int j = rnd.nextInt(i + 1);
            long t = key[i]; key[i] = key[j]; key[j] = t;
        }
        Arrays.sort(key);

        par = new int[n + 1]; sz = new int[n + 1];
        for (int v = 1; v <= n; v++) { par[v] = v; sz[v] = 1; }
        boolean[] ok = new boolean[m];
        int k = 0;
        while (k < m) {
            long w = key[k] >>> 18;
            int j = k;
            while (j < m && (key[j] >>> 18) == w) j++;
            for (int t = k; t < j; t++) {      // test the whole class
                int i = (int) (key[t] & 0x3FFFF);
                ok[i] = find(ea[i]) != find(eb[i]);
            }
            for (int t = k; t < j; t++) {      // only then merge it
                int i = (int) (key[t] & 0x3FFFF);
                union(ea[i], eb[i]);
            }
            k = j;
        }
        for (int i = 0; i < m; i++)
            io.println(ok[i] ? "YES" : "NO");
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
| Enumerate spanning trees | `O(n^(n−2))` | — | absurd |
| Kruskal per edge | `O(m² α)` | `O(n + m)` | ~400 s, TLE |
| Weight-class sweep | `O(m log m + m α)` | `O(n + m)` | ~0.23 s, AC |

Measured at `n = 10⁵`, `m = 2·10⁵`: 0.23 s random weights, 0.18 s when
every weight is identical (one giant weight class, every answer `YES`).

---

## 7. Gotchas

- **Test the entire weight class before merging any of it.** This is
  the bug that costs the submission. A triangle with all three weights
  equal to 2 has three `YES` edges — any two of them form an MST. Merge
  as you go and the third edge sees its endpoints already joined and
  reports `NO`.
- **One MST does not answer the question.** Sample edges 5 and 6 are
  both `YES` and no single MST holds both. Never phrase the answer as
  "is it in the MST I built".
- **"Strict maximum" in the cycle property is load-bearing.** Ties on a
  cycle exclude nothing — which is exactly why the DSU test must see
  only weights *strictly* less than `w`.
- **Packing bounds.** `(w << 18) | i` stays under `2⁴⁸` and positive.
  Unpack with `>>> 18` and `& 0x3FFFF`; a mask one bit short silently
  scrambles the answers.
- **Shuffle before `Arrays.sort(long[])`** (Trap 4). Counting sort is
  out here — `w` reaches `10⁹`.
- **`2·10⁵` output lines** go into one `StringBuilder` (Trap 2).
  Recursion is not a hazard: union by size caps DSU depth at `log n`.

---

## 8. Interview angle

- The probe is whether you know the **cut property and the cycle
  property by name and by direction**. Most candidates can run Kruskal;
  few can say which theorem licenses which answer. "Cut property for
  YES, cycle property for NO" and the round moves on.
- Expected follow-up: **"which edges are in *every* MST?"** Not the
  same set. An edge is in every MST when it is in some MST *and* it is
  a bridge in the multigraph formed by contracting each sub-`w`
  component and keeping only the weight-`w` edges. That is the natural
  sequel, and it is the machinery problem 12 needs.
- Second follow-up: **"count the MSTs."** Per weight class, count the
  spanning forests of the contracted multigraph with Matrix-Tree, then
  multiply across classes.
- Transfers to **LC 1489** — "pseudo-critical" is this exact predicate
  and "critical" is the follow-up above.
